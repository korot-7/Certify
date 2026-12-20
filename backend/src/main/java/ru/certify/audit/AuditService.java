package ru.certify.audit;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import ru.certify.common.Json;
import ru.certify.common.RequestInfo;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class AuditService {

    private final JdbcClient jdbc;

    public AuditService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void log(UUID actorId, String action, String entityType, UUID entityId, Map<String, ?> details) {
        Map<String, Object> merged = new HashMap<>(RequestInfo.clientDetails());
        if (details != null) {
            merged.putAll(details);
        }
        jdbc.sql("""
                        INSERT INTO audit_log (actor_id, action, entity_type, entity_id, details)
                        VALUES (:actor, :action, :type, :entity, CAST(:details AS jsonb))
                        """)
                .param("actor", actorId)
                .param("action", action)
                .param("type", entityType)
                .param("entity", entityId)
                .param("details", Json.write(merged))
                .update();
    }

    public void system(String action, String entityType, UUID entityId, Map<String, ?> details) {
        log(null, action, entityType, entityId, details);
    }
}
