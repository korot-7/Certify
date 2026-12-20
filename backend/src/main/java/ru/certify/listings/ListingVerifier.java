package ru.certify.listings;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import ru.certify.audit.AuditService;
import ru.certify.common.Json;
import ru.certify.common.Money;
import ru.certify.crypto.CryptoService;
import ru.certify.notify.NotificationService;
import ru.certify.stores.StoreCheck;
import ru.certify.stores.StoreGatewayRegistry;
import ru.certify.stores.StoreRow;
import ru.certify.stores.StoreService;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

@Service
public class ListingVerifier {

    private final JdbcClient jdbc;
    private final StoreService stores;
    private final StoreGatewayRegistry gateways;
    private final CryptoService crypto;
    private final AuditService audit;
    private final NotificationService notifications;

    public ListingVerifier(JdbcClient jdbc, StoreService stores, StoreGatewayRegistry gateways, CryptoService crypto,
                           AuditService audit, NotificationService notifications) {
        this.jdbc = jdbc;
        this.stores = stores;
        this.gateways = gateways;
        this.crypto = crypto;
        this.audit = audit;
        this.notifications = notifications;
    }

    private record Pending(UUID sellerId, UUID storeId, long balance, LocalDate expiresOn, byte[] ct, byte[] dek) {
    }

    @Async
    public void verifyAsync(UUID listingId) {
        verify(listingId);
    }

    public void verify(UUID listingId) {
        Pending p = jdbc.sql("""
                        SELECT seller_id, store_id, balance, expires_on, code_ciphertext, code_dek_enc
                        FROM listings WHERE id = :id AND status = 'on_check'
                        """)
                .param("id", listingId)
                .query((rs, i) -> new Pending(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getLong(3),
                        rs.getObject(4, LocalDate.class), rs.getBytes(5), rs.getBytes(6)))
                .optional().orElse(null);
        if (p == null || p.ct() == null) {
            return;
        }
        StoreRow store = stores.get(p.storeId());
        CryptoService.CodeSecret secret = crypto.openCode(p.ct(), p.dek());
        StoreCheck check = gateways.check(store, secret.code(), secret.pin(), p.balance(), p.expiresOn());
        String result = switch (check.status()) {
            case "valid" -> check.balance() != null && check.balance() < p.balance() ? "mismatch" : "valid";
            default -> check.status();
        };
        jdbc.sql("INSERT INTO verifications (listing_id, method, result, response) VALUES (:l, 'api', :r, CAST(:resp AS jsonb))")
                .param("l", listingId).param("r", result).param("resp", Json.write(check.toMap())).update();
        Map<String, Object> payload = Map.of("listing_id", listingId.toString());
        switch (result) {
            case "valid" -> {
                jdbc.sql("""
                                UPDATE listings SET status = 'active', verification_method = 'api', verified_at = now(), updated_at = now()
                                WHERE id = :id AND status = 'on_check'
                                """).param("id", listingId).update();
                audit.system("listing.approved", "listing", listingId, Map.of("method", "api"));
                notifications.notify(p.sellerId(), "listing.approved", "Сертификат опубликован",
                        "Магазин " + store.name() + " подтвердил остаток и срок — сертификат уже в каталоге", payload);
            }
            case "mismatch" -> {
                String reason = "По данным " + store.name() + " остаток " + Money.rub(check.balance())
                        + ", а не " + Money.rub(p.balance()) + ". Примите остаток магазина и пересчитайте цену или снимите объявление";
                jdbc.sql("""
                                UPDATE listings SET status = 'draft', api_balance = :b, reject_reason = :r, updated_at = now()
                                WHERE id = :id AND status = 'on_check'
                                """).param("b", check.balance()).param("r", reason).param("id", listingId).update();
                audit.system("listing.balance_mismatch", "listing", listingId, Map.of("api_balance", check.balance()));
                notifications.notify(p.sellerId(), "listing.balance_mismatch", "Остаток не совпал", reason, payload);
            }
            case "redeemed", "not_found" -> {
                String reason = "redeemed".equals(result)
                        ? "Магазин сообщил, что сертификат уже погашен"
                        : "Магазин не нашёл сертификат с таким кодом";
                jdbc.sql("""
                                UPDATE listings SET status = 'rejected', reject_reason = :r, updated_at = now()
                                WHERE id = :id AND status = 'on_check'
                                """).param("r", reason).param("id", listingId).update();
                audit.system("listing.rejected", "listing", listingId, Map.of("method", "api", "reason", result));
                notifications.notify(p.sellerId(), "listing.rejected", "Сертификат не прошёл проверку", reason, payload);
            }
            default -> {
                jdbc.sql("UPDATE listings SET manual_check = true, updated_at = now() WHERE id = :id AND status = 'on_check'")
                        .param("id", listingId).update();
                audit.system("listing.sent_to_moderation", "listing", listingId, Map.of("api_error", String.valueOf(check.error())));
                notifications.notify(p.sellerId(), "listing.manual_check", "Проверим в течение 24 часов",
                        "Магазин " + store.name() + " не ответил вовремя — сертификат проверит модератор", payload);
            }
        }
    }
}
