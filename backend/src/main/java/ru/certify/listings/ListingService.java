package ru.certify.listings;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.certify.audit.AuditService;
import ru.certify.common.Cursor;
import ru.certify.common.Errors;
import ru.certify.common.Money;
import ru.certify.common.PageResponse;
import ru.certify.config.AppProperties;
import ru.certify.crypto.CryptoService;
import ru.certify.notify.NotificationService;
import ru.certify.security.AuthUser;
import ru.certify.settings.SettingsService;
import ru.certify.storage.FileKeys;
import ru.certify.stores.StoreRow;
import ru.certify.stores.StoreService;
import ru.certify.users.UserRow;
import ru.certify.users.UserService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

@Service
public class ListingService {

    private final JdbcClient jdbc;
    private final UserService users;
    private final StoreService stores;
    private final SettingsService settings;
    private final CryptoService crypto;
    private final AuditService audit;
    private final NotificationService notifications;
    private final ListingVerifier verifier;
    private final FileKeys fileKeys;
    private final ZoneId zone;

    public ListingService(JdbcClient jdbc, UserService users, StoreService stores, SettingsService settings,
                          CryptoService crypto, AuditService audit, NotificationService notifications,
                          ListingVerifier verifier, FileKeys fileKeys, AppProperties props) {
        this.jdbc = jdbc;
        this.users = users;
        this.stores = stores;
        this.settings = settings;
        this.crypto = crypto;
        this.audit = audit;
        this.notifications = notifications;
        this.verifier = verifier;
        this.fileKeys = fileKeys;
        this.zone = ZoneId.of(props.zone());
    }

    public ZoneId zone() {
        return zone;
    }

    public record CreateRequest(UUID storeId, String code, String pin, String fileKey, Long faceValue, Long balance,
                                LocalDate expiresOn, Long price) {
    }

    public record CreateResult(UUID id, String status, long commission, long payoutAmount, double commissionRate,
                               Map<String, Object> verification) {
    }

    public Optional<ListingRow> find(UUID id) {
        return jdbc.sql(ListingRow.SELECT + " WHERE l.id = :id").param("id", id).query(ListingRow::map).optional();
    }

    public ListingRow get(UUID id) {
        return find(id).orElseThrow(Errors::notFound);
    }

    public void validatePrice(long price, long balance) {
        long min = BigDecimal.valueOf(balance).multiply(settings.priceMinShare()).setScale(0, RoundingMode.CEILING).longValue();
        if (price < min || price > balance) {
            throw Errors.unprocessable("price_out_of_range",
                    "Цена должна быть от " + Money.rub(min) + " до " + Money.rub(balance),
                    Map.of("field", "price", "min", min, "max", balance));
        }
    }

    private void validate(CreateRequest r, StoreRow store) {
        if (r.faceValue() == null || r.balance() == null || r.price() == null || r.expiresOn() == null) {
            throw Errors.unprocessable("missing_fields", "Заполните номинал, остаток, срок действия и цену");
        }
        long faceMin = settings.faceValueMin();
        long faceMax = settings.faceValueMax();
        if (r.faceValue() < faceMin || r.faceValue() > faceMax) {
            throw Errors.unprocessable("face_value_out_of_range",
                    "Номинал должен быть от " + Money.rub(faceMin) + " до " + Money.rub(faceMax), Map.of("field", "face_value"));
        }
        if (r.balance() <= 0 || r.balance() > r.faceValue()) {
            throw Errors.unprocessable("balance_out_of_range", "Остаток должен быть больше нуля и не больше номинала",
                    Map.of("field", "balance"));
        }
        validatePrice(r.price(), r.balance());
        int minDays = settings.minDaysToExpiry();
        if (r.expiresOn().isBefore(LocalDate.now(zone).plusDays(minDays))) {
            throw Errors.unprocessable("expires_too_soon", "До окончания срока должно быть не меньше " + minDays + " дней",
                    Map.of("field", "expires_on"));
        }
        boolean hasCode = r.code() != null && !r.code().isBlank();
        if (!hasCode && (r.fileKey() == null || r.fileKey().isBlank())) {
            throw Errors.unprocessable("code_required", "Введите код сертификата или загрузите файл", Map.of("field", "code"));
        }
        if (hasCode && r.code().trim().length() > 128) {
            throw Errors.unprocessable("code_format", "Код слишком длинный", Map.of("field", "code"));
        }
        if (hasCode && store.codePattern() != null && !store.codePattern().isBlank()) {
            try {
                if (!Pattern.compile(store.codePattern()).matcher(r.code().trim()).matches()) {
                    throw Errors.unprocessable("code_format", "Код не похож на сертификат " + store.name(), Map.of("field", "code"));
                }
            } catch (PatternSyntaxException ignored) {
            }
        }
        if (hasCode && store.hasPin() && (r.pin() == null || r.pin().isBlank())) {
            throw Errors.unprocessable("pin_required", "Для сертификатов " + store.name() + " нужен PIN", Map.of("field", "pin"));
        }
    }

