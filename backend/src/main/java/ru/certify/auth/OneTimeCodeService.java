package ru.certify.auth;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import ru.certify.common.Errors;
import ru.certify.crypto.CryptoService;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

@Service
public class OneTimeCodeService {

    private static final int MAX_ATTEMPTS = 5;
    private static final Duration BURN_COOLDOWN = Duration.ofSeconds(60);

    private final StringRedisTemplate redis;
    private final CryptoService crypto;

    public OneTimeCodeService(StringRedisTemplate redis, CryptoService crypto) {
        this.redis = redis;
        this.crypto = crypto;
    }

    private String key(String purpose, String subject) {
        return "otc:" + purpose + ":" + subject.toLowerCase();
    }

    private String cooldownKey(String purpose, String subject) {
        return "otc:cooldown:" + purpose + ":" + subject.toLowerCase();
    }

    public long cooldownLeft(String purpose, String subject) {
        Long ttl = redis.getExpire(cooldownKey(purpose, subject));
        return ttl == null || ttl < 0 ? 0 : ttl;
    }

    public String issue(String purpose, String subject, int digits, Duration ttl, Duration cooldown) {
        long left = cooldownLeft(purpose, subject);
        if (left > 0) {
            throw Errors.tooMany("resend_too_early", "Новый код можно запросить через " + left + " с",
                    Map.of("retry_after_sec", left));
        }
        String code = crypto.randomDigits(digits);
        String key = key(purpose, subject);
        redis.delete(key);
        redis.opsForHash().putAll(key, Map.of("h", CryptoService.sha256Hex(subject.toLowerCase() + ":" + code), "a", "0"));
        redis.expire(key, ttl);
        redis.opsForValue().set(cooldownKey(purpose, subject), "1", cooldown);
        return code;
    }

    public void verify(String purpose, String subject, String code) {
        String key = key(purpose, subject);
        Object stored = redis.opsForHash().get(key, "h");
        if (stored == null) {
            throw Errors.badRequest("code_expired", "Код истёк или не запрашивался — запросите новый");
        }
        String actual = CryptoService.sha256Hex(subject.toLowerCase() + ":" + (code == null ? "" : code.trim()));
        if (MessageDigest.isEqual(stored.toString().getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8))) {
            redis.delete(key);
            return;
        }
        Long attempts = redis.opsForHash().increment(key, "a", 1);
        if (attempts != null && attempts >= MAX_ATTEMPTS) {
            redis.delete(key);
            redis.opsForValue().set(cooldownKey(purpose, subject), "1", BURN_COOLDOWN);
            throw Errors.badRequest("code_burned", "Слишком много ошибок: код больше не действует. Новый можно запросить через 60 секунд");
        }
        long left = MAX_ATTEMPTS - (attempts == null ? 0 : attempts);
        throw new ru.certify.common.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "invalid_code",
                "Неверный код, осталось попыток: " + left, Map.of("attempts_left", left));
    }
}
