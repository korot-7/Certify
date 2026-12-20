package ru.certify.users;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.certify.audit.AuditService;
import ru.certify.auth.SessionService;
import ru.certify.common.Cursor;
import ru.certify.common.Errors;
import ru.certify.common.Json;
import ru.certify.common.PageResponse;
import ru.certify.common.RequestInfo;
import ru.certify.common.Time;
import ru.certify.config.AppProperties;
import ru.certify.payments.PaymentProvider;
import ru.certify.payments.PayoutService;
import ru.certify.security.AuthUser;
import ru.certify.security.CurrentUser;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/me")
public class MeController {

    private final JdbcClient jdbc;
    private final UserService users;
    private final SessionService sessions;
    private final PaymentProvider provider;
    private final PayoutService payouts;
    private final AuditService audit;
    private final AppProperties props;

    public MeController(JdbcClient jdbc, UserService users, SessionService sessions, PaymentProvider provider,
                        PayoutService payouts, AuditService audit, AppProperties props) {
        this.jdbc = jdbc;
        this.users = users;
        this.sessions = sessions;
        this.provider = provider;
        this.payouts = payouts;
        this.audit = audit;
        this.props = props;
    }

    public record MePatch(String displayName, Boolean notifyPush, Boolean notifyEmail) {
    }

    public record PayoutMethodView(UUID id, String cardMask, boolean isDefault, OffsetDateTime createdAt) {
    }

    public record BindCardRequest(String providerToken) {
    }

    public record DeviceRequest(String platform, String pushToken) {
    }

    public record NotificationView(UUID id, String type, String title, String body, Map<String, Object> payload,
                                   OffsetDateTime readAt, OffsetDateTime createdAt) {
    }

    @GetMapping
    public UserViews.Me me() {
        return users.me(CurrentUser.get().id());
    }

    @PatchMapping
    public UserViews.Me patch(@RequestBody MePatch patch) {
        UUID id = CurrentUser.get().id();
        if (patch.displayName() != null) {
            String name = patch.displayName().trim();
            if (name.isEmpty() || name.length() > 50) {
                throw Errors.unprocessable("bad_display_name", "Имя — от 1 до 50 символов");
            }
            jdbc.sql("UPDATE users SET display_name = :n WHERE id = :id").param("n", name).param("id", id).update();
        }
        if (patch.notifyPush() != null) {
            jdbc.sql("UPDATE users SET notify_push = :v WHERE id = :id").param("v", patch.notifyPush()).param("id", id).update();
        }
        if (patch.notifyEmail() != null) {
            jdbc.sql("UPDATE users SET notify_email = :v WHERE id = :id").param("v", patch.notifyEmail()).param("id", id).update();
        }
        return users.me(id);
    }

    @GetMapping("/sessions")
    public List<SessionService.SessionView> sessions() {
        AuthUser user = CurrentUser.get();
        return sessions.active(user.id(), user.sessionId());
    }

