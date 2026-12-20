package ru.certify.payments;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import ru.certify.common.Errors;
import ru.certify.common.Json;
import ru.certify.common.RequestInfo;
import ru.certify.config.AppProperties;
import ru.certify.crypto.CryptoService;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Service
public class MockYooKassa implements PaymentProvider {

    private static final Logger log = LoggerFactory.getLogger(MockYooKassa.class);

    private final JdbcClient jdbc;
    private final CryptoService crypto;
    private final AppProperties props;
    private final RestClient rest;

    public MockYooKassa(JdbcClient jdbc, CryptoService crypto, AppProperties props) {
        this.jdbc = jdbc;
        this.crypto = crypto;
        this.props = props;
        this.rest = RestClient.builder().baseUrl(props.internalBaseUrl()).build();
    }

    record PspObject(String id, String kind, String status, Long amount, Map<String, Object> data) {
    }

    Optional<PspObject> load(String id, String kind) {
        return jdbc.sql("SELECT id, kind, status, amount, data::text AS data FROM psp_objects WHERE id = :id AND kind = :k")
                .param("id", id).param("k", kind)
                .query((rs, i) -> new PspObject(rs.getString("id"), rs.getString("kind"), rs.getString("status"),
                        (Long) rs.getObject("amount"), new HashMap<>(Json.map(rs.getString("data")))))
                .optional();
    }

    private void save(String id, String kind, String status, Long amount, Map<String, Object> data) {
        jdbc.sql("""
                        INSERT INTO psp_objects (id, kind, status, amount, data) VALUES (:id, :k, :s, :a, CAST(:d AS jsonb))
                        ON CONFLICT (id) DO UPDATE SET status = EXCLUDED.status, data = EXCLUDED.data, updated_at = now()
                        """)
                .param("id", id).param("k", kind).param("s", status).param("a", amount).param("d", Json.write(data))
                .update();
    }

    private void setStatus(String id, String status) {
        jdbc.sql("UPDATE psp_objects SET status = :s, updated_at = now() WHERE id = :id").param("s", status).param("id", id).update();
    }

    private ProviderPayment toPayment(PspObject o) {
        Object refunded = o.data().getOrDefault("refunded", 0);
        @SuppressWarnings("unchecked")
        Map<String, Object> meta = (Map<String, Object>) o.data().getOrDefault("metadata", Map.of());
        return new ProviderPayment(o.id(), o.status(), o.amount(), ((Number) refunded).longValue(),
                (String) o.data().get("confirmation_url"), meta);
    }

    @Override
    public ProviderPayment createPayment(long amount, String description, String returnUrl, Map<String, Object> metadata) {
        String id = "pay_" + crypto.randomToken(12);
        Map<String, Object> data = new HashMap<>();
        data.put("description", description);
        data.put("return_url", returnUrl);
        data.put("metadata", metadata);
        data.put("refunded", 0);
        data.put("confirmation_url", RequestInfo.baseUrl(props.internalBaseUrl()) + "/mock-yookassa/checkout/" + id);
        save(id, "payment", "pending", amount, data);
        return toPayment(load(id, "payment").orElseThrow());
    }

    @Override
    public Optional<ProviderPayment> getPayment(String id) {
        return load(id, "payment").map(this::toPayment);
    }

    @Override
    public ProviderPayment capture(String id) {
        PspObject o = load(id, "payment").orElseThrow(Errors::notFound);
        if ("waiting_for_capture".equals(o.status())) {
            setStatus(id, "succeeded");
        }
        return getPayment(id).orElseThrow();
    }

    @Override
    public ProviderPayment cancel(String id) {
        PspObject o = load(id, "payment").orElseThrow(Errors::notFound);
        if ("pending".equals(o.status()) || "waiting_for_capture".equals(o.status())) {
            setStatus(id, "canceled");
        }
        return getPayment(id).orElseThrow();
    }

    @Override
    public ProviderRefund refund(String paymentId, long amount) {
        PspObject payment = load(paymentId, "payment").orElseThrow(Errors::notFound);
        long refunded = ((Number) payment.data().getOrDefault("refunded", 0)).longValue() + amount;
        payment.data().put("refunded", refunded);
        save(paymentId, "payment", payment.status(), payment.amount(), payment.data());
        String id = "ref_" + crypto.randomToken(12);
        save(id, "refund", "succeeded", amount, Map.of("payment_id", paymentId));
        sendLater("refund.succeeded", Map.of("id", id, "payment_id", paymentId, "status", "succeeded",
                "amount", Map.of("value", amount)));
        return new ProviderRefund(id, paymentId, "succeeded", amount);
    }

    @Override
    public Optional<ProviderRefund> getRefund(String id) {
        return load(id, "refund").map(o -> new ProviderRefund(o.id(), (String) o.data().get("payment_id"), o.status(), o.amount()));
    }

