package ru.certify.admin;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import ru.certify.audit.AuditService;
import ru.certify.common.Cursor;
import ru.certify.common.Errors;
import ru.certify.common.PageResponse;
import ru.certify.common.Time;
import ru.certify.crypto.CryptoService;
import ru.certify.listings.ListingRow;
import ru.certify.listings.ListingService;
import ru.certify.listings.ListingViews;
import ru.certify.notify.NotificationService;
import ru.certify.reviews.ReviewService;
import ru.certify.security.AuthUser;
import ru.certify.security.CurrentUser;
import ru.certify.storage.FileTokenService;
import ru.certify.stores.StoreRow;
import ru.certify.stores.StoreService;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('MODERATOR')")
public class AdminModerationController {

    private static final Map<String, String> REJECT_REASONS = Map.of(
            "redeemed", "Сертификат уже погашен",
            "balance_mismatch", "Остаток не совпадает с указанным",
            "expired", "Срок действия истёк или указан неверно",
            "not_found", "Сертификат не найден в магазине",
            "fraud_suspected", "Подозрение на мошенничество",
            "other", "Не прошёл проверку");

    private final JdbcClient jdbc;
    private final ListingService listings;
    private final StoreService stores;
    private final CryptoService crypto;
    private final FileTokenService files;
    private final AuditService audit;
    private final NotificationService notifications;
    private final ReviewService reviews;

    public AdminModerationController(JdbcClient jdbc, ListingService listings, StoreService stores, CryptoService crypto,
                                     FileTokenService files, AuditService audit, NotificationService notifications,
                                     ReviewService reviews) {
        this.jdbc = jdbc;
        this.listings = listings;
        this.stores = stores;
        this.crypto = crypto;
        this.files = files;
        this.audit = audit;
        this.notifications = notifications;
        this.reviews = reviews;
    }

    public record QueueItem(ListingViews.MyListing listing, String sellerEmail, String takenByName, boolean takenByMe) {
    }

    public record RejectRequest(String reason, String comment, Boolean escalateToBlock) {
    }

    @GetMapping("/verification-queue")
    public PageResponse<QueueItem> queue(@RequestParam(required = false) Integer limit,
                                         @RequestParam(required = false) String cursor) {
        AuthUser me = CurrentUser.get();
        int lim = Cursor.limit(limit);
        int offset = Cursor.offset(cursor);
        List<ListingRow> rows = jdbc.sql(ListingRow.SELECT + " WHERE l.status = 'on_check' AND l.manual_check ORDER BY l.created_at LIMIT :lim OFFSET :off")
                .param("lim", lim + 1).param("off", offset).query(ListingRow::map).list();
        return Cursor.page(rows, offset, lim, r -> {
            String email = jdbc.sql("SELECT email FROM users WHERE id = :id").param("id", r.sellerId()).query(String.class).single();
            boolean active = r.takenUntil() != null && r.takenUntil().isAfter(Time.now());
            String takenBy = active ? jdbc.sql("SELECT display_name FROM users WHERE id = :id").param("id", r.takenBy())
                    .query(String.class).single() : null;
            return new QueueItem(ListingViews.mine(r, listings.zone()), email, takenBy, active && me.id().equals(r.takenBy()));
        });
    }

    private ListingRow queued(UUID id) {
        ListingRow row = listings.get(id);
        if (!"on_check".equals(row.status())) {
            throw Errors.conflict("not_in_queue", "Объявление уже не ждёт проверки");
        }
        return row;
    }

    private ListingRow takenByMe(UUID id, AuthUser me) {
        ListingRow row = queued(id);
        if (!me.id().equals(row.takenBy()) || row.takenUntil() == null || row.takenUntil().isBefore(Time.now())) {
            throw Errors.conflict("not_taken", "Сначала возьмите объявление в работу");
        }
        return row;
    }

    @PostMapping("/listings/{id}/take")
    @Transactional
    public Map<String, Object> take(@PathVariable UUID id) {
        AuthUser me = CurrentUser.get();
        queued(id);
        int updated = jdbc.sql("""
                        UPDATE listings SET taken_by = :m, taken_until = now() + interval '30 minutes'
                        WHERE id = :id AND status = 'on_check' AND (taken_until IS NULL OR taken_until < now() OR taken_by = :m)
                        """).param("m", me.id()).param("id", id).update();
        if (updated == 0) {
            throw Errors.conflict("taken_by_other", "Объявление уже проверяет другой модератор");
        }
        audit.log(me.id(), "listing.taken", "listing", id, Map.of());
        ListingRow row = listings.get(id);
        return Map.of("id", id, "taken_until", row.takenUntil());
    }

