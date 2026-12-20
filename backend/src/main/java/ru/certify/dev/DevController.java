package ru.certify.dev;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.certify.auth.TotpService;
import ru.certify.common.Errors;
import ru.certify.config.AppProperties;
import ru.certify.crypto.CryptoService;
import ru.certify.jobs.BackgroundJobs;
import ru.certify.users.UserService;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/dev")
public class DevController {

    private final AppProperties props;
    private final JdbcClient jdbc;
    private final BackgroundJobs jobs;
    private final UserService users;
    private final TotpService totp;
    private final CryptoService crypto;

    public DevController(AppProperties props, JdbcClient jdbc, BackgroundJobs jobs, UserService users, TotpService totp,
                         CryptoService crypto) {
        this.props = props;
        this.jdbc = jdbc;
        this.jobs = jobs;
        this.users = users;
        this.totp = totp;
        this.crypto = crypto;
    }

    private void enabled() {
        if (!props.devTools()) {
            throw Errors.notFound();
        }
    }

    @PostMapping("/deals/{id}/expire-timers")
    public Map<String, Object> expireTimers(@PathVariable UUID id) {
        enabled();
        int updated = jdbc.sql("""
                UPDATE deals SET reserved_until = CASE WHEN status = 'reserved' THEN now() - interval '1 second' ELSE reserved_until END,
                                 confirm_deadline = CASE WHEN status = 'paid' THEN now() - interval '1 second' ELSE confirm_deadline END
                WHERE id = :id
                """).param("id", id).update();
        if (updated == 0) {
            throw Errors.notFound();
        }
        jobs.timers();
        return Map.of("deal_id", id, "status", jdbc.sql("SELECT status::text FROM deals WHERE id = :id").param("id", id).query(String.class).single());
    }

    @PostMapping("/disputes/{id}/expire-seller-deadline")
    public Map<String, Object> expireSellerDeadline(@PathVariable UUID id) {
        enabled();
        jdbc.sql("UPDATE disputes SET seller_deadline = now() - interval '1 second' WHERE id = :id").param("id", id).update();
        jobs.timers();
        return Map.of("dispute_id", id, "status", jdbc.sql("SELECT status::text FROM disputes WHERE id = :id").param("id", id).query(String.class).single());
    }

    @PostMapping("/jobs/run")
    public Map<String, Object> runJobs() {
        enabled();
        jobs.timers();
        Map<String, Object> result = new HashMap<>();
        result.put("expiry_reminders_sent", jobs.sendExpiryReminders());
        result.put("listings_expired", jobs.expireListings());
        return result;
    }

    @GetMapping("/totp/{email}")
    public Map<String, Object> totpCode(@PathVariable String email) {
        enabled();
        var user = users.findByEmail(email).orElseThrow(Errors::notFound);
        if (user.totpSecretEnc() == null) {
            throw Errors.notFound();
        }
        String secret = crypto.decryptSecret(user.totpSecretEnc());
        return Map.of("email", user.email(), "code", totp.current(secret), "secret", secret,
                "otpauth", "otpauth://totp/Certify:" + user.email() + "?secret=" + secret + "&issuer=Certify");
    }
}
