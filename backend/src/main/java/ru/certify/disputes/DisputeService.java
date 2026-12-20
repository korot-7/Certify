package ru.certify.disputes;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.certify.audit.AuditService;
import ru.certify.common.Cursor;
import ru.certify.common.Errors;
import ru.certify.common.Json;
import ru.certify.common.Money;
import ru.certify.common.PageResponse;
import ru.certify.common.Time;
import ru.certify.crypto.CryptoService;
import ru.certify.deals.DealRow;
import ru.certify.deals.DealService;
import ru.certify.listings.ListingRow;
import ru.certify.listings.ListingService;
import ru.certify.notify.NotificationService;
import ru.certify.payments.PaymentService;
import ru.certify.security.AuthUser;
import ru.certify.settings.SettingsService;
import ru.certify.storage.FileKeys;
import ru.certify.storage.FileTokenService;
import ru.certify.stores.StoreCheck;
import ru.certify.stores.StoreGatewayRegistry;
import ru.certify.stores.StoreRow;
import ru.certify.stores.StoreService;
import ru.certify.users.UserService;

import java.math.BigDecimal;
import java.sql.Array;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class DisputeService {

    private static final Set<String> REASONS = Set.of("redeemed", "invalid", "lower_balance", "other");

    private final JdbcClient jdbc;
    private final DealService deals;
    private final ListingService listings;
    private final StoreService stores;
    private final StoreGatewayRegistry gateways;
    private final CryptoService crypto;
    private final PaymentService payments;
    private final SettingsService settings;
    private final UserService users;
    private final FileKeys fileKeys;
    private final FileTokenService files;
    private final AuditService audit;
    private final NotificationService notifications;

    public DisputeService(JdbcClient jdbc, DealService deals, ListingService listings, StoreService stores,
                          StoreGatewayRegistry gateways, CryptoService crypto, PaymentService payments,
                          SettingsService settings, UserService users, FileKeys fileKeys, FileTokenService files,
                          AuditService audit, NotificationService notifications) {
        this.jdbc = jdbc;
        this.deals = deals;
        this.listings = listings;
        this.stores = stores;
        this.gateways = gateways;
        this.crypto = crypto;
        this.payments = payments;
        this.settings = settings;
        this.users = users;
        this.fileKeys = fileKeys;
        this.files = files;
        this.audit = audit;
        this.notifications = notifications;
    }

    public record DisputeRow(UUID id, UUID dealId, String reason, String status, Map<String, Object> storeCheckResult,
                             UUID moderatorId, String resolution, Long refundAmount, String resolutionText,
                             OffsetDateTime sellerDeadline, OffsetDateTime createdAt, OffsetDateTime resolvedAt) {
    }

    public record Message(UUID id, String authorRole, String authorName, String text, List<String> attachments,
                          OffsetDateTime createdAt) {
    }

    public record DisputeView(UUID id, UUID dealId, long dealNumber, String reason, String status,
                              OffsetDateTime sellerDeadline, Map<String, Object> storeCheckResult, String resolution,
                              Long refundAmount, String resolutionText, OffsetDateTime createdAt,
                              OffsetDateTime resolvedAt, List<Message> messages) {
    }

    private static final String SELECT = "SELECT *, store_check_result::text AS scr FROM disputes";

    private DisputeRow map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        String scr = rs.getString("scr");
        return new DisputeRow(rs.getObject("id", UUID.class), rs.getObject("deal_id", UUID.class), rs.getString("reason"),
                rs.getString("status"), scr == null ? null : Json.map(scr), rs.getObject("moderator_id", UUID.class),
                rs.getString("resolution"), (Long) rs.getObject("refund_amount"), rs.getString("resolution_text"),
                Time.ts(rs, "seller_deadline"), Time.ts(rs, "created_at"), Time.ts(rs, "resolved_at"));
    }

    public DisputeRow get(UUID id) {
        return jdbc.sql(SELECT + " WHERE id = :id").param("id", id).query(this::map).optional().orElseThrow(Errors::notFound);
    }

    @Transactional
    public DisputeView open(UUID userId, UUID dealId, String reason, String comment, List<String> attachments) {
        DealRow deal = deals.forParty(userId, dealId);
        if (!deal.buyerId().equals(userId)) {
            throw Errors.forbidden("buyer_only", "Спор открывает покупатель");
        }
        if (reason == null || !REASONS.contains(reason)) {
            throw Errors.unprocessable("bad_reason", "Выберите причину спора");
        }
        if (comment != null && comment.length() > 1000) {
            throw Errors.unprocessable("comment_too_long", "Комментарий — не больше 1000 символов");
        }
        if (deal.disputeId() != null) {
            throw Errors.conflict("dispute_exists", "Спор по этой сделке уже открыт", Map.of("dispute_id", deal.disputeId().toString()));
        }
        if (!"paid".equals(deal.status())) {
            throw Errors.conflict("deal_not_paid", "Спор можно открыть только по оплаченной сделке");
        }
        if (deal.confirmDeadline() != null && deal.confirmDeadline().isBefore(Time.now())) {
            throw Errors.unprocessable("confirm_window_closed", "Время на проверку кода истекло");
        }
        fileKeys.requireOwned(userId, "dispute", attachments);
        OffsetDateTime sellerDeadline = Time.now().plusHours(settings.sellerDisputeAnswerHours());
        UUID id = jdbc.sql("""
                        INSERT INTO disputes (deal_id, reason, status, seller_deadline) VALUES (:d, CAST(:r AS dispute_reason), 'waiting_seller', :sd)
                        RETURNING id
                        """).param("d", dealId).param("r", reason).param("sd", sellerDeadline).query(UUID.class).single();
        jdbc.sql("UPDATE deals SET status = 'disputed' WHERE id = :id AND status = 'paid'").param("id", dealId).update();
        String text = comment == null || comment.isBlank() ? reasonText(reason) : comment.trim();
        insertMessage(id, userId, text, attachments);
        audit.log(userId, "dispute.opened", "dispute", id, Map.of("deal_id", dealId.toString(), "reason", reason));
        audit.log(userId, "deal.disputed", "deal", dealId, Map.of("dispute_id", id.toString()));
        storeRecheck(id, deal, false);
        notifications.notify(deal.sellerId(), "dispute.opened", "Покупатель открыл спор",
                "По сделке № " + deal.number() + " покупатель сообщил: " + reasonText(reason).toLowerCase()
                        + ". Ответьте в течение " + settings.sellerDisputeAnswerHours() + " часов и приложите доказательства",
                Map.of("deal_id", dealId.toString(), "dispute_id", id.toString()));
        notifications.notifyStaff("moderator", "dispute.opened", "Новый спор", "Спор по сделке № " + deal.number(),
                Map.of("dispute_id", id.toString()));
        return view(get(id), userId);
    }

    static String reasonText(String reason) {
        return switch (reason) {
            case "redeemed" -> "Код уже погашен";
            case "invalid" -> "Код неверный";
            case "lower_balance" -> "Остаток меньше заявленного";
            default -> "Другая причина";
        };
    }

    private void insertMessage(UUID disputeId, UUID authorId, String text, List<String> attachments) {
        jdbc.sql("""
                        INSERT INTO dispute_messages (dispute_id, author_id, text, attachment_keys)
                        VALUES (:d, :a, :t, CAST(:k AS text[]))
                        """)
                .param("d", disputeId).param("a", authorId).param("t", text).param("k", FileKeys.toPgArray(attachments)).update();
    }

    public Map<String, Object> storeRecheck(UUID disputeId, DealRow deal, boolean byModerator) {
        ListingRow listing = listings.get(deal.listingId());
        StoreRow store = stores.get(listing.storeId());
        if (store.integration() == null || listing.codeCiphertext() == null) {
            return null;
        }
        CryptoService.CodeSecret secret = crypto.openCode(listing.codeCiphertext(), listing.codeDekEnc());
        StoreCheck check = gateways.recheck(store, secret.code(), listing.balance(), listing.expiresOn(), deal.codeRevealedAt());
        Map<String, Object> result = new HashMap<>(check.toMap());
        OffsetDateTime revealed = deal.codeRevealedAt();
        if ("redeemed".equals(check.status()) && check.lastRedeemedAt() != null && revealed != null
                && check.lastRedeemedAt().isBefore(revealed)) {
            result.put("hint", "likely_buyer");
            result.put("hint_text", "Код списан до выдачи покупателю — вероятно, спор в пользу покупателя");
        } else if ("redeemed".equals(check.status()) && check.lastRedeemedAt() != null && revealed != null) {
            result.put("hint", "likely_seller");
            result.put("hint_text", "Код списан после выдачи покупателю");
        } else if ("valid".equals(check.status()) && check.balance() != null && check.balance() < listing.balance()) {
            result.put("hint", "partial");
            result.put("hint_text", "Остаток по данным магазина " + Money.rub(check.balance()) + " вместо " + Money.rub(listing.balance()));
        }
        jdbc.sql("UPDATE disputes SET store_check_result = CAST(:r AS jsonb) WHERE id = :id")
                .param("r", Json.write(result)).param("id", disputeId).update();
        audit.system("dispute.store_rechecked", "dispute", disputeId, Map.of("status", check.status(), "by_moderator", byModerator));
        return result;
    }

    private String authorRole(DealRow deal, UUID authorId, String role) {
        if (deal.buyerId().equals(authorId)) {
            return "buyer";
        }
        if (deal.sellerId().equals(authorId)) {
            return "seller";
        }
        return "moderator".equals(role) || "admin".equals(role) ? "moderator" : "system";
    }

    public List<Message> messages(DisputeRow dispute, DealRow deal) {
        return jdbc.sql("""
                        SELECT m.id, m.author_id, u.role::text AS role, u.display_name, m.text, m.attachment_keys, m.created_at
                        FROM dispute_messages m JOIN users u ON u.id = m.author_id WHERE m.dispute_id = :d ORDER BY m.created_at
                        """)
                .param("d", dispute.id())
                .query((rs, i) -> {
                    Array array = rs.getArray("attachment_keys");
                    String[] keys = array == null ? new String[0] : (String[]) array.getArray();
                    List<String> urls = new ArrayList<>();
                    Arrays.stream(keys).forEach(k -> urls.add(files.downloadUrl(k, Duration.ofMinutes(30))));
                    UUID author = rs.getObject("author_id", UUID.class);
                    String role = authorRole(deal, author, rs.getString("role"));
                    String name = "moderator".equals(role) ? "Модератор Certify" : rs.getString("display_name");
                    return new Message(rs.getObject("id", UUID.class), role, name, rs.getString("text"), urls,
                            Time.ts(rs, "created_at"));
                }).list();
    }

    public DisputeView view(DisputeRow d, UUID viewerId) {
        DealRow deal = deals.get(d.dealId());
        return new DisputeView(d.id(), d.dealId(), deal.number(), d.reason(), d.status(), d.sellerDeadline(),
                d.storeCheckResult(), d.resolution(), d.refundAmount(), d.resolutionText(), d.createdAt(), d.resolvedAt(),
                messages(d, deal));
    }

    public DisputeView forViewer(AuthUser user, UUID id) {
        DisputeRow d = get(id);
        DealRow deal = deals.get(d.dealId());
        if (deal.roleOf(user.id()) == null && !user.isModerator()) {
            throw Errors.notFound();
        }
        return view(d, user.id());
    }

    @Transactional
    public Message addMessage(AuthUser user, UUID id, String text, List<String> attachments) {
        DisputeRow d = get(id);
        DealRow deal = deals.get(d.dealId());
        String side = deal.roleOf(user.id());
        if (side == null && !user.isModerator()) {
            throw Errors.notFound();
        }
        if ("resolved".equals(d.status())) {
            throw Errors.conflict("dispute_resolved", "Спор уже закрыт");
        }
        if (text == null || text.isBlank()) {
            throw Errors.unprocessable("text_required", "Напишите сообщение");
        }
        if (text.length() > 2000) {
            throw Errors.unprocessable("text_too_long", "Сообщение — не больше 2000 символов");
        }
        fileKeys.requireOwned(user.id(), "dispute", attachments);
        insertMessage(id, user.id(), text.trim(), attachments);
        if ("seller".equals(side) && "waiting_seller".equals(d.status())) {
            jdbc.sql("UPDATE disputes SET status = 'in_review' WHERE id = :id").param("id", id).update();
        }
        if (side == null) {
            jdbc.sql("UPDATE disputes SET status = 'in_review', moderator_id = coalesce(moderator_id, :m) WHERE id = :id AND status <> 'resolved'")
                    .param("m", user.id()).param("id", id).update();
        }
        audit.log(user.id(), "dispute.message", "dispute", id, Map.of("author_role", side == null ? "moderator" : side,
                "attachments", attachments == null ? 0 : attachments.size()));
        Map<String, Object> payload = Map.of("deal_id", deal.id().toString(), "dispute_id", id.toString());
        if (!"buyer".equals(side)) {
            notifications.notify(deal.buyerId(), "dispute.message", "Новое сообщение в споре", "Сделка № " + deal.number(), payload);
        }
        if (!"seller".equals(side)) {
            notifications.notify(deal.sellerId(), "dispute.message", "Новое сообщение в споре", "Сделка № " + deal.number(), payload);
        }
        List<Message> all = messages(get(id), deal);
        return all.get(all.size() - 1);
    }

    public PageResponse<Map<String, Object>> adminList(String status, Integer limitParam, String cursor) {
        int limit = Cursor.limit(limitParam);
        int offset = Cursor.offset(cursor);
        String sql = """
                SELECT ds.id, ds.deal_id, d.number, ds.reason::text AS reason, ds.status::text AS status, ds.seller_deadline,
                       ds.created_at, ds.resolution::text AS resolution, d.amount, s.name AS store_name,
                       b.display_name AS buyer_name, se.display_name AS seller_name, ds.moderator_id,
                       ds.store_check_result ->> 'hint' AS hint
                FROM disputes ds JOIN deals d ON d.id = ds.deal_id JOIN listings l ON l.id = d.listing_id
                JOIN stores s ON s.id = l.store_id JOIN users b ON b.id = d.buyer_id JOIN users se ON se.id = d.seller_id
                """ + (status != null ? " WHERE ds.status = CAST(:st AS dispute_status)" : "")
                + " ORDER BY ds.created_at DESC LIMIT :lim OFFSET :off";
        var spec = jdbc.sql(sql).param("lim", limit + 1).param("off", offset);
        if (status != null) {
            spec = spec.param("st", status);
        }
        List<Map<String, Object>> rows = spec.query((rs, i) -> {
            Map<String, Object> m = new HashMap<>();
            m.put("id", rs.getObject("id", UUID.class));
            m.put("deal_id", rs.getObject("deal_id", UUID.class));
            m.put("deal_number", rs.getLong("number"));
            m.put("reason", rs.getString("reason"));
            m.put("status", rs.getString("status"));
            m.put("seller_deadline", Time.ts(rs, "seller_deadline"));
            m.put("created_at", Time.ts(rs, "created_at"));
            m.put("resolution", rs.getString("resolution"));
            m.put("amount", rs.getLong("amount"));
            m.put("store_name", rs.getString("store_name"));
            m.put("buyer_name", rs.getString("buyer_name"));
            m.put("seller_name", rs.getString("seller_name"));
            m.put("moderator_id", rs.getObject("moderator_id", UUID.class));
            m.put("hint", rs.getString("hint"));
            return m;
        }).list();
        return Cursor.page(rows, offset, limit, r -> r);
    }

    public Map<String, Object> adminDetail(AuthUser moderator, UUID id) {
        DisputeRow d = get(id);
        DealRow deal = deals.get(d.dealId());
        if (d.moderatorId() == null && !"resolved".equals(d.status())) {
            jdbc.sql("UPDATE disputes SET moderator_id = :m WHERE id = :id AND moderator_id IS NULL")
                    .param("m", moderator.id()).param("id", id).update();
        }
        Map<String, Object> result = new HashMap<>();
        result.put("dispute", view(get(id), moderator.id()));
        Map<String, Object> dealMap = new HashMap<>();
        dealMap.put("id", deal.id());
        dealMap.put("number", deal.number());
        dealMap.put("status", deal.status());
        dealMap.put("amount", deal.amount());
        dealMap.put("commission", deal.commission());
        dealMap.put("code_revealed_at", deal.codeRevealedAt());
        dealMap.put("confirm_deadline", deal.confirmDeadline());
        dealMap.put("created_at", deal.createdAt());
        result.put("deal", dealMap);
        ListingRow listing = listings.get(deal.listingId());
        result.put("listing", ru.certify.listings.ListingViews.mine(listing, listings.zone()));
        result.put("buyer", users.publicUser(deal.buyerId()));
        result.put("seller", users.publicUser(deal.sellerId()));
        result.put("buyer_disputes", countDisputes("d.buyer_id", deal.buyerId()));
        result.put("seller_disputes", countDisputes("d.seller_id", deal.sellerId()));
        result.put("audit", jdbc.sql("""
                        SELECT a.id, a.at, a.action, a.entity_type, a.entity_id, a.details::text AS details,
                               a.actor_id, u.display_name AS actor_name, u.role::text AS actor_role
                        FROM audit_log a LEFT JOIN users u ON u.id = a.actor_id
                        WHERE (a.entity_type = 'deal' AND a.entity_id = :deal)
                           OR (a.entity_type = 'listing' AND a.entity_id = :listing)
                           OR (a.entity_type = 'dispute' AND a.entity_id = :dispute)
                        ORDER BY a.at
                        """)
                .param("deal", deal.id()).param("listing", listing.id()).param("dispute", id)
                .query((rs, i) -> {
                    Map<String, Object> m = new HashMap<>();
                    m.put("id", rs.getLong("id"));
                    m.put("at", Time.ts(rs, "at"));
                    m.put("action", rs.getString("action"));
                    m.put("entity_type", rs.getString("entity_type"));
                    m.put("details", Json.map(rs.getString("details")));
                    m.put("actor_name", rs.getString("actor_name") == null ? "Система" : rs.getString("actor_name"));
                    m.put("actor_role", rs.getString("actor_role"));
                    return m;
                }).list());
        audit.log(moderator.id(), "dispute.viewed", "dispute", id, Map.of());
        return result;
    }

    private int countDisputes(String column, UUID userId) {
        return jdbc.sql("SELECT count(*) FROM disputes ds JOIN deals d ON d.id = ds.deal_id WHERE " + column + " = :u")
                .param("u", userId).query(Integer.class).single();
    }

    @Transactional
    public Map<String, Object> adminRecheck(AuthUser moderator, UUID id) {
        DisputeRow d = get(id);
        DealRow deal = deals.get(d.dealId());
        Map<String, Object> result = storeRecheck(id, deal, true);
        audit.log(moderator.id(), "dispute.recheck", "dispute", id, Map.of());
        if (result == null) {
            throw Errors.unprocessable("no_integration", "У магазина нет интеграции — проверьте остаток вручную на странице магазина");
        }
        return result;
    }

    public record ResolveResult(UUID id, String status, String dealStatus, long refund, long payout) {
    }

    @Transactional
    public ResolveResult resolve(AuthUser moderator, UUID id, String resolution, Long refundAmount, String text) {
        DisputeRow d = get(id);
        if ("resolved".equals(d.status())) {
            throw Errors.conflict("dispute_resolved", "Спор уже решён");
        }
        if (text == null || text.isBlank()) {
            throw Errors.unprocessable("text_required", "Опишите обоснование решения");
        }
        DealRow deal = deals.get(d.dealId());
        if (!"disputed".equals(deal.status())) {
            throw Errors.conflict("deal_state_changed", "Сделка не в статусе спора");
        }
        long refund;
        long payout;
        String dealStatus;
        switch (resolution == null ? "" : resolution) {
            case "buyer" -> {
                refund = deal.amount();
                payout = 0;
                payments.refund(deal.id(), refund);
                jdbc.sql("UPDATE deals SET status = 'refunded', completed_at = now(), completion_type = 'dispute' WHERE id = :id")
                        .param("id", deal.id()).update();
                jdbc.sql("UPDATE listings SET status = 'rejected', reject_reason = 'Спор решён в пользу покупателя', updated_at = now() WHERE id = :id")
                        .param("id", deal.listingId()).update();
                dealStatus = "refunded";
                registerLoss(deal.sellerId(), true);
            }
            case "seller" -> {
                refund = 0;
                payout = deal.amount() - deal.commission();
                deals.complete(deal, "dispute", moderator.id(), deal.commission(), payout, "disputed");
                dealStatus = "completed";
                registerLoss(deal.buyerId(), false);
            }
            case "partial" -> {
                if (refundAmount == null || refundAmount <= 0 || refundAmount >= deal.amount()) {
                    throw Errors.unprocessable("bad_refund_amount", "Сумма возврата должна быть больше 0 и меньше " + Money.rub(deal.amount()));
                }
                refund = refundAmount;
                long rest = deal.amount() - refund;
                BigDecimal rate = listings.get(deal.listingId()).commissionRate();
                long commission = Money.commission(rest, rate);
                payout = rest - commission;
                payments.refund(deal.id(), refund);
                deals.complete(deal, "dispute", moderator.id(), commission, payout, "disputed");
                dealStatus = "completed";
                registerLoss(deal.sellerId(), true);
            }
            default -> throw Errors.unprocessable("bad_resolution", "Выберите решение: buyer, seller или partial");
        }
        jdbc.sql("""
                        UPDATE disputes SET status = 'resolved', resolution = CAST(:r AS dispute_resolution), refund_amount = :ra,
                               resolution_text = :t, moderator_id = :m, resolved_at = now()
                        WHERE id = :id
                        """)
                .param("r", resolution).param("ra", refund).param("t", text.trim()).param("m", moderator.id()).param("id", id).update();
        insertMessage(id, moderator.id(), "Решение: " + text.trim(), List.of());
        audit.log(moderator.id(), "dispute.resolved", "dispute", id,
                Map.of("resolution", resolution, "refund", refund, "payout", payout, "text", text.trim()));
        Map<String, Object> payload = Map.of("deal_id", deal.id().toString(), "dispute_id", id.toString());
        String title = "Спор по сделке № " + deal.number() + " решён";
        String buyerText = switch (resolution) {
            case "buyer" -> "Решение в вашу пользу: " + Money.rub(refund) + " вернутся на карту. " + text.trim();
            case "partial" -> "Частичный возврат " + Money.rub(refund) + ". " + text.trim();
            default -> "Решение в пользу продавца. " + text.trim();
        };
        String sellerText = switch (resolution) {
            case "buyer" -> "Решение в пользу покупателя, деньги возвращены покупателю. " + text.trim();
            case "partial" -> "Частичное решение: вам будет выплачено " + Money.rub(payout) + ". " + text.trim();
            default -> "Решение в вашу пользу: выплата " + Money.rub(payout) + ". " + text.trim();
        };
        notifications.notify(deal.buyerId(), "dispute.resolved", title, buyerText, payload);
        notifications.notify(deal.sellerId(), "dispute.resolved", title, sellerText, payload);
        return new ResolveResult(id, "resolved", dealStatus, refund, payout);
    }

    private void registerLoss(UUID userId, boolean asSeller) {
        jdbc.sql("UPDATE users SET disputes_lost = disputes_lost + 1 WHERE id = :u").param("u", userId).update();
        users.recalculateRating(userId);
        if (!asSeller) {
            return;
        }
        int lost = jdbc.sql("""
                        SELECT count(*) FROM disputes ds JOIN deals d ON d.id = ds.deal_id
                        WHERE d.seller_id = :u AND ds.resolution IN ('buyer', 'partial')
                        """).param("u", userId).query(Integer.class).single() + 1;
        if (lost >= 3) {
            jdbc.sql("UPDATE users SET listings_hidden = true WHERE id = :u").param("u", userId).update();
            audit.system("user.listings_hidden", "user", userId, Map.of("disputes_lost", lost));
            notifications.notifyStaff("moderator", "user.block_suggested", "Продавец проиграл 3 спора",
                    "Объявления продавца скрыты из каталога. Рассмотрите блокировку", Map.of("user_id", userId.toString()));
        }
    }

    public void escalateOverdueSellerAnswers() {
        List<UUID> overdue = jdbc.sql("SELECT id FROM disputes WHERE status = 'waiting_seller' AND seller_deadline < now()")
                .query(UUID.class).list();
        for (UUID id : overdue) {
            jdbc.sql("UPDATE disputes SET status = 'in_review' WHERE id = :id AND status = 'waiting_seller'").param("id", id).update();
            audit.system("dispute.seller_timeout", "dispute", id, Map.of());
        }
    }
}
