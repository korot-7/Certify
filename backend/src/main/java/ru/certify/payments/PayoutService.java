package ru.certify.payments;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import ru.certify.audit.AuditService;
import ru.certify.common.Money;
import ru.certify.common.PageResponse;
import ru.certify.common.Cursor;
import ru.certify.common.Time;
import ru.certify.notify.NotificationService;
import ru.certify.users.UserRow;
import ru.certify.users.UserService;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class PayoutService {

    private static final int MAX_ATTEMPTS = 3;

    private final JdbcClient jdbc;
    private final PaymentProvider provider;
    private final UserService users;
    private final NotificationService notifications;
    private final AuditService audit;

    public PayoutService(JdbcClient jdbc, PaymentProvider provider, UserService users, NotificationService notifications,
                         AuditService audit) {
        this.jdbc = jdbc;
        this.provider = provider;
        this.users = users;
        this.notifications = notifications;
        this.audit = audit;
    }

    public record PayoutView(UUID id, UUID dealId, Long dealNumber, long amount, String cardMask, String status,
                             int attempts, String lastError, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
    }

    private record PayoutRow(UUID id, UUID dealId, UUID sellerId, long amount, String status, int attempts) {
    }

    public UUID create(UUID dealId, UUID sellerId, long amount) {
        UUID id = jdbc.sql("""
                        INSERT INTO payouts (deal_id, seller_id, amount) VALUES (:d, :s, :a)
                        ON CONFLICT (deal_id) DO UPDATE SET amount = payouts.amount RETURNING id
                        """)
                .param("d", dealId).param("s", sellerId).param("a", amount).query(UUID.class).single();
        audit.system("payout.created", "deal", dealId, Map.of("amount", amount));
        return id;
    }

    private Optional<PayoutRow> load(UUID id) {
        return jdbc.sql("SELECT id, deal_id, seller_id, amount, status::text, attempts FROM payouts WHERE id = :id")
                .param("id", id)
                .query((rs, i) -> new PayoutRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class), rs.getLong(4), rs.getString(5), rs.getInt(6)))
                .optional();
    }

    public void process(UUID payoutId) {
        PayoutRow payout = load(payoutId).orElse(null);
        if (payout == null || !("pending".equals(payout.status()) || "failed".equals(payout.status()))) {
            return;
        }
        UserRow seller = users.get(payout.sellerId());
        if (seller.isBlocked()) {
            jdbc.sql("UPDATE payouts SET last_error = 'seller_blocked', updated_at = now() WHERE id = :id").param("id", payoutId).update();
            return;
        }
        record Method(UUID id, String token, String mask) {
        }
        Method method = jdbc.sql("""
                        SELECT id, provider_token, card_mask FROM payout_methods
                        WHERE user_id = :u AND is_default ORDER BY created_at DESC LIMIT 1
                        """)
                .param("u", seller.id())
                .query((rs, i) -> new Method(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
                .optional().orElse(null);
        if (method == null) {
            int changed = jdbc.sql("""
                            UPDATE payouts SET last_error = 'no_payout_method', updated_at = now()
                            WHERE id = :id AND last_error IS DISTINCT FROM 'no_payout_method'
                            """).param("id", payoutId).update();
            if (changed > 0) {
                notifications.notify(seller.id(), "payout.card_required", "Привяжите карту для выплаты",
                        "Выплата " + Money.rub(payout.amount()) + " ждёт: привяжите карту в разделе «Профиль → Выплаты»",
                        Map.of("deal_id", payout.dealId().toString()));
            }
            return;
        }
        try {
            PaymentProvider.ProviderPayout result = provider.createPayout(payout.amount(), method.token(),
                    Map.of("payout_id", payoutId.toString(), "deal_id", payout.dealId().toString()));
            jdbc.sql("""
                            UPDATE payouts SET status = 'sent', provider_payout_id = :p, payout_method_id = :m,
                                   attempts = attempts + 1, last_error = NULL, next_attempt_at = NULL, updated_at = now()
                            WHERE id = :id
                            """)
                    .param("p", result.id()).param("m", method.id()).param("id", payoutId).update();
            audit.system("payout.sent", "deal", payout.dealId(), Map.of("amount", payout.amount(), "card", method.mask()));
        } catch (Exception e) {
            markFailed(payoutId, e.getMessage());
        }
    }

    public void onProviderEvent(String providerPayoutId, String status) {
        PaymentProvider.ProviderPayout verified = provider.getPayout(providerPayoutId).orElse(null);
        if (verified == null) {
            return;
        }
        UUID payoutId = jdbc.sql("SELECT id FROM payouts WHERE provider_payout_id = :p").param("p", providerPayoutId)
                .query(UUID.class).optional().orElse(null);
        if (payoutId == null) {
            return;
        }
        PayoutRow payout = load(payoutId).orElseThrow();
        if ("succeeded".equals(verified.status()) && !"succeeded".equals(payout.status())) {
            jdbc.sql("UPDATE payouts SET status = 'succeeded', updated_at = now() WHERE id = :id").param("id", payoutId).update();
            audit.system("payout.succeeded", "deal", payout.dealId(), Map.of("amount", payout.amount()));
            notifications.notify(payout.sellerId(), "payout.succeeded", "Выплата " + Money.rub(payout.amount()) + " отправлена",
                    "Деньги за сертификат отправлены на вашу карту", Map.of("deal_id", payout.dealId().toString()));
        } else if ("canceled".equals(verified.status()) && "sent".equals(payout.status())) {
            markFailed(payoutId, "provider_canceled");
        }
    }

    private void markFailed(UUID payoutId, String error) {
        PayoutRow payout = load(payoutId).orElseThrow();
        int attempts = payout.attempts();
        if (attempts < MAX_ATTEMPTS) {
            jdbc.sql("""
                            UPDATE payouts SET status = 'failed', last_error = :e, next_attempt_at = :next, updated_at = now()
                            WHERE id = :id
                            """)
                    .param("e", error).param("next", Time.now().plusHours(8)).param("id", payoutId).update();
            audit.system("payout.failed", "deal", payout.dealId(), Map.of("attempts", attempts, "error", String.valueOf(error)));
        } else {
            jdbc.sql("UPDATE payouts SET status = 'failed', last_error = :e, next_attempt_at = NULL, updated_at = now() WHERE id = :id")
                    .param("e", error).param("id", payoutId).update();
            audit.system("payout.failed_final", "deal", payout.dealId(), Map.of("attempts", attempts));
            notifications.notifyStaff("admin", "payout.failed", "Выплата не прошла 3 раза",
                    "Нужно разобраться с выплатой " + Money.rub(payout.amount()) + " по сделке", Map.of("deal_id", payout.dealId().toString()));
            notifications.notify(payout.sellerId(), "payout.failed", "Выплата задерживается",
                    "Банк не принял выплату. Мы уже разбираемся; можно привязать другую карту", Map.of("deal_id", payout.dealId().toString()));
        }
    }

    public void retryDue() {
        List<UUID> due = jdbc.sql("""
                        SELECT id FROM payouts WHERE status = 'failed' AND attempts < :max AND next_attempt_at IS NOT NULL
                          AND next_attempt_at < now()
                        """).param("max", MAX_ATTEMPTS).query(UUID.class).list();
        due.forEach(this::process);
    }

    public void reconcileSent() {
        List<String> sent = jdbc.sql("""
                        SELECT provider_payout_id FROM payouts
                        WHERE status = 'sent' AND provider_payout_id IS NOT NULL AND updated_at < now() - interval '30 seconds'
                        """).query(String.class).list();
        sent.forEach(id -> provider.getPayout(id).ifPresent(p -> {
            if (!"pending".equals(p.status())) {
                onProviderEvent(id, p.status());
            }
        }));
    }

    public void processPendingFor(UUID sellerId) {
        List<UUID> pending = jdbc.sql("""
                        SELECT id FROM payouts WHERE seller_id = :s AND (status = 'pending' OR (status = 'failed' AND attempts < :max))
                        """).param("s", sellerId).param("max", MAX_ATTEMPTS).query(UUID.class).list();
        pending.forEach(this::process);
    }

    public PageResponse<PayoutView> history(UUID sellerId, Integer limitParam, String cursor) {
        int limit = Cursor.limit(limitParam);
        int offset = Cursor.offset(cursor);
        List<PayoutView> rows = jdbc.sql("""
                        SELECT p.id, p.deal_id, d.number, p.amount, m.card_mask, p.status::text AS status, p.attempts,
                               p.last_error, p.created_at, p.updated_at
                        FROM payouts p JOIN deals d ON d.id = p.deal_id LEFT JOIN payout_methods m ON m.id = p.payout_method_id
                        WHERE p.seller_id = :s ORDER BY p.created_at DESC LIMIT :lim OFFSET :off
                        """)
                .param("s", sellerId).param("lim", limit + 1).param("off", offset)
                .query((rs, i) -> new PayoutView(rs.getObject("id", UUID.class), rs.getObject("deal_id", UUID.class),
                        rs.getLong("number"), rs.getLong("amount"), rs.getString("card_mask"), rs.getString("status"),
                        rs.getInt("attempts"), rs.getString("last_error"), Time.ts(rs, "created_at"), Time.ts(rs, "updated_at")))
                .list();
        return Cursor.page(rows, offset, limit, r -> r);
    }
}
