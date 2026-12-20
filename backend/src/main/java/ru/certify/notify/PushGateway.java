package ru.certify.notify;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class PushGateway {

    private static final Logger log = LoggerFactory.getLogger(PushGateway.class);

    private final JdbcClient jdbc;

    public PushGateway(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void send(UUID userId, String title, String body) {
        List<String> tokens = jdbc.sql("SELECT platform::text || ':' || push_token FROM devices WHERE user_id = :u")
                .param("u", userId).query(String.class).list();
        for (String token : tokens) {
            log.info("Push to {} -> {}: {}", token, title, body);
        }
    }
}
