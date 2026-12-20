package ru.certify.reviews;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.certify.audit.AuditService;
import ru.certify.common.Cursor;
import ru.certify.common.Errors;
import ru.certify.common.PageResponse;
import ru.certify.common.Time;
import ru.certify.deals.DealRow;
import ru.certify.deals.DealService;
import ru.certify.notify.NotificationService;
import ru.certify.users.UserService;
import ru.certify.users.UserViews;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class ReviewService {

    private static final Pattern CONTACTS = Pattern.compile(
            "(\\+?\\d[\\d\\s()-]{8,}\\d)|([\\w.+-]+@[\\w-]+\\.[\\w.]+)|(t\\.me/)|(@[a-zA-Z0-9_]{4,})|(https?://)|(whats ?app)|(телеграм)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern RUDE = Pattern.compile(
            "(дурак|идиот|урод|мошенни[кц]|сволоч|тупой|тупая|придур|козел|козёл|скотина|fuck|shit)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private final JdbcClient jdbc;
    private final DealService deals;
    private final UserService users;
    private final AuditService audit;
    private final NotificationService notifications;

    public ReviewService(JdbcClient jdbc, DealService deals, UserService users, AuditService audit,
                         NotificationService notifications) {
        this.jdbc = jdbc;
        this.deals = deals;
        this.users = users;
        this.audit = audit;
        this.notifications = notifications;
    }

    public record ReviewView(UUID id, UserViews.PublicUser author, String authorRole, int score, String text,
                             boolean onModeration, OffsetDateTime createdAt) {
    }

    @Transactional
    public ReviewView create(UUID userId, UUID dealId, Integer score, String text) {
        DealRow deal = deals.forParty(userId, dealId);
        if (score == null || score < 1 || score > 5) {
            throw Errors.unprocessable("bad_score", "Оценка — от 1 до 5");
        }
        String clean = text == null ? null : text.trim();
        if (clean != null && clean.length() > 500) {
            throw Errors.unprocessable("text_too_long", "Отзыв — не больше 500 символов");
        }
        if (!"completed".equals(deal.status()) && !"refunded".equals(deal.status())) {
            throw Errors.conflict("deal_not_finished", "Отзыв можно оставить после завершения сделки");
        }
        if (deal.completedAt() == null || deal.completedAt().plusDays(14).isBefore(Time.now())) {
            throw Errors.conflict("review_window_closed", "Отзыв можно оставить в течение 14 дней после сделки");
        }
        UUID target = deal.buyerId().equals(userId) ? deal.sellerId() : deal.buyerId();
        boolean hidden = clean != null && (CONTACTS.matcher(clean).find() || RUDE.matcher(clean).find());
        UUID id;
        try {
            id = jdbc.sql("""
                            INSERT INTO reviews (deal_id, author_id, target_id, score, text, is_hidden)
                            VALUES (:d, :a, :t, :s, :x, :h) RETURNING id
                            """)
                    .param("d", dealId).param("a", userId).param("t", target).param("s", score)
                    .param("x", clean == null || clean.isEmpty() ? null : clean).param("h", hidden)
                    .query(UUID.class).single();
        } catch (DuplicateKeyException e) {
            throw Errors.conflict("review_exists", "Вы уже оставили отзыв по этой сделке");
        }
        users.recalculateRating(target);
        audit.log(userId, "review.created", "deal", dealId, Map.of("score", score, "on_moderation", hidden));
        if (hidden) {
            notifications.notifyStaff("moderator", "review.moderation", "Отзыв на модерации",
                    "Отзыв содержит контакты или грубые слова", Map.of("review_id", id.toString()));
        } else {
            notifications.notify(target, "review.received", "Новый отзыв: " + score + " ★",
                    clean == null || clean.isBlank() ? "Вам поставили оценку по сделке № " + deal.number() : clean,
                    Map.of("deal_id", dealId.toString()));
        }
        String role = deal.buyerId().equals(userId) ? "buyer" : "seller";
        return new ReviewView(id, users.publicUser(userId), role, score, clean, hidden, Time.now());
    }

    public PageResponse<ReviewView> forUser(UUID targetId, Integer limitParam, String cursor) {
        users.get(targetId);
        int limit = Cursor.limit(limitParam);
        int offset = Cursor.offset(cursor);
        List<ReviewView> rows = jdbc.sql("""
                        SELECT r.id, r.author_id, r.score, r.text, r.created_at,
                               CASE WHEN d.buyer_id = r.author_id THEN 'buyer' ELSE 'seller' END AS author_role
                        FROM reviews r JOIN deals d ON d.id = r.deal_id
                        WHERE r.target_id = :t AND NOT r.is_hidden ORDER BY r.created_at DESC LIMIT :lim OFFSET :off
                        """)
                .param("t", targetId).param("lim", limit + 1).param("off", offset)
                .query((rs, i) -> new ReviewView(rs.getObject("id", UUID.class),
                        users.publicUser(rs.getObject("author_id", UUID.class)), rs.getString("author_role"),
                        rs.getInt("score"), rs.getString("text"), false, Time.ts(rs, "created_at")))
                .list();
        return Cursor.page(rows, offset, limit, r -> r);
    }

    public List<Map<String, Object>> moderationQueue() {
        return jdbc.sql("""
                        SELECT r.id, r.score, r.text, r.created_at, a.display_name AS author, t.display_name AS target, d.number
                        FROM reviews r JOIN users a ON a.id = r.author_id JOIN users t ON t.id = r.target_id JOIN deals d ON d.id = r.deal_id
                        WHERE r.is_hidden ORDER BY r.created_at
                        """)
                .query((rs, i) -> Map.<String, Object>of("id", rs.getObject("id", UUID.class), "score", rs.getInt("score"),
                        "text", rs.getString("text") == null ? "" : rs.getString("text"), "created_at", Time.ts(rs, "created_at"),
                        "author", rs.getString("author"), "target", rs.getString("target"), "deal_number", rs.getLong("number")))
                .list();
    }

    @Transactional
    public void moderate(UUID moderatorId, UUID reviewId, boolean publish) {
        UUID target = jdbc.sql("SELECT target_id FROM reviews WHERE id = :id AND is_hidden").param("id", reviewId)
                .query(UUID.class).optional().orElseThrow(Errors::notFound);
        if (publish) {
            jdbc.sql("UPDATE reviews SET is_hidden = false WHERE id = :id").param("id", reviewId).update();
        } else {
            jdbc.sql("DELETE FROM reviews WHERE id = :id").param("id", reviewId).update();
        }
        users.recalculateRating(target);
        audit.log(moderatorId, publish ? "review.published" : "review.removed", "user", target, Map.of("review_id", reviewId.toString()));
    }
}