    public CreateResult create(AuthUser auth, CreateRequest r) {
        UserRow seller = users.requireTrader(auth.id());
        if (r.storeId() == null) {
            throw Errors.unprocessable("store_required", "Выберите магазин");
        }
        StoreRow store = stores.find(r.storeId()).filter(StoreRow::isActive)
                .orElseThrow(() -> Errors.unprocessable("store_not_available", "Магазин недоступен для размещения"));
        validate(r, store);
        String code = r.code() == null || r.code().isBlank() ? null : r.code().trim();
        String pin = r.pin() == null || r.pin().isBlank() ? null : r.pin().trim();
        if (r.fileKey() != null && !r.fileKey().isBlank()) {
            fileKeys.requireOwned(seller.id(), "certificate", r.fileKey());
        }
        String fingerprint = code == null ? null : crypto.fingerprint(store.slug() + ":" + code);
        if (fingerprint != null) {
            releaseOwnFingerprint(seller.id(), fingerprint);
        }
        CryptoService.SealedCode sealed = code == null ? null : crypto.sealCode(code, pin);
        BigDecimal rate = takeCommissionRate(seller.id());
        boolean manual = store.integration() == null || code == null;
        UUID id;
        try {
            id = jdbc.sql("""
                            INSERT INTO listings (seller_id, store_id, face_value, balance, price, commission_rate, expires_on,
                                                  code_ciphertext, code_dek_enc, code_fingerprint, file_key, status, manual_check)
                            VALUES (:seller, :store, :face, :balance, :price, :rate, :exp, :ct, :dek, :fp, :file, 'on_check', :manual)
                            RETURNING id
                            """)
                    .param("seller", seller.id()).param("store", store.id()).param("face", r.faceValue())
                    .param("balance", r.balance()).param("price", r.price()).param("rate", rate)
                    .param("exp", r.expiresOn())
                    .param("ct", sealed == null ? null : sealed.ciphertext())
                    .param("dek", sealed == null ? null : sealed.dekEncrypted())
                    .param("fp", fingerprint).param("file", r.fileKey() == null || r.fileKey().isBlank() ? null : r.fileKey())
                    .param("manual", manual)
                    .query(UUID.class).single();
        } catch (DuplicateKeyException e) {
            UUID existing = jdbc.sql("SELECT id FROM listings WHERE code_fingerprint = :fp").param("fp", fingerprint)
                    .query(UUID.class).optional().orElse(null);
            audit.log(seller.id(), "listing.duplicate_code", "listing", existing,
                    Map.of("seller_id", seller.id().toString(), "store", store.name()));
            notifications.notifyStaff("moderator", "listing.suspicious", "Подозрительное размещение",
                    "Пользователь " + seller.email() + " пытается разместить уже размещённый код " + store.name(),
                    Map.of("user_id", seller.id().toString()));
            throw Errors.conflict("duplicate_code", "Такой сертификат уже размещён на Certify");
        }
        audit.log(seller.id(), "listing.created", "listing", id, Map.of("store", store.name(), "price", r.price()));
        long commission = Money.commission(r.price(), rate);
        Map<String, Object> verification = new HashMap<>();
        if (manual) {
            verification.put("method", "moderator");
            verification.put("expected_within_sec", 86400);
        } else {
            verification.put("method", "api");
            verification.put("expected_within_sec", 10);
            verifier.verifyAsync(id);
        }
        return new CreateResult(id, "on_check", commission, r.price() - commission, rate.doubleValue(), verification);
    }

