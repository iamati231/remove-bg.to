package io.removebackground.api.service;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** A failed-login counter that lost its expiry must not lock an IP out for good. */
@SuppressWarnings("unchecked")
class LoginAttemptServiceTest {

    private static final String KEY = "login:attempts:203.0.113.20";

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final ValueOperations<String, String> valueOps = mock(ValueOperations.class);
    private final LoginAttemptService service = new LoginAttemptService(redis);

    private boolean isBlocked(String count, long ttl) {
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(KEY)).thenReturn(count);
        when(redis.getExpire(KEY)).thenReturn(ttl);
        return service.isBlocked("203.0.113.20");
    }

    @Test
    void givesABlockedCounterWithoutExpiryItsWindow() {
        assertTrue(isBlocked("10", -1L));
        verify(redis).expire(KEY, Duration.ofMinutes(15));
    }

    @Test
    void givesACounterBelowTheLimitItsWindow() {
        assertFalse(isBlocked("3", -1L));
        verify(redis).expire(KEY, Duration.ofMinutes(15));
    }

    /** Restoring the expiry is a repair on the side; if it fails, a blocked IP stays blocked. */
    @Test
    void staysBlockedWhenTheExpiryCannotBeChecked() {
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(KEY)).thenReturn("10");
        when(redis.getExpire(KEY)).thenThrow(new RuntimeException("timeout"));

        assertTrue(service.isBlocked("203.0.113.20"));
    }

    /** Renewing on every blocked call would keep a retrying client locked out. */
    @Test
    void doesNotRenewARunningBlock() {
        assertTrue(isBlocked("10", 300L));
        verify(redis, never()).expire(anyString(), any(Duration.class));
    }
}