    @Override
    public ProviderPayout createPayout(long amount, String cardToken, Map<String, Object> metadata) {
        PspObject card = load(cardToken, "card").orElseThrow(() -> Errors.unprocessable("card_not_found", "Карта не найдена"));
        String id = "po_" + crypto.randomToken(12);
        Map<String, Object> data = new HashMap<>();
        data.put("metadata", metadata);
        data.put("card", cardToken);
        save(id, "payout", "pending", amount, data);
        boolean fail = Boolean.TRUE.equals(card.data().get("fail_payouts"));
        CompletableFuture.runAsync(() -> {
            setStatus(id, fail ? "canceled" : "succeeded");
            sendWebhook(fail ? "payout.canceled" : "payout.succeeded", Map.of("id", id, "status", fail ? "canceled" : "succeeded"));
        }, CompletableFuture.delayedExecutor(1500, TimeUnit.MILLISECONDS));
        return new ProviderPayout(id, "pending", amount, metadata);
    }

    @Override
    public Optional<ProviderPayout> getPayout(String id) {
        return load(id, "payout").map(o -> {
            @SuppressWarnings("unchecked")
            Map<String, Object> meta = (Map<String, Object>) o.data().getOrDefault("metadata", Map.of());
            return new ProviderPayout(o.id(), o.status(), o.amount(), meta);
        });
    }

    @Override
    public Optional<String> cardMask(String cardToken) {
        return load(cardToken, "card").map(o -> (String) o.data().get("mask"));
    }

    public String tokenizeCard(String number, String expiry, String cvc) {
        String digits = number == null ? "" : number.replaceAll("\\D", "");
        if (digits.length() < 16 || digits.length() > 19 || !luhn(digits)) {
            throw Errors.unprocessable("card_invalid", "Проверьте номер карты");
        }
        if (expiry == null || !expiry.matches("^(0[1-9]|1[0-2])/\\d{2}$")) {
            throw Errors.unprocessable("card_invalid", "Срок действия в формате ММ/ГГ");
        }
        if (cvc == null || !cvc.matches("^\\d{3}$")) {
            throw Errors.unprocessable("card_invalid", "CVC — 3 цифры");
        }
        if (digits.startsWith("4000000000000069")) {
            throw Errors.unprocessable("card_blocked", "Карта заблокирована банком — укажите другую");
        }
        if (digits.startsWith("4111") || digits.startsWith("5105")) {
            throw Errors.unprocessable("card_foreign", "Иностранные карты не принимаются для выплат — укажите карту российского банка");
        }
        String token = "card_" + crypto.randomToken(16);
        Map<String, Object> data = new HashMap<>();
        data.put("mask", "•••• " + digits.substring(digits.length() - 4));
        data.put("fail_payouts", digits.startsWith("2200000000000004"));
        save(token, "card", "active", null, data);
        return token;
    }

    private static boolean luhn(String digits) {
        int sum = 0;
        boolean alt = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int n = digits.charAt(i) - '0';
            if (alt) {
                n *= 2;
                if (n > 9) {
                    n -= 9;
                }
            }
            sum += n;
            alt = !alt;
        }
        return sum % 10 == 0;
    }

    public void markPaid(String paymentId, String method) {
        PspObject o = load(paymentId, "payment").orElseThrow(Errors::notFound);
        if (!"pending".equals(o.status())) {
            return;
        }
        o.data().put("payment_method", method);
        save(paymentId, "payment", "waiting_for_capture", o.amount(), o.data());
        sendWebhook("payment.waiting_for_capture", Map.of("id", paymentId, "status", "waiting_for_capture"));
    }

    public void markDeclined(String paymentId) {
        PspObject o = load(paymentId, "payment").orElseThrow(Errors::notFound);
        if (!"pending".equals(o.status())) {
            return;
        }
        sendWebhook("payment.canceled", Map.of("id", paymentId, "status", "pending", "cancellation_details",
                Map.of("reason", "card_declined")));
    }

    public String returnUrl(String paymentId) {
        return load(paymentId, "payment").map(o -> (String) o.data().get("return_url")).orElse(null);
    }

    private void sendLater(String event, Map<String, Object> object) {
        CompletableFuture.runAsync(() -> sendWebhook(event, object), CompletableFuture.delayedExecutor(500, TimeUnit.MILLISECONDS));
    }

    public void sendWebhook(String event, Map<String, Object> object) {
        try {
            rest.post().uri("/api/v1/webhooks/yookassa").contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("type", "notification", "event", event, "object", object))
                    .retrieve().toBodilessEntity();
        } catch (Exception e) {
            log.warn("Webhook {} delivery failed: {}", event, e.getMessage());
        }
    }
}