    @GetMapping("/payout-methods")
    public List<PayoutMethodView> payoutMethods() {
        return jdbc.sql("SELECT id, card_mask, is_default, created_at FROM payout_methods WHERE user_id = :u ORDER BY created_at DESC")
                .param("u", CurrentUser.get().id())
                .query((rs, i) -> new PayoutMethodView(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3),
                        Time.ts(rs, "created_at")))
                .list();
    }

    @PostMapping("/payout-methods/widget")
    public Map<String, String> widget(@RequestBody(required = false) Map<String, String> body) {
        users.requireTrader(CurrentUser.get().id());
        String returnUrl = body == null ? null : body.get("return_url");
        String base = RequestInfo.baseUrl(props.internalBaseUrl()) + "/mock-yookassa/card-widget";
        String url = returnUrl == null ? base : base + "?return_url=" + java.net.URLEncoder.encode(returnUrl, java.nio.charset.StandardCharsets.UTF_8);
        return Map.of("widget_url", url);
    }

    @PostMapping("/payout-methods")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public PayoutMethodView bind(@RequestBody BindCardRequest request) {
        UUID userId = CurrentUser.get().id();
        users.requireTrader(userId);
        if (request.providerToken() == null || request.providerToken().isBlank()) {
            throw Errors.unprocessable("token_required", "Нет токена карты");
        }
        String mask = provider.cardMask(request.providerToken())
                .orElseThrow(() -> Errors.unprocessable("card_not_accepted", "Платёжный сервис не принял карту — попробуйте другую"));
        jdbc.sql("UPDATE payout_methods SET is_default = false WHERE user_id = :u").param("u", userId).update();
        PayoutMethodView view = jdbc.sql("""
                        INSERT INTO payout_methods (user_id, provider_token, card_mask, is_default) VALUES (:u, :t, :m, true)
                        RETURNING id, card_mask, is_default, created_at
                        """)
                .param("u", userId).param("t", request.providerToken()).param("m", mask)
                .query((rs, i) -> new PayoutMethodView(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3),
                        Time.ts(rs, "created_at")))
                .single();
        jdbc.sql("DELETE FROM payout_methods WHERE user_id = :u AND id <> :id AND id NOT IN (SELECT payout_method_id FROM payouts WHERE payout_method_id IS NOT NULL)")
                .param("u", userId).param("id", view.id()).update();
        audit.log(userId, "payout_method.bound", "user", userId, Map.of("mask", mask));
        payouts.processPendingFor(userId);
        return view;
    }

    @DeleteMapping("/payout-methods/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unbind(@PathVariable UUID id) {
        UUID userId = CurrentUser.get().id();
        int updated = jdbc.sql("UPDATE payout_methods SET is_default = false WHERE id = :id AND user_id = :u")
                .param("id", id).param("u", userId).update();
        if (updated == 0) {
            throw Errors.notFound();
        }
        jdbc.sql("DELETE FROM payout_methods WHERE id = :id AND id NOT IN (SELECT payout_method_id FROM payouts WHERE payout_method_id IS NOT NULL)")
                .param("id", id).update();
        audit.log(userId, "payout_method.removed", "user", userId, Map.of());
    }

    @GetMapping("/payouts")
    public PageResponse<PayoutService.PayoutView> payouts(@RequestParam(required = false) Integer limit,
                                                         @RequestParam(required = false) String cursor) {
        return payouts.history(CurrentUser.get().id(), limit, cursor);
    }

    @GetMapping("/referral")
    public Map<String, Object> referral() {
        UserRow user = users.get(CurrentUser.get().id());
        int invited = jdbc.sql("SELECT count(*) FROM referrals WHERE inviter_id = :u").param("u", user.id()).query(Integer.class).single();
        int rewarded = jdbc.sql("SELECT count(*) FROM referrals WHERE inviter_id = :u AND rewarded_at IS NOT NULL")
                .param("u", user.id()).query(Integer.class).single();
        Map<String, Object> map = new HashMap<>();
        map.put("code", user.referralCode());
        map.put("link", props.publicSiteUrl() + "/r/" + user.referralCode());
        map.put("invited_count", invited);
        map.put("rewarded_count", rewarded);
        map.put("rewards_available", user.commissionDiscounts());
        return map;
    }

    @PostMapping("/devices")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void device(@RequestBody DeviceRequest request) {
        if (request.pushToken() == null || request.pushToken().isBlank()
                || !List.of("ios", "android").contains(request.platform())) {
            throw Errors.unprocessable("bad_device", "Нужны platform (ios|android) и push_token");
        }
        jdbc.sql("""
                        INSERT INTO devices (user_id, platform, push_token) VALUES (:u, CAST(:p AS device_platform), :t)
                        ON CONFLICT (push_token) DO UPDATE SET user_id = EXCLUDED.user_id, platform = EXCLUDED.platform, updated_at = now()
                        """)
                .param("u", CurrentUser.get().id()).param("p", request.platform()).param("t", request.pushToken()).update();
    }

    @GetMapping("/notifications")
    public PageResponse<NotificationView> notifications(@RequestParam(required = false) Integer limit,
                                                        @RequestParam(required = false) String cursor) {
        int lim = Cursor.limit(limit);
        int offset = Cursor.offset(cursor);
        List<NotificationView> rows = jdbc.sql("""
                        SELECT id, type, payload::text AS payload, read_at, created_at FROM notifications
                        WHERE user_id = :u ORDER BY created_at DESC LIMIT :lim OFFSET :off
                        """)
                .param("u", CurrentUser.get().id()).param("lim", lim + 1).param("off", offset)
                .query((rs, i) -> {
                    Map<String, Object> payload = new HashMap<>(Json.map(rs.getString("payload")));
                    String title = String.valueOf(payload.remove("title"));
                    String body = String.valueOf(payload.remove("body"));
                    return new NotificationView(rs.getObject("id", UUID.class), rs.getString("type"), title, body, payload,
                            Time.ts(rs, "read_at"), Time.ts(rs, "created_at"));
                }).list();
        return Cursor.page(rows, offset, lim, r -> r);
    }

    @PostMapping("/notifications/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void readAll() {
        jdbc.sql("UPDATE notifications SET read_at = now() WHERE user_id = :u AND read_at IS NULL")
                .param("u", CurrentUser.get().id()).update();
    }

    @PostMapping("/notifications/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@PathVariable UUID id) {
        jdbc.sql("UPDATE notifications SET read_at = coalesce(read_at, now()) WHERE id = :id AND user_id = :u")
                .param("id", id).param("u", CurrentUser.get().id()).update();
    }
}
