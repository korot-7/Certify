package ru.certify.admin;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.certify.audit.AuditService;
import ru.certify.auth.SessionService;
import ru.certify.common.Errors;
import ru.certify.common.Time;
import ru.certify.notify.MailService;
import ru.certify.notify.NotificationService;
import ru.certify.payments.PayoutService;
import ru.certify.security.AuthUser;
import ru.certify.security.CurrentUser;
import ru.certify.users.UserRow;
import ru.certify.users.UserService;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminUserController {

    private final JdbcClient jdbc;
    private final UserService users;
    private final SessionService sessions;
    private final AuditService audit;
    private final NotificationService notifications;
    private final MailService mail;
    private final PayoutService payouts;

    public AdminUserController(JdbcClient jdbc, UserService users, SessionService sessions, AuditService audit,
                               NotificationService notifications, MailService mail, PayoutService payouts) {
        this.jdbc = jdbc;
        this.users = users;
        this.sessions = sessions;
        this.audit = audit;
        this.notifications = notifications;
        this.mail = mail;
        this.payouts = payouts;
    }

    public record BlockRequest(String kind, String reason, Integer durationDays) {
    }

    public record RoleRequest(String role) {
    }

    private Map<String, Object> summary(UserRow u) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", u.id());
        m.put("email", u.email());
        m.put("phone", u.phone());
        m.put("phone_verified", u.phoneVerified());
        m.put("display_name", u.displayName());
        m.put("role", u.role());
        m.put("status", u.status());
        m.put("blocked_until", u.blockedUntil());
        m.put("block_reason", u.blockReason());
        m.put("rating", u.ratingAvg());
        m.put("reviews_count", u.ratingCount());
        m.put("disputes_lost", u.disputesLost());
        m.put("listings_hidden", u.listingsHidden());
        m.put("created_at", u.createdAt());
        return m;
    }

    @GetMapping("/users")
    @PreAuthorize("hasAnyRole('MODERATOR', 'ADMIN')")
    public List<Map<String, Object>> list(@RequestParam(required = false) String q,
                                          @RequestParam(required = false) String role,
                                          @RequestParam(required = false) String status) {
        StringBuilder sql = new StringBuilder("SELECT * FROM users WHERE 1 = 1");
        Map<String, Object> params = new HashMap<>();
        if (q != null && !q.isBlank()) {
            sql.append(" AND (email ILIKE :q OR display_name ILIKE :q OR phone ILIKE :q)");
            params.put("q", "%" + q.trim() + "%");
        }
        if (role != null && !role.isBlank()) {
            sql.append(" AND role = CAST(:role AS user_role)");
            params.put("role", role);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" AND status = CAST(:status AS user_status)");
            params.put("status", status);
        }
        sql.append(" ORDER BY created_at DESC LIMIT 100");
        var spec = jdbc.sql(sql.toString());
        for (var e : params.entrySet()) {
            spec = spec.param(e.getKey(), e.getValue());
        }
        return spec.query(UserRow::map).list().stream().map(this::summary).toList();
    }

    @GetMapping("/users/{id}")
    @PreAuthorize("hasAnyRole('MODERATOR', 'ADMIN')")
    public Map<String, Object> card(@PathVariable UUID id) {
        UserRow u = users.get(id);
        Map<String, Object> m = summary(u);
        m.put("deals_count", users.dealsCount(id));
        m.put("deals", jdbc.sql("""
                        SELECT d.id, d.number, d.status::text AS status, d.amount, d.created_at, s.name AS store,
                               CASE WHEN d.buyer_id = :u THEN 'buyer' ELSE 'seller' END AS role
                        FROM deals d JOIN listings l ON l.id = d.listing_id JOIN stores s ON s.id = l.store_id
                        WHERE d.buyer_id = :u OR d.seller_id = :u ORDER BY d.created_at DESC LIMIT 30
                        """).param("u", id).query((rs, i) -> Map.<String, Object>of("id", rs.getObject("id", UUID.class),
                "number", rs.getLong("number"), "status", rs.getString("status"), "amount", rs.getLong("amount"),
                "created_at", Time.ts(rs, "created_at"), "store", rs.getString("store"), "role", rs.getString("role"))).list());
        m.put("disputes", jdbc.sql("""
                        SELECT ds.id, d.number, ds.status::text AS status, coalesce(ds.resolution::text, '') AS resolution,
                               CASE WHEN d.buyer_id = :u THEN 'buyer' ELSE 'seller' END AS role, ds.created_at
                        FROM disputes ds JOIN deals d ON d.id = ds.deal_id
                        WHERE d.buyer_id = :u OR d.seller_id = :u ORDER BY ds.created_at DESC
                        """).param("u", id).query((rs, i) -> Map.<String, Object>of("id", rs.getObject("id", UUID.class),
                "deal_number", rs.getLong("number"), "status", rs.getString("status"), "resolution", rs.getString("resolution"),
                "role", rs.getString("role"), "created_at", Time.ts(rs, "created_at"))).list());
        m.put("reviews", jdbc.sql("""
                        SELECT r.score, coalesce(r.text, '') AS text, r.is_hidden, r.created_at, a.display_name AS author
                        FROM reviews r JOIN users a ON a.id = r.author_id WHERE r.target_id = :u ORDER BY r.created_at DESC LIMIT 30
                        """).param("u", id).query((rs, i) -> Map.<String, Object>of("score", rs.getInt("score"),
                "text", rs.getString("text"), "hidden", rs.getBoolean("is_hidden"), "created_at", Time.ts(rs, "created_at"),
                "author", rs.getString("author"))).list());
        m.put("complaints", jdbc.sql("""
                        SELECT a.action, a.at, coalesce(u.display_name, 'Система') AS actor, a.details::text AS details
                        FROM audit_log a LEFT JOIN users u ON u.id = a.actor_id
                        WHERE a.entity_type = 'user' AND a.entity_id = :u
                          AND a.action IN ('user.block_requested', 'user.listings_hidden', 'user.blocked', 'user.warned', 'user.unblocked')
                        ORDER BY a.at DESC
                        """).param("u", id).query((rs, i) -> Map.<String, Object>of("action", rs.getString("action"),
                "at", Time.ts(rs, "at"), "actor", rs.getString("actor"), "details", ru.certify.common.Json.map(rs.getString("details")))).list());
        m.put("sessions", sessions.active(id, null));
        m.put("devices", jdbc.sql("SELECT platform::text AS platform, updated_at FROM devices WHERE user_id = :u").param("u", id)
                .query((rs, i) -> Map.<String, Object>of("platform", rs.getString("platform"), "updated_at", Time.ts(rs, "updated_at"))).list());
        m.put("active_listings", jdbc.sql("SELECT count(*) FROM listings WHERE seller_id = :u AND status = 'active'")
                .param("u", id).query(Integer.class).single());
        return m;
    }

    @PostMapping("/users/{id}/block")
    @PreAuthorize("hasRole('MODERATOR')")
    @Transactional
    public Map<String, Object> block(@PathVariable UUID id, @RequestBody BlockRequest r) {
        AuthUser me = CurrentUser.get();
        UserRow user = users.get(id);
        if (user.isStaff()) {
            throw Errors.forbidden("cannot_block_staff", "Сотрудников блокирует администратор через смену роли");
        }
        if (r.reason() == null || r.reason().isBlank()) {
            throw Errors.unprocessable("reason_required", "Укажите причину");
        }
        String reason = r.reason().trim();
        if ("warning".equals(r.kind())) {
            jdbc.sql("UPDATE users SET status = 'warned' WHERE id = :id AND status <> 'blocked'").param("id", id).update();
            audit.log(me.id(), "user.warned", "user", id, Map.of("reason", reason));
            notifications.notify(id, "user.warned", "Предупреждение от модератора", reason, Map.of());
            return Map.of("id", id, "status", "warned");
        }
        if (!"block".equals(r.kind())) {
            throw Errors.unprocessable("bad_kind", "kind: warning или block");
        }
        OffsetDateTime until = r.durationDays() == null ? null : Time.now().plusDays(r.durationDays());
        jdbc.sql("UPDATE users SET status = 'blocked', blocked_until = :u, block_reason = :r WHERE id = :id")
                .param("u", until).param("r", reason).param("id", id).update();
        sessions.revokeAll(id);
        int withdrawn = jdbc.sql("""
                        UPDATE listings SET status = 'withdrawn', updated_at = now()
                        WHERE seller_id = :id AND status IN ('active', 'on_check', 'draft')
                        """).param("id", id).update();
        audit.log(me.id(), "user.blocked", "user", id, Map.of("reason", reason,
                "duration_days", r.durationDays() == null ? "forever" : r.durationDays(), "listings_withdrawn", withdrawn));
        String term = until == null ? "навсегда" : "до " + until.atZoneSameInstant(java.time.ZoneId.of("Asia/Novosibirsk"))
                .format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"));
        mail.send(user.email(), "Certify: аккаунт заблокирован",
                "Ваш аккаунт заблокирован " + term + ".\nПричина: " + reason + "\nЕсли вы не согласны — напишите в поддержку: support@certify.ru");
        return Map.of("id", id, "status", "blocked", "listings_withdrawn", withdrawn);
    }

    @PostMapping("/users/{id}/unblock")
    @PreAuthorize("hasRole('MODERATOR')")
    @Transactional
    public Map<String, Object> unblock(@PathVariable UUID id) {
        AuthUser me = CurrentUser.get();
        users.get(id);
        jdbc.sql("UPDATE users SET status = 'active', blocked_until = NULL, block_reason = NULL, listings_hidden = false WHERE id = :id")
                .param("id", id).update();
        audit.log(me.id(), "user.unblocked", "user", id, Map.of());
        notifications.notify(id, "user.unblocked", "Блокировка снята", "Вы снова можете продавать и покупать на Certify", Map.of());
        payouts.processPendingFor(id);
        return Map.of("id", id, "status", "active");
    }

    @PatchMapping("/users/{id}/role")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Map<String, Object> role(@PathVariable UUID id, @RequestBody RoleRequest r) {
        AuthUser me = CurrentUser.get();
        if (!List.of("user", "moderator", "admin").contains(r.role())) {
            throw Errors.unprocessable("bad_role", "Роль: user, moderator или admin");
        }
        if (me.id().equals(id)) {
            throw Errors.unprocessable("self_role_change", "Нельзя менять собственную роль");
        }
        UserRow user = users.get(id);
        jdbc.sql("UPDATE users SET role = CAST(:r AS user_role) WHERE id = :id").param("r", r.role()).param("id", id).update();
        sessions.revokeAll(id);
        audit.log(me.id(), "user.role_changed", "user", id, Map.of("old", user.role(), "new", r.role()));
        return Map.of("id", id, "role", r.role());
    }

    @GetMapping("/staff")
    @PreAuthorize("hasRole('ADMIN')")
    public List<Map<String, Object>> staff() {
        return jdbc.sql("SELECT * FROM users WHERE role IN ('moderator', 'admin') ORDER BY role, email")
                .query(UserRow::map).list().stream().map(this::summary).toList();
    }
}
