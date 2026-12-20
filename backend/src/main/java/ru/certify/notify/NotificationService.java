package ru.certify.notify;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import ru.certify.common.Json;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class NotificationService {

    private final JdbcClient jdbc;
    private final PushGateway push;
    private final MailService mail;

    public NotificationService(JdbcClient jdbc, PushGateway push, MailService mail) {
        this.jdbc = jdbc;
        this.push = push;
        this.mail = mail;
    }

    public void notify(UUID userId, String type, String title, String body, Map<String, ?> payload) {
        Map<String, Object> data = new HashMap<>();
        if (payload != null) {
            data.putAll(payload);
        }
        data.put("title", title);
        data.put("body", body);
        jdbc.sql("INSERT INTO notifications (user_id, type, payload) VALUES (:u, :t, CAST(:p AS jsonb))")
                .param("u", userId).param("t", type).param("p", Json.write(data)).update();
        record Prefs(String email, boolean pushOn, boolean emailOn) {
        }
        jdbc.sql("SELECT email, notify_push, notify_email FROM users WHERE id = :u").param("u", userId)
                .query((rs, i) -> new Prefs(rs.getString(1), rs.getBoolean(2), rs.getBoolean(3)))
                .optional()
                .ifPresent(p -> {
                    if (p.pushOn()) {
                        push.send(userId, title, body);
                    }
                    if (p.emailOn()) {
                        mail.send(p.email(), "Certify: " + title, body);
                    }
                });
    }

    public void notifyStaff(String role, String type, String title, String body, Map<String, ?> payload) {
        List<UUID> ids = jdbc.sql("SELECT id FROM users WHERE role = CAST(:r AS user_role) AND status <> 'blocked'")
                .param("r", role).query(UUID.class).list();
        ids.forEach(id -> notify(id, type, title, body, payload));
    }
}
