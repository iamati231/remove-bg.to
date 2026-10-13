package io.removebackground.api.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.WeakKeyException;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Slf4j
@Component
public class JwtUtil {

    @Value("${app.jwt.secret}")
    private String secret;

    @Value("${app.jwt.expiry-days:30}")
    private int expiryDays;

    @PostConstruct
    void validateSecret() {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException(
                "JWT secret is too short (%d bytes). Minimum 32 bytes (256 bits) required. "
                    .formatted(bytes.length) +
                "Generate one with: openssl rand -hex 32"
            );
        }
        // Eagerly build the key to surface WeakKeyException at startup, not at first request
        key();
        log.info("JWT key validated ({} bytes)", bytes.length);
    }

    private SecretKey key() {
        // Use the full secret — no truncation, no zero-padding.
        // JJWT enforces HS256 minimum (256 bit) via WeakKeyException.
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String generate(String email) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())   // jti — used for blacklisting
                .subject(email)
                .issuedAt(new Date(now))
                .expiration(new Date(now + (long) expiryDays * 24 * 60 * 60 * 1000))
                .signWith(key())
                .compact();
    }

    private io.jsonwebtoken.Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(key())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public String extractEmail(String token) {
        return parseClaims(token).getSubject();
    }

    /** Returns the JWT ID (jti) used as the Redis blacklist key. */
    public String extractJti(String token) {
        return parseClaims(token).getId();
    }

    /** Returns the token's expiry instant (used to compute Redis TTL). */
    public Instant extractExpiry(String token) {
        return parseClaims(token).getExpiration().toInstant();
    }

    /** Returns the token's issued-at instant (used to reject tokens predating a password reset/change). */
    public Instant extractIssuedAt(String token) {
        return parseClaims(token).getIssuedAt().toInstant();
    }

    public boolean isValid(String token) {
        try {
            parseClaims(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("Invalid JWT: {}", e.getMessage());
            return false;
        }
    }
}