    @GetMapping("/listings/{id}/code")
    public ResponseEntity<Map<String, Object>> code(@PathVariable UUID id) {
        AuthUser me = CurrentUser.get();
        ListingRow row = takenByMe(id, me);
        StoreRow store = stores.get(row.storeId());
        Map<String, Object> result = new HashMap<>();
        if (row.codeCiphertext() != null) {
            CryptoService.CodeSecret secret = crypto.openCode(row.codeCiphertext(), row.codeDekEnc());
            result.put("code", secret.code());
            result.put("pin", secret.pin());
        } else {
            result.put("code", null);
            result.put("pin", null);
        }
        result.put("file_url", row.fileKey() == null ? null : files.downloadUrl(row.fileKey(), Duration.ofMinutes(5)));
        result.put("balance_check_url", store.balanceCheckUrl());
        audit.log(me.id(), "code.viewed_by_moderator", "listing", id, Map.of());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }

    @PostMapping("/listings/{id}/approve")
    @Transactional
    public ListingViews.MyListing approve(@PathVariable UUID id) {
        AuthUser me = CurrentUser.get();
        ListingRow row = takenByMe(id, me);
        jdbc.sql("""
                        UPDATE listings SET status = 'active', verification_method = 'moderator', verified_at = now(),
                               taken_by = NULL, taken_until = NULL, manual_check = false, updated_at = now()
                        WHERE id = :id
                        """).param("id", id).update();
        jdbc.sql("INSERT INTO verifications (listing_id, method, result, moderator_id) VALUES (:l, 'moderator', 'valid', :m)")
                .param("l", id).param("m", me.id()).update();
        audit.log(me.id(), "listing.approved", "listing", id, Map.of("method", "moderator"));
        notifications.notify(row.sellerId(), "listing.approved", "Сертификат опубликован",
                "Модератор проверил сертификат " + row.storeName() + " — он уже в каталоге", Map.of("listing_id", id.toString()));
        return ListingViews.mine(listings.get(id), listings.zone());
    }

    @PostMapping("/listings/{id}/reject")
    @Transactional
    public ListingViews.MyListing reject(@PathVariable UUID id, @RequestBody RejectRequest request) {
        AuthUser me = CurrentUser.get();
        ListingRow row = takenByMe(id, me);
        String base = REJECT_REASONS.get(request.reason());
        if (base == null) {
            throw Errors.unprocessable("bad_reason", "Выберите причину отказа");
        }
        String text = request.comment() == null || request.comment().isBlank() ? base : base + ": " + request.comment().trim();
        jdbc.sql("""
                        UPDATE listings SET status = 'rejected', reject_reason = :r, taken_by = NULL, taken_until = NULL, updated_at = now()
                        WHERE id = :id
                        """).param("r", text).param("id", id).update();
        jdbc.sql("""
                        INSERT INTO verifications (listing_id, method, result, response, moderator_id)
                        VALUES (:l, 'moderator', :res, CAST(:resp AS jsonb), :m)
                        """)
                .param("l", id).param("res", "redeemed".equals(request.reason()) ? "redeemed" : "mismatch")
                .param("resp", ru.certify.common.Json.write(Map.of("reason", request.reason(), "comment", String.valueOf(request.comment()))))
                .param("m", me.id()).update();
        boolean escalate = Boolean.TRUE.equals(request.escalateToBlock());
        audit.log(me.id(), "listing.rejected", "listing", id, Map.of("reason", request.reason(), "escalate", escalate));
        if (escalate) {
            audit.log(me.id(), "user.block_requested", "user", row.sellerId(), Map.of("listing_id", id.toString()));
        }
        notifications.notify(row.sellerId(), "listing.rejected", "Сертификат не прошёл проверку", text,
                Map.of("listing_id", id.toString()));
        return ListingViews.mine(listings.get(id), listings.zone());
    }

    @GetMapping("/reviews/moderation")
    public List<Map<String, Object>> reviewQueue() {
        return reviews.moderationQueue();
    }

    @PostMapping("/reviews/{id}/publish")
    public Map<String, Object> publish(@PathVariable UUID id) {
        reviews.moderate(CurrentUser.get().id(), id, true);
        return Map.of("id", id, "published", true);
    }

    @PostMapping("/reviews/{id}/remove")
    public Map<String, Object> remove(@PathVariable UUID id) {
        reviews.moderate(CurrentUser.get().id(), id, false);
        return Map.of("id", id, "removed", true);
    }
}
