package ru.certify.payments;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class PaymentService {

    private final JdbcClient jdbc;
    private final PaymentProvider provider;

    public PaymentService(JdbcClient jdbc, PaymentProvider provider) {
        this.jdbc = jdbc;
        this.provider = provider;
    }

    public record PaymentRow(UUID id, UUID dealId, String providerPaymentId, String status, long amount, long refunded,
                             String confirmationUrl) {
    }

    public PaymentRow createForDeal(UUID dealId, long amount, long dealNumber, String returnUrl) {
        PaymentProvider.ProviderPayment p = provider.createPayment(amount, "Certify: сделка № " + dealNumber, returnUrl,
                Map.of("deal_id", dealId.toString()));
        jdbc.sql("""
                        INSERT INTO payments (deal_id, provider_payment_id, confirmation_url, status, amount)
                        VALUES (:d, :p, :u, 'pending', :a)
                        """)
                .param("d", dealId).param("p", p.id()).param("u", p.confirmationUrl()).param("a", amount).update();
        return forDeal(dealId).orElseThrow();
    }

    public Optional<PaymentRow> forDeal(UUID dealId) {
        return jdbc.sql("""
                        SELECT id, deal_id, provider_payment_id, status::text AS status, amount, refunded_amount, confirmation_url
                        FROM payments WHERE deal_id = :d ORDER BY created_at DESC LIMIT 1
                        """)
                .param("d", dealId)
                .query((rs, i) -> new PaymentRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                        rs.getString(4), rs.getLong(5), rs.getLong(6), rs.getString(7)))
                .optional();
    }

    public Optional<PaymentRow> byProviderId(String providerPaymentId) {
        return jdbc.sql("""
                        SELECT id, deal_id, provider_payment_id, status::text AS status, amount, refunded_amount, confirmation_url
                        FROM payments WHERE provider_payment_id = :p
                        """)
                .param("p", providerPaymentId)
                .query((rs, i) -> new PaymentRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                        rs.getString(4), rs.getLong(5), rs.getLong(6), rs.getString(7)))
                .optional();
    }

    public void setStatus(UUID paymentId, String status) {
        jdbc.sql("UPDATE payments SET status = CAST(:s AS payment_status), updated_at = now() WHERE id = :id")
                .param("s", status).param("id", paymentId).update();
    }

    public void capture(UUID dealId) {
        forDeal(dealId).ifPresent(p -> {
            if ("held".equals(p.status())) {
                provider.capture(p.providerPaymentId());
                setStatus(p.id(), "captured");
            }
        });
    }

    public void cancel(UUID dealId) {
        forDeal(dealId).ifPresent(p -> {
            if ("pending".equals(p.status()) || "held".equals(p.status())) {
                provider.cancel(p.providerPaymentId());
                setStatus(p.id(), "held".equals(p.status()) ? "refunded" : "failed");
            }
        });
    }

    public long refund(UUID dealId, long amount) {
        PaymentRow p = forDeal(dealId).orElseThrow();
        if (amount <= 0) {
            return 0;
        }
        provider.refund(p.providerPaymentId(), amount);
        long refunded = p.refunded() + amount;
        jdbc.sql("""
                        UPDATE payments SET refunded_amount = :r,
                               status = CASE WHEN :r >= amount THEN 'refunded'::payment_status ELSE 'captured'::payment_status END,
                               updated_at = now()
                        WHERE id = :id
                        """)
                .param("r", refunded).param("id", p.id()).update();
        return refunded;
    }
}
