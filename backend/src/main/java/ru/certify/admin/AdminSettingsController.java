package ru.certify.admin;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.certify.audit.AuditService;
import ru.certify.common.Cursor;
import ru.certify.common.Errors;
import ru.certify.common.Json;
import ru.certify.common.PageResponse;
import ru.certify.common.Time;
import ru.certify.config.AppProperties;
import ru.certify.security.AuthUser;
import ru.certify.security.CurrentUser;
import ru.certify.settings.SettingsService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminSettingsController {

    private final SettingsService settings;
    private final AuditService audit;
    private final JdbcClient jdbc;
    private final ZoneId zone;

    public AdminSettingsController(SettingsService settings, AuditService audit, JdbcClient jdbc, AppProperties props) {
        this.settings = settings;
        this.audit = audit;
        this.jdbc = jdbc;
        this.zone = ZoneId.of(props.zone());
    }

    @GetMapping("/settings")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> get() {
        return settings.all();
    }

    @PatchMapping("/settings")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> patch(@RequestBody Map<String, Object> body) {
        UUID admin = CurrentUser.get().id();
        Map<String, Object> current = settings.all();
        Map<String, Object> changes = new HashMap<>();
        for (Map.Entry<String, Object> e : body.entrySet()) {
            if (!current.containsKey(e.getKey())) {
                throw Errors.unprocessable("unknown_setting", "Неизвестный параметр " + e.getKey());
            }
            Object value = validate(e.getKey(), e.getValue());
            if (!Objects.equals(Json.write(current.get(e.getKey())), Json.write(value))) {
                settings.put(e.getKey(), value, admin);
                changes.put(e.getKey(), Map.of("old", current.get(e.getKey()), "new", value));
            }
        }
        if (!changes.isEmpty()) {
            audit.log(admin, "settings.changed", "settings", null, changes);
        }
        return settings.all();
    }

    private Object validate(String key, Object value) {
        try {
            return switch (key) {
                case "commission_rate", "referral_commission_rate" -> {
                    BigDecimal v = new BigDecimal(value.toString());
                    if (v.compareTo(BigDecimal.ZERO) < 0 || v.compareTo(new BigDecimal("0.5")) > 0) {
                        throw Errors.unprocessable("bad_value", "Комиссия — от 0 до 0.5");
                    }
                    yield v;
                }
                case "price_min_share" -> {
                    BigDecimal v = new BigDecimal(value.toString());
                    if (v.compareTo(new BigDecimal("0.1")) < 0 || v.compareTo(BigDecimal.ONE) > 0) {
                        throw Errors.unprocessable("bad_value", "Доля цены — от 0.1 до 1");
                    }
                    yield v;
                }
                case "expiry_reminder_days" -> {
                    if (!(value instanceof List<?> list)) {
                        throw Errors.unprocessable("bad_value", "Нужен список дней");
                    }
                    List<Integer> days = new ArrayList<>();
                    list.forEach(d -> days.add(Integer.parseInt(d.toString())));
                    yield days;
                }
                case "face_value_min", "face_value_max" -> {
                    long v = Long.parseLong(value.toString());
                    if (v < 100 || v > 100_000_000) {
                        throw Errors.unprocessable("bad_value", "Недопустимый номинал");
                    }
                    yield v;
                }
                default -> {
                    int v = Integer.parseInt(value.toString());
                    if (v < 1 || v > 10_000) {
                        throw Errors.unprocessable("bad_value", "Значение " + key + " вне допустимого диапазона");
                    }
                    yield v;
                }
            };
        } catch (NumberFormatException e) {
            throw Errors.unprocessable("bad_value", "Неверное значение " + key);
        }
    }

    @GetMapping("/reports/summary")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> summary(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        var fromTs = from.atStartOfDay(zone).toOffsetDateTime();
        var toTs = to.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        Map<String, Object> m = new HashMap<>();
        jdbc.sql("""
                        SELECT count(*) AS cnt, coalesce(sum(amount), 0) AS turnover, coalesce(sum(commission), 0) AS commission
                        FROM deals WHERE status = 'completed' AND completed_at >= :f AND completed_at < :t
                        """).param("f", fromTs).param("t", toTs).query((rs, i) -> {
            m.put("deals_completed", rs.getInt("cnt"));
            m.put("turnover", rs.getLong("turnover"));
            m.put("commission", rs.getLong("commission"));
            return null;
        }).list();
        m.put("deals_created", count("SELECT count(*) FROM deals WHERE created_at >= :f AND created_at < :t", fromTs, toTs));
        m.put("deals_cancelled", count("SELECT count(*) FROM deals WHERE status = 'cancelled' AND created_at >= :f AND created_at < :t", fromTs, toTs));
        m.put("disputes_opened", count("SELECT count(*) FROM disputes WHERE created_at >= :f AND created_at < :t", fromTs, toTs));
        m.put("disputes_for_buyer", count("SELECT count(*) FROM disputes WHERE resolution IN ('buyer', 'partial') AND resolved_at >= :f AND resolved_at < :t", fromTs, toTs));
        m.put("disputes_for_seller", count("SELECT count(*) FROM disputes WHERE resolution = 'seller' AND resolved_at >= :f AND resolved_at < :t", fromTs, toTs));
        m.put("listings_created", count("SELECT count(*) FROM listings WHERE created_at >= :f AND created_at < :t", fromTs, toTs));
        m.put("listings_rejected", count("SELECT count(*) FROM listings WHERE status = 'rejected' AND updated_at >= :f AND updated_at < :t", fromTs, toTs));
        m.put("users_registered", count("SELECT count(*) FROM users WHERE created_at >= :f AND created_at < :t", fromTs, toTs));
        m.put("refunded", count("SELECT coalesce(sum(refunded_amount), 0) FROM payments WHERE updated_at >= :f AND updated_at < :t", fromTs, toTs));
        m.put("by_day", jdbc.sql("""
                        SELECT (completed_at AT TIME ZONE :z)::date AS day, count(*) AS cnt, sum(amount) AS turnover, sum(commission) AS commission
                        FROM deals WHERE status = 'completed' AND completed_at >= :f AND completed_at < :t GROUP BY 1 ORDER BY 1
                        """).param("z", zone.getId()).param("f", fromTs).param("t", toTs)
                .query((rs, i) -> Map.<String, Object>of("day", rs.getObject("day", LocalDate.class).toString(),
                        "deals", rs.getInt("cnt"), "turnover", rs.getLong("turnover"), "commission", rs.getLong("commission")))
                .list());
        return m;
    }

    private long count(String sql, Object from, Object to) {
        return jdbc.sql(sql).param("f", from).param("t", to).query(Long.class).single();
    }

    @GetMapping("/audit-log")
    @PreAuthorize("hasAnyRole('MODERATOR', 'ADMIN')")
    public PageResponse<Map<String, Object>> auditLog(@RequestParam(name = "entity_type", required = false) String entityType,
                                                      @RequestParam(name = "entity_id", required = false) UUID entityId,
                                                      @RequestParam(name = "actor_id", required = false) UUID actorId,
                                                      @RequestParam(required = false) String action,
                                                      @RequestParam(required = false) Integer limit,
                                                      @RequestParam(required = false) String cursor) {
        AuthUser me = CurrentUser.get();
        int lim = Cursor.limit(limit);
        int offset = Cursor.offset(cursor);
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        Map<String, Object> params = new HashMap<>();
        if (entityType != null && !entityType.isBlank()) {
            where.append(" AND a.entity_type = :et");
            params.put("et", entityType);
        }
        if (entityId != null) {
            where.append(" AND a.entity_id = :eid");
            params.put("eid", entityId);
        }
        if (actorId != null) {
            where.append(" AND a.actor_id = :aid");
            params.put("aid", actorId);
        }
        if (action != null && !action.isBlank()) {
            where.append(" AND a.action ILIKE :act");
            params.put("act", action.trim() + "%");
        }
        if (me.isModerator()) {
            where.append("""
                     AND (a.actor_id = :me
                       OR (a.entity_type = 'dispute' AND a.entity_id IN (SELECT id FROM disputes WHERE moderator_id = :me))
                       OR (a.entity_type = 'deal' AND a.entity_id IN (SELECT deal_id FROM disputes WHERE moderator_id = :me))
                       OR (a.entity_type = 'listing' AND a.entity_id IN (SELECT listing_id FROM verifications WHERE moderator_id = :me)))
                    """);
            params.put("me", me.id());
        }
        var spec = jdbc.sql("""
                SELECT a.id, a.at, a.actor_id, a.action, a.entity_type, a.entity_id, a.details::text AS details,
                       u.display_name AS actor_name, u.email AS actor_email
                FROM audit_log a LEFT JOIN users u ON u.id = a.actor_id
                """ + where + " ORDER BY a.id DESC LIMIT :lim OFFSET :off");
        for (var e : params.entrySet()) {
            spec = spec.param(e.getKey(), e.getValue());
        }
        List<Map<String, Object>> rows = spec.param("lim", lim + 1).param("off", offset).query((rs, i) -> {
            Map<String, Object> m = new HashMap<>();
            m.put("id", rs.getLong("id"));
            m.put("at", Time.ts(rs, "at"));
            m.put("actor_id", rs.getObject("actor_id", UUID.class));
            m.put("actor_name", rs.getString("actor_name") == null ? "Система" : rs.getString("actor_name"));
            m.put("actor_email", rs.getString("actor_email"));
            m.put("action", rs.getString("action"));
            m.put("entity_type", rs.getString("entity_type"));
            m.put("entity_id", rs.getObject("entity_id", UUID.class));
            m.put("details", Json.map(rs.getString("details")));
            return m;
        }).list();
        return Cursor.page(rows, offset, lim, r -> r);
    }
}