    private void releaseOwnFingerprint(UUID sellerId, String fingerprint) {
        jdbc.sql("""
                        UPDATE listings SET code_fingerprint = NULL
                        WHERE code_fingerprint = :fp AND seller_id = :s AND status IN ('withdrawn', 'expired', 'draft')
                        """)
                .param("fp", fingerprint).param("s", sellerId).update();
    }

    private BigDecimal takeCommissionRate(UUID sellerId) {
        int updated = jdbc.sql("UPDATE users SET commission_discounts = commission_discounts - 1 WHERE id = :u AND commission_discounts > 0")
                .param("u", sellerId).update();
        return updated > 0 ? settings.referralCommissionRate() : settings.commissionRate();
    }

    public record CatalogQuery(UUID storeId, String category, String q, Long faceMin, Long faceMax, Integer minDiscount,
                               LocalDate expiresAfter, String sort, Integer limit, String cursor) {
    }

    public record CatalogPage(List<ListingViews.ListingCard> items, String nextCursor, int total) {
    }

    public CatalogPage catalog(CatalogQuery q) {
        int limit = Cursor.limit(q.limit());
        int offset = Cursor.offset(q.cursor());
        StringBuilder where = new StringBuilder("""
                 WHERE l.status = 'active' AND l.expires_on >= :today AND s.is_active
                   AND u.status <> 'blocked' AND NOT u.listings_hidden
                """);
        Map<String, Object> params = new HashMap<>();
        params.put("today", LocalDate.now(zone));
        if (q.storeId() != null) {
            where.append(" AND l.store_id = :store");
            params.put("store", q.storeId());
        }
        if (q.category() != null && !q.category().isBlank()) {
            where.append(" AND s.category = CAST(:cat AS store_category)");
            params.put("cat", q.category());
        }
        if (q.q() != null && !q.q().isBlank()) {
            where.append(" AND (s.name ILIKE :q OR similarity(s.name, :qraw) > 0.3)");
            params.put("q", "%" + q.q().trim() + "%");
            params.put("qraw", q.q().trim());
        }
        if (q.faceMin() != null) {
            where.append(" AND l.face_value >= :fmin");
            params.put("fmin", q.faceMin());
        }
        if (q.faceMax() != null) {
            where.append(" AND l.face_value <= :fmax");
            params.put("fmax", q.faceMax());
        }
        if (q.minDiscount() != null && q.minDiscount() > 0) {
            where.append(" AND (l.balance - l.price) * 100.0 / l.balance >= :disc");
            params.put("disc", q.minDiscount());
        }
        if (q.expiresAfter() != null) {
            where.append(" AND l.expires_on >= :expAfter");
            params.put("expAfter", q.expiresAfter());
        }
        String order = switch (q.sort() == null ? "discount_desc" : q.sort()) {
            case "price_asc" -> "l.price ASC, l.id";
            case "expires_asc" -> "l.expires_on ASC, l.id";
            case "newest" -> "l.created_at DESC, l.id";
            default -> "(l.balance - l.price) * 1.0 / l.balance DESC, l.price ASC, l.id";
        };
        String boosted = "CASE WHEN l.boosted_until > now() THEN 0 ELSE 1 END, ";
        var spec = jdbc.sql(ListingRow.SELECT + where + " ORDER BY " + boosted + order + " LIMIT :lim OFFSET :off");
        var countSpec = jdbc.sql("SELECT count(*) FROM listings l JOIN stores s ON s.id = l.store_id JOIN users u ON u.id = l.seller_id " + where);
        for (Map.Entry<String, Object> e : params.entrySet()) {
            spec = spec.param(e.getKey(), e.getValue());
            countSpec = countSpec.param(e.getKey(), e.getValue());
        }
        List<ListingRow> rows = spec.param("lim", limit + 1).param("off", offset).query(ListingRow::map).list();
        int total = countSpec.query(Integer.class).single();
        PageResponse<ListingViews.ListingCard> page = Cursor.page(rows, offset, limit, r -> ListingViews.card(r, zone));
        return new CatalogPage(page.items(), page.nextCursor(), total);
    }

    public ListingViews.ListingCard publicCard(UUID id, Optional<AuthUser> viewer) {
        ListingRow row = get(id);
        boolean owner = viewer.map(v -> v.id().equals(row.sellerId())).orElse(false);
        boolean staff = viewer.map(v -> v.isModerator() || v.isAdmin()).orElse(false);
        boolean visible = List.of("active", "reserved", "sold").contains(row.status());
        if (!visible && !owner && !staff) {
            throw Errors.notFound();
        }
        if (!owner && "active".equals(row.status())) {
            jdbc.sql("UPDATE listings SET views_count = views_count + 1 WHERE id = :id").param("id", id).update();
        }
        return ListingViews.card(row, zone);
    }

