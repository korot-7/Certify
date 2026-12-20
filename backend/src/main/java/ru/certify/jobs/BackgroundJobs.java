package ru.certify.jobs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ru.certify.audit.AuditService;
import ru.certify.common.Money;
import ru.certify.config.AppProperties;
import ru.certify.deals.DealService;
import ru.certify.disputes.DisputeService;
import ru.certify.notify.NotificationService;
import ru.certify.payments.PayoutService;
import ru.certify.settings.SettingsService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class BackgroundJobs {

    private static final Logger log = LoggerFactory.getLogger(BackgroundJobs.class);

    private final DealService deals;
    private final PayoutService payouts;
    private final DisputeService disputes;
    private final JdbcClient jdbc;
    private final NotificationService notifications;
    private final SettingsService settings;
    private final AuditService audit;
    private final ZoneId zone;

    public BackgroundJobs(DealService deals, PayoutService payouts, DisputeService disputes, JdbcClient jdbc,
                          NotificationService notifications, SettingsService settings, AuditService audit,
                          AppProperties props) {
        this.deals = deals;
        this.payouts = payouts;
        this.disputes = disputes;
        this.jdbc = jdbc;
        this.notifications = notifications;
        this.settings = settings;
        this.audit = audit;
        this.zone = ZoneId.of(props.zone());
    }

    @Scheduled(fixedDelay = 30_000, initialDelay = 15_000)
    public void timers() {
        safe("expire reservations", () -> {
            int n = deals.expireReservations();
            if (n > 0) {
                log.info("Expired {} reservations", n);
            }
        });
        safe("auto complete", () -> {
            int n = deals.autoComplete();
            if (n > 0) {
                log.info("Auto-completed {} deals", n);
            }
        });
        safe("payout retries", payouts::retryDue);
        safe("payout reconcile", payouts::reconcileSent);
        safe("dispute deadlines", disputes::escalateOverdueSellerAnswers);
        safe("unblock users", () -> jdbc.sql("""
                UPDATE users SET status = 'active', blocked_until = NULL, block_reason = NULL
                WHERE status = 'blocked' AND blocked_until IS NOT NULL AND blocked_until < now()
                """).update());
    }

    @Scheduled(cron = "0 0 10 * * *", zone = "${certify.zone}")
    public void dailyReminders() {
        safe("expiry reminders", this::sendExpiryReminders);
    }

    @Scheduled(cron = "0 5 0 * * *", zone = "${certify.zone}")
    public void nightly() {
        safe("expire listings", this::expireListings);
        safe("purge codes", this::purgeCodes);
    }

    public int sendExpiryReminders() {
        LocalDate today = LocalDate.now(zone);
        int sent = 0;
        for (int days : settings.expiryReminderDays()) {
            record Row(UUID id, UUID seller, String store, long face, long balance, long price) {
            }
            List<Row> rows = jdbc.sql("""
                            SELECT l.id, l.seller_id, s.name, l.face_value, l.balance, l.price FROM listings l JOIN stores s ON s.id = l.store_id
                            WHERE l.status = 'active' AND l.expires_on = :d
                            """).param("d", today.plusDays(days))
                    .query((rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                            rs.getLong(4), rs.getLong(5), rs.getLong(6))).list();
            for (Row r : rows) {
                long suggested = BigDecimal.valueOf(r.face()).multiply(new BigDecimal("0.8")).setScale(-2, RoundingMode.HALF_UP).longValue();
                long min = BigDecimal.valueOf(r.balance()).multiply(settings.priceMinShare()).setScale(0, RoundingMode.CEILING).longValue();
                suggested = Math.max(min, Math.min(suggested, r.balance()));
                Map<String, Object> payload = new HashMap<>();
                payload.put("listing_id", r.id().toString());
                payload.put("days_left", days);
                if (suggested < r.price()) {
                    payload.put("suggested_price", suggested);
                }
                String body = suggested < r.price()
                        ? "Сертификат " + r.store() + " сгорит через " + days + " дн. Снизить цену до " + Money.rub(suggested) + "?"
                        : "Сертификат " + r.store() + " сгорит через " + days + " дн. Цена уже выгодная — ждём покупателя";
                notifications.notify(r.seller(), "listing.expiring", "Сертификат скоро сгорит", body, payload);
                sent++;
            }
        }
        return sent;
    }

    public int expireListings() {
        List<UUID> ids = jdbc.sql("UPDATE listings SET status = 'expired', updated_at = now() WHERE status = 'active' AND expires_on < :t RETURNING id")
                .param("t", LocalDate.now(zone)).query(UUID.class).list();
        ids.forEach(id -> audit.system("listing.expired", "listing", id, Map.of()));
        return ids.size();
    }

    public int purgeCodes() {
        return jdbc.sql("""
                UPDATE listings SET code_ciphertext = NULL, code_dek_enc = NULL
                WHERE code_ciphertext IS NOT NULL AND status IN ('withdrawn', 'sold', 'expired', 'rejected')
                  AND updated_at < now() - interval '30 days'
                  AND NOT EXISTS (SELECT 1 FROM deals d WHERE d.listing_id = listings.id
                                  AND (d.status IN ('paid', 'disputed') OR d.completed_at > now() - interval '30 days'))
                """).update();
    }

    private void safe(String name, Runnable task) {
        try {
            task.run();
        } catch (Exception e) {
            log.error("Job {} failed", name, e);
        }
    }
}
