package io.removebackground.api.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

/**
 * Maintains a Redis-backed blacklist of invalidated JWT tokens.
 *
 * <p>Tokens are identified by their {@code jti} claim (a UUID generated at
 * token creation time). The Redis entry expires automatically when the token
 * would have expired anyway, so no cleanup is needed.
 *
 * <p><b>Fail-open:</b> if Redis is unavailable, {@link #isBlacklisted} returns
 * {@code false} so that users are not locked out due to infrastructure issues.
 * The tradeoff is that blacklisted tokens may briefly pass through during an
 * outage — an acceptable risk for most deployments.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JwtBlacklistService {

    private static final String PREFIX = "jwt:blacklist:";

    private final StringRedisTemplate redis;

    /**
     * Adds a token to the blacklist until its natural expiry.
     *
     * @param jti      the JWT ID claim of the token to invalidate
     * @param expiresAt the token's expiry instant (determines Redis TTL)
     */
    public void blacklist(String jti, Instant expiresAt) {
        Duration ttl = Duration.between(Instant.now(), expiresAt);
        if (ttl.isNegative() || ttl.isZero()) {
            return; // already expired — nothing to blacklist
        }
        try {
            redis.opsForValue().set(PREFIX + jti, "1", ttl);
            log.debug("JWT {} blacklisted for {}s", jti, ttl.toSeconds());
        } catch (Exception e) {
            log.warn("Redis unavailable (blacklist) — token {} not invalidated server-side: {}", jti, e.getMessage());
        }
    }

    /**
     * Returns {@code true} if the token has been explicitly invalidated.
     */
    public boolean isBlacklisted(String jti) {
        try {
            return Boolean.TRUE.equals(redis.hasKey(PREFIX + jti));
        } catch (Exception e) {
            log.warn("Redis unavailable (isBlacklisted) — failing open: {}", e.getMessage());
            return false;
        }
    }
}
