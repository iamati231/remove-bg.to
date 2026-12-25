package io.removebackground.api.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Tracks failed login attempts per IP address, backed by Redis.
 *
 * <p>An IP is blocked after {@value #MAX_ATTEMPTS} failures within a
 * {@value #WINDOW_MINUTES}-minute window. The window resets automatically
 * via Redis TTL — no scheduled cleanup job is needed.
 *
 * <p><b>Fail-open:</b> if Redis is unavailable, blocking is skipped so that
 * legitimate users are never locked out due to infrastructure issues.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoginAttemptService {

    private static final int MAX_ATTEMPTS   = 10;
    private static final int WINDOW_MINUTES = 15;
    private static final Duration WINDOW    = Duration.ofMinutes(WINDOW_MINUTES);

    private final StringRedisTemplate redis;

    private String key(String ip) {
        return "login:attempts:" + ip;
    }

    public boolean isBlocked(String ip) {
        try {
            String val = redis.opsForValue().get(key(ip));
            if (val == null) return false;
            boolean blocked = Integer.parseInt(val) >= MAX_ATTEMPTS;
            // A counter without expiry (lost INCR reply, failed EXPIRE) would lock the IP out for good.
            // Checked here because a blocked IP never reaches recordFailure.
            // Own try: if this fails, the decision above still stands.
            try {
                if (redis.getExpire(key(ip)) == -1L) redis.expire(key(ip), WINDOW);
            } catch (Exception e) {
                log.warn("Redis unavailable (isBlocked) — expiry not set: {}", e.getMessage());
            }
            return blocked;
        } catch (Exception e) {
            log.warn("Redis unavailable (isBlocked) — failing open: {}", e.getMessage());
            return false;
        }
    }

    public void recordFailure(String ip) {
        try {
            String k = key(ip);
            Long count = redis.opsForValue().increment(k);
            if (count != null && count == 1L) {
                // First failure in this window — start the 15-minute clock
                redis.expire(k, WINDOW);
            }
        } catch (Exception e) {
            log.warn("Redis unavailable (recordFailure) — skipping attempt recording: {}", e.getMessage());
        }
    }

    public void clearAttempts(String ip) {
        try {
            redis.delete(key(ip));
        } catch (Exception e) {
            log.warn("Redis unavailable (clearAttempts) — skipping: {}", e.getMessage());
        }
    }
}