    public PageResponse<ListingViews.MyListing> mine(UUID sellerId, String status, Integer limitParam, String cursor) {
        int limit = Cursor.limit(limitParam);
        int offset = Cursor.offset(cursor);
        String sql = ListingRow.SELECT + " WHERE l.seller_id = :s" + (status != null ? " AND l.status = CAST(:st AS listing_status)" : "")
                + " ORDER BY l.created_at DESC LIMIT :lim OFFSET :off";
        var spec = jdbc.sql(sql).param("s", sellerId).param("lim", limit + 1).param("off", offset);
        if (status != null) {
            spec = spec.param("st", status);
        }
        return Cursor.page(spec.query(ListingRow::map).list(), offset, limit, r -> ListingViews.mine(r, zone));
    }

    private ListingRow owned(UUID userId, UUID id) {
        ListingRow row = get(id);
        if (!row.sellerId().equals(userId)) {
            throw Errors.notFound();
        }
        return row;
    }

    @Transactional
    public ListingViews.MyListing changePrice(UUID userId, UUID id, long price) {
        users.requireTrader(userId);
        ListingRow row = owned(userId, id);
        if (!"active".equals(row.status())) {
            throw Errors.conflict("listing_locked", "Цену можно менять только у активного объявления");
        }
        validatePrice(price, row.balance());
        int updated = jdbc.sql("UPDATE listings SET price = :p, updated_at = now() WHERE id = :id AND status = 'active'")
                .param("p", price).param("id", id).update();
        if (updated == 0) {
            throw Errors.conflict("listing_locked", "Объявление забронировано или в сделке");
        }
        audit.log(userId, "listing.price_changed", "listing", id, Map.of("old", row.price(), "new", price));
        return ListingViews.mine(get(id), zone);
    }

    @Transactional
    public ListingViews.MyListing withdraw(UUID userId, UUID id) {
        ListingRow row = owned(userId, id);
        int updated = jdbc.sql("""
                        UPDATE listings SET status = 'withdrawn', updated_at = now()
                        WHERE id = :id AND status IN ('active', 'on_check', 'draft', 'rejected')
                        """).param("id", id).update();
        if (updated == 0) {
            throw Errors.conflict("listing_locked", "Объявление забронировано, в сделке или уже снято");
        }
        audit.log(userId, "listing.withdrawn", "listing", id, Map.of("previous_status", row.status()));
        return ListingViews.mine(get(id), zone);
    }

    @Transactional
    public ListingViews.MyListing acceptApiBalance(UUID userId, UUID id, long price) {
        users.requireTrader(userId);
        ListingRow row = owned(userId, id);
        if (!"draft".equals(row.status()) || row.apiBalance() == null) {
            throw Errors.conflict("nothing_to_accept", "Нет предложенного магазином остатка");
        }
        validatePrice(price, row.apiBalance());
        jdbc.sql("""
                        UPDATE listings SET balance = api_balance, price = :p, api_balance = NULL, status = 'active',
                               verification_method = 'api', verified_at = now(), reject_reason = NULL, updated_at = now()
                        WHERE id = :id
                        """).param("p", price).param("id", id).update();
        audit.log(userId, "listing.api_balance_accepted", "listing", id, Map.of("balance", row.apiBalance(), "price", price));
        return ListingViews.mine(get(id), zone);
    }

    public List<ListingViews.ListingCard> similar(ListingRow row) {
        List<ListingRow> rows = jdbc.sql(ListingRow.SELECT + """
                         WHERE l.status = 'active' AND l.id <> :id AND (l.store_id = :store OR s.category = CAST(:cat AS store_category))
                         ORDER BY (l.store_id = :store) DESC, l.created_at DESC LIMIT 5
                        """)
                .param("id", row.id()).param("store", row.storeId()).param("cat", row.storeCategory())
                .query(ListingRow::map).list();
        List<ListingViews.ListingCard> cards = new ArrayList<>();
        rows.forEach(r -> cards.add(ListingViews.card(r, zone)));
        return cards;
    }
}
