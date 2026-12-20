package ru.certify.auth;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.certify.audit.AuditService;
import ru.certify.common.Errors;
import ru.certify.common.RequestInfo;
import ru.certify.common.Time;
import ru.certify.config.AppProperties;
import ru.certify.crypto.CryptoService;
import ru.certify.notify.MailService;
import ru.certify.security.JwtService;
import ru.certify.users.UserRow;
import ru.certify.users.UserService;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class SessionService {

    private final JdbcClient jdbc;
    private final JwtService jwt;
    private final CryptoService crypto;
    private final AppProperties props;
    private final UserService users;
    private final MailService mail;
    private final AuditService audit;

    public SessionService(JdbcClient jdbc, JwtService jwt, CryptoService crypto, AppProperties props, UserService users,
                          MailService mail, AuditService audit) {
        this.jdbc = jdbc;
        this.jwt = jwt;
        this.crypto = crypto;
        this.props = props;
        this.users = users;
        this.mail = mail;
        this.audit = audit;
    }

    public record Tokens(String accessToken, long accessExpiresIn, String refreshToken, long refreshExpiresIn) {
    }

    public record SessionView(UUID id, String deviceName, String ip, OffsetDateTime createdAt, boolean current) {
    }

    private record SessionRow(UUID id, UUID userId, OffsetDateTime expiresAt, OffsetDateTime revokedAt, UUID replacedBy,
                              String deviceName) {
    }

    @Transactional
    public Tokens create(UserRow user, String deviceName) {
        String refresh = crypto.randomToken(32);
        UUID sessionId = insert(user.id(), refresh, deviceName);
        return tokens(user, sessionId, refresh);
    }

    private UUID insert(UUID userId, String refresh, String deviceName) {
        String device = deviceName;
        if (device == null || device.isBlank()) {
            device = RequestInfo.userAgent();
        }
        if (device != null && device.length() > 100) {
            device = device.substring(0, 100);
        }
        return jdbc.sql("""
                        INSERT INTO sessions (user_id, token_hash, device_name, ip, expires_at)
                        VALUES (:u, :h, :d, CAST(:ip AS inet), :exp) RETURNING id
                        """)
                .param("u", userId)
                .param("h", CryptoService.sha256Hex(refresh))
                .param("d", device)
                .param("ip", RequestInfo.ip())
                .param("exp", Time.now().plusDays(props.jwt().refreshTtlDays()))
                .query(UUID.class).single();
    }

    private Tokens tokens(UserRow user, UUID sessionId, String refresh) {
        String access = jwt.issue(user.id(), user.role(), user.phoneVerified(), sessionId);
        return new Tokens(access, jwt.accessTtlSeconds(), refresh, props.jwt().refreshTtlDays() * 86400);
    }

    @Transactional
    public Tokens rotate(String refresh) {
        if (refresh == null || refresh.isBlank()) {
            throw Errors.unauthorized("invalid_refresh_token", "Сессия истекла, войдите снова");
        }
        SessionRow row = jdbc.sql("SELECT id, user_id, expires_at, revoked_at, replaced_by, device_name FROM sessions WHERE token_hash = :h FOR UPDATE")
                .param("h", CryptoService.sha256Hex(refresh))
                .query((rs, i) -> new SessionRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        Time.ts(rs, "expires_at"), Time.ts(rs, "revoked_at"), rs.getObject(5, UUID.class), rs.getString(6)))
                .optional()
                .orElseThrow(() -> Errors.unauthorized("invalid_refresh_token", "Сессия истекла, войдите снова"));
        UserRow user = users.get(row.userId());
        if (row.revokedAt() != null) {
            if (row.replacedBy() != null) {
                revokeAll(user.id());
                audit.log(user.id(), "session.token_reuse", "user", user.id(), Map.of("session_id", row.id().toString()));
                mail.send(user.email(), "Certify: подозрительный вход",
                        "Кто-то повторно использовал старый токен входа. Мы завершили все сессии — войдите заново и смените пароль.");
            }
            throw Errors.unauthorized("invalid_refresh_token", "Сессия истекла, войдите снова");
        }
        if (row.expiresAt().isBefore(Time.now())) {
            throw Errors.unauthorized("invalid_refresh_token", "Сессия истекла, войдите снова");
        }
        if (user.isBlocked()) {
            revokeAll(user.id());
            throw Errors.forbidden("account_blocked", "Аккаунт заблокирован");
        }
        String next = crypto.randomToken(32);
        UUID nextId = insert(user.id(), next, row.deviceName());
        jdbc.sql("UPDATE sessions SET revoked_at = now(), replaced_by = :n WHERE id = :id")
                .param("n", nextId).param("id", row.id()).update();
        return tokens(user, nextId, next);
    }

    @Transactional
    public Tokens reissue(UUID userId, UUID sessionId) {
        UserRow user = users.get(userId);
        String deviceName = jdbc.sql("SELECT device_name FROM sessions WHERE id = :id AND user_id = :u")
                .param("id", sessionId).param("u", userId).query(String.class).optional().orElse(null);
        String next = crypto.randomToken(32);
        UUID nextId = insert(userId, next, deviceName);
        jdbc.sql("UPDATE sessions SET revoked_at = now(), replaced_by = :n WHERE id = :id AND user_id = :u AND revoked_at IS NULL")
                .param("n", nextId).param("id", sessionId).param("u", userId).update();
        return tokens(user, nextId, next);
    }

    public void revoke(UUID userId, UUID sessionId) {
        jdbc.sql("UPDATE sessions SET revoked_at = now() WHERE id = :id AND user_id = :u AND revoked_at IS NULL")
                .param("id", sessionId).param("u", userId).update();
    }

    public void revokeAll(UUID userId) {
        jdbc.sql("UPDATE sessions SET revoked_at = now() WHERE user_id = :u AND revoked_at IS NULL").param("u", userId).update();
    }

    public void revokeOthers(UUID userId, UUID keep) {
        jdbc.sql("UPDATE sessions SET revoked_at = now() WHERE user_id = :u AND id <> :k AND revoked_at IS NULL")
                .param("u", userId).param("k", keep).update();
    }

    public List<SessionView> active(UUID userId, UUID current) {
        return jdbc.sql("""
                        SELECT id, device_name, host(ip) AS ip, created_at FROM sessions
                        WHERE user_id = :u AND revoked_at IS NULL AND expires_at > now() ORDER BY created_at DESC
                        """)
                .param("u", userId)
                .query((rs, i) -> {
                    UUID id = rs.getObject("id", UUID.class);
                    return new SessionView(id, rs.getString("device_name"), rs.getString("ip"), Time.ts(rs, "created_at"),
                            id.equals(current));
                }).list();
    }
}
