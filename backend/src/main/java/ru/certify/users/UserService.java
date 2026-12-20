package ru.certify.users;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import ru.certify.common.Errors;
import ru.certify.common.Time;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class UserService {

    private final JdbcClient jdbc;

    public UserService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UserRow> find(UUID id) {
        return jdbc.sql("SELECT * FROM users WHERE id = :id").param("id", id).query(UserRow::map).optional();
    }

    public UserRow get(UUID id) {
        return find(id).orElseThrow(Errors::notFound);
    }

    public Optional<UserRow> findByEmail(String email) {
        return jdbc.sql("SELECT * FROM users WHERE lower(email) = lower(:e)").param("e", email).query(UserRow::map).optional();
    }

    public UserRow requireTrader(UUID userId) {
        UserRow user = get(userId);
        if (user.isBlocked()) {
            throw Errors.forbidden("account_blocked", "Аккаунт заблокирован: " + Optional.ofNullable(user.blockReason()).orElse("нарушение правил"));
        }
        if (!user.phoneVerified()) {
            throw Errors.forbidden("phone_not_verified", "Подтвердите телефон, чтобы продавать и покупать");
        }
        return user;
    }

    public int dealsCount(UUID userId) {
        return jdbc.sql("SELECT count(*) FROM deals WHERE (buyer_id = :u OR seller_id = :u) AND status = 'completed'")
                .param("u", userId).query(Integer.class).single();
    }

    public UserViews.PublicUser publicUser(UUID id) {
        UserRow u = get(id);
        return toPublic(u);
    }

    public UserViews.PublicUser toPublic(UserRow u) {
        return new UserViews.PublicUser(u.id(), u.displayName(), u.ratingAvg(), u.ratingCount(), dealsCount(u.id()),
                u.phoneVerified(), u.createdAt().atZoneSameInstant(ZoneOffset.UTC).toLocalDate());
    }

    public Map<UUID, UserViews.PublicUser> publicUsers(Iterable<UUID> ids) {
        Map<UUID, UserViews.PublicUser> map = new HashMap<>();
        for (UUID id : ids) {
            if (id != null && !map.containsKey(id)) {
                find(id).ifPresent(u -> map.put(id, toPublic(u)));
            }
        }
        return map;
    }

    public UserViews.Me me(UUID id) {
        UserRow u = get(id);
        Integer unread = jdbc.sql("SELECT count(*) FROM notifications WHERE user_id = :u AND read_at IS NULL")
                .param("u", id).query(Integer.class).single();
        String mask = jdbc.sql("SELECT card_mask FROM payout_methods WHERE user_id = :u AND is_default ORDER BY created_at DESC LIMIT 1")
                .param("u", id).query(String.class).optional().orElse(null);
        return new UserViews.Me(u.id(), u.email(), u.phone(), u.phoneVerified(), u.displayName(), u.role(), u.status(),
                u.ratingAvg(), u.ratingCount(), dealsCount(u.id()), u.notifyPush(), u.notifyEmail(), u.referralCode(),
                u.commissionDiscounts(), unread, mask);
    }

    public void recalculateRating(UUID userId) {
        record Agg(long sum, int count) {
        }
        Agg agg = jdbc.sql("SELECT coalesce(sum(score), 0), count(*) FROM reviews WHERE target_id = :u AND NOT is_hidden")
                .param("u", userId).query((rs, i) -> new Agg(rs.getLong(1), rs.getInt(2))).single();
        int lost = get(userId).disputesLost();
        int total = agg.count() + lost;
        BigDecimal rating = total == 0 ? null
                : BigDecimal.valueOf(agg.sum() + lost).divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP);
        jdbc.sql("UPDATE users SET rating_avg = :r, rating_count = :c WHERE id = :u")
                .param("r", rating).param("c", agg.count()).param("u", userId).update();
    }

    public void autoUnblockIfExpired(UserRow user) {
        if ("blocked".equals(user.status()) && user.blockedUntil() != null && user.blockedUntil().isBefore(OffsetDateTime.now())) {
            jdbc.sql("UPDATE users SET status = 'active', blocked_until = NULL, block_reason = NULL WHERE id = :u")
                    .param("u", user.id()).update();
        }
    }

    public OffsetDateTime now() {
        return Time.now();
    }
}
