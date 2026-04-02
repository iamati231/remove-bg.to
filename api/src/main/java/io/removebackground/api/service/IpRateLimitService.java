package io.removebackground.api.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * IP-based daily rate limiter backed by Redis.
 *
 * <p>Key format: {@code ratelimit:ip:<yyyy-MM-dd>:<ip>}
 * TTL is set to 25 hours on first increment — the key expires automatically
 * the following day, so no cleanup scheduler is needed.
 *
 * <p><b>Fail-open:</b> if Redis is unavailable, all checks return "not limited"
 * so the application continues to serve requests without disruption.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IpRateLimitService {

    private static final int FREE_LIMIT = 5;
    private static final Duration KEY_TTL = Duration.ofHours(25);

    private final StringRedisTemplate redis;

    private String key(String ip) {
        String date = LocalDate.now(ZoneOffset.UTC).toString(); // e.g. "2026-03-29"
        return "ratelimit:ip:" + date + ":" + ip;
    }

    public boolean isLimitReached(String ip) {
        try {
            String val = redis.opsForValue().get(key(ip));
            if (val == null) return false;
            return Integer.parseInt(val) >= FREE_LIMIT;
        } catch (Exception e) {
            log.warn("Redis unavailable (isLimitReached) — failing open: {}", e.getMessage());
            return false;
        }
    }

    public void increment(String ip, int count) {
        try {
            String k = key(ip);
            Long newVal = redis.opsForValue().increment(k, count);
            // Set TTL only on the first increment (key didn't exist before)
            if (newVal != null && newVal <= count) {
                redis.expire(k, KEY_TTL);
            }
        } catch (Exception e) {
            log.warn("Redis unavailable (increment) — skipping rate-limit write: {}", e.getMessage());
        }
    }

    public int remaining(String ip) {
        try {
            String val = redis.opsForValue().get(key(ip));
            if (val == null) return FREE_LIMIT;
            return Math.max(0, FREE_LIMIT - Integer.parseInt(val));
        } catch (Exception e) {
            log.warn("Redis unavailable (remaining) — returning full quota: {}", e.getMessage());
            return FREE_LIMIT;
        }
    }
}
