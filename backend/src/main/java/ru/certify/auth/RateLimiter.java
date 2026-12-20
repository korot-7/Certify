package ru.certify.auth;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
public class RateLimiter {

    private final StringRedisTemplate redis;

    public RateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public long hit(String key, Duration window) {
        Long value = redis.opsForValue().increment("rl:" + key);
        if (value != null && value == 1) {
            redis.expire("rl:" + key, window);
        }
        return value == null ? 0 : value;
    }

    public long count(String key) {
        String value = redis.opsForValue().get("rl:" + key);
        return value == null ? 0 : Long.parseLong(value);
    }

    public long ttl(String key) {
        Long ttl = redis.getExpire("rl:" + key);
        return ttl == null || ttl < 0 ? 0 : ttl;
    }

    public void reset(String key) {
        redis.delete("rl:" + key);
    }
}
