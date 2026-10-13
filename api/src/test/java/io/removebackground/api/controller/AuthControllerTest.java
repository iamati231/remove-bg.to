package io.removebackground.api.controller;

import io.removebackground.api.security.JwtUtil;
import io.removebackground.api.service.ClientIpService;
import io.removebackground.api.service.JwtBlacklistService;
import io.removebackground.api.service.LoginAttemptService;
import io.removebackground.api.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

/**
 * Regression tests for rate-limiting on /reset-password — previously this endpoint
 * had no rate limiting at all, unlike /login, /register and /forgot-password which
 * already used LoginAttemptService.
 */
class AuthControllerTest {

    private final UserService userService = mock(UserService.class);
    private final LoginAttemptService loginAttemptService = mock(LoginAttemptService.class);
    private final ClientIpService clientIpService = mock(ClientIpService.class);
    private final JwtUtil jwtUtil = mock(JwtUtil.class);
    private final JwtBlacklistService jwtBlacklistService = mock(JwtBlacklistService.class);

    private final AuthController controller =
            new AuthController(userService, loginAttemptService, clientIpService, jwtUtil, jwtBlacklistService);

    @Test
    void blockedIpGetsTooManyAttempts() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(clientIpService.resolve(request)).thenReturn("203.0.113.1");
        when(loginAttemptService.isBlocked("203.0.113.1")).thenReturn(true);

        ResponseEntity<?> res = controller.resetPassword(
                Map.of("token", "abc", "password", "NewPassw0rd!"), request);

        assertEquals(429, res.getStatusCode().value());
        verify(userService, never()).resetPassword(any(), any());
    }

    @Test
    void invalidTokenRecordsFailure() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(clientIpService.resolve(request)).thenReturn("203.0.113.2");
        when(loginAttemptService.isBlocked("203.0.113.2")).thenReturn(false);
        when(userService.resetPassword("bad-token", "NewPassw0rd!")).thenReturn(false);

        ResponseEntity<?> res = controller.resetPassword(
                Map.of("token", "bad-token", "password", "NewPassw0rd!"), request);

        assertEquals(400, res.getStatusCode().value());
        verify(loginAttemptService).recordFailure("203.0.113.2");
        verify(loginAttemptService, never()).clearAttempts(any());
    }

    @Test
    void successfulResetClearsAttempts() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(clientIpService.resolve(request)).thenReturn("203.0.113.3");
        when(loginAttemptService.isBlocked("203.0.113.3")).thenReturn(false);
        when(userService.resetPassword("good-token", "NewPassw0rd!")).thenReturn(true);

        ResponseEntity<?> res = controller.resetPassword(
                Map.of("token", "good-token", "password", "NewPassw0rd!"), request);

        assertEquals(200, res.getStatusCode().value());
        verify(loginAttemptService).clearAttempts("203.0.113.3");
        verify(loginAttemptService, never()).recordFailure(any());
    }
}
