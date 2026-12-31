package io.removebackground.api.controller;

import io.removebackground.api.model.User;
import io.removebackground.api.security.JwtUtil;
import io.removebackground.api.service.ClientIpService;
import io.removebackground.api.service.JwtBlacklistService;
import io.removebackground.api.service.LoginAttemptService;
import io.removebackground.api.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** What the account endpoints count and what they answer. */
class AuthControllerTest {

    private static final String EMAIL = "a@example.test";
    private static final Map<String, String> CHANGE = Map.of("currentPassword", "current", "newPassword", "next");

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
    }

    @Test
    void successfulSignInLeavesTheFailureCounterRunning() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        AuthController counting = new AuthController(userService, new LoginAttemptService(redis),
                clientIpService, jwtUtil, jwtBlacklistService);
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(clientIpService.resolve(request)).thenReturn("203.0.113.3");
        when(userService.login(EMAIL, "secret")).thenReturn("token");
        when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(new User(EMAIL, "hash")));
        when(userService.resetPassword("good-token", "NewPassw0rd!")).thenReturn(true);

        assertEquals(200, counting.login(Map.of("email", EMAIL, "password", "secret"), request,
                mock(HttpServletResponse.class)).getStatusCode().value());
        assertEquals(200, counting.resetPassword(
                Map.of("token", "good-token", "password", "NewPassw0rd!"), request).getStatusCode().value());

        verify(redis, never()).delete(anyString());
    }

    @Test
    void refusedPasswordIsNotCountedAsFailure() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(clientIpService.resolve(request)).thenReturn("203.0.113.4");
        when(userService.register(EMAIL, "short", "de")).thenThrow(new IllegalArgumentException("PASSWORD_TOO_SHORT"));

        ResponseEntity<?> res = controller.register(
                Map.of("email", EMAIL, "password", "short"), request, mock(HttpServletResponse.class));

        assertEquals(400, res.getStatusCode().value());
        verify(loginAttemptService, never()).recordFailure(any());
    }

    @Test
    void takenAddressIsCountedAsFailure() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(clientIpService.resolve(request)).thenReturn("203.0.113.5");
        when(userService.register(EMAIL, "secret", "de"))
                .thenThrow(new IllegalArgumentException("EMAIL_ALREADY_REGISTERED"));

        controller.register(Map.of("email", EMAIL, "password", "secret"), request, mock(HttpServletResponse.class));

        verify(loginAttemptService).recordFailure("203.0.113.5");
    }

    @Test
    void registrationRefusesWhatIsNoAddress() {
        when(userService.register(anyString(), anyString(), anyString()))
                .thenThrow(new IllegalArgumentException("REACHED_SERVICE"));
        String tooLong = "a".repeat(242) + "@example.test"; // 255 characters

        for (String email : new String[]{"a@b", "a@@example.test", "a b@example.test", "a@exam ple.test",
                "a\u0000@example.test", "@example.test", "a@.test", tooLong}) {
            ResponseEntity<?> res = register(email);

            assertEquals(Map.of("error", "INVALID_INPUT"), res.getBody(), email);
        }
        verify(loginAttemptService, never()).recordFailure(any());
    }

    @Test
    void registrationAcceptsLessCommonAddresses() {
        when(userService.register(anyString(), anyString(), anyString()))
                .thenThrow(new IllegalArgumentException("REACHED_SERVICE"));
        String longest = "a".repeat(241) + "@example.test"; // 254 characters

        for (String email : new String[]{"first.last+tag@mail.example.test", "o'brien@example.test",
                "müller@büro.example", longest}) {
            assertEquals(Map.of("error", "REACHED_SERVICE"), register(email).getBody(), email);
        }
    }

    private ResponseEntity<?> register(String email) {
        return controller.register(Map.of("email", email, "password", "secret"),
                mock(HttpServletRequest.class), mock(HttpServletResponse.class));
    }

    @Test
    void resetSaysWhyAPasswordIsRefused() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(userService.resetPassword("good-token", "short"))
                .thenThrow(new IllegalArgumentException("PASSWORD_TOO_SHORT"));

        ResponseEntity<?> res = controller.resetPassword(
                Map.of("token", "good-token", "password", "short"), request);

        assertEquals(400, res.getStatusCode().value());
        assertEquals(Map.of("error", "PASSWORD_TOO_SHORT"), res.getBody());
    }

    @Test
    void passwordChangePausesAfterTooManyWrongPasswords() {
        Authentication auth = signedIn("42");
        when(loginAttemptService.isBlocked("account:42")).thenReturn(true);

        ResponseEntity<?> res = controller.changePassword(CHANGE, auth, mock(HttpServletRequest.class));

        assertEquals(429, res.getStatusCode().value());
        verify(userService, never()).changePassword(any(), any(), any());
    }

    @Test
    void wrongCurrentPasswordIsCountedForTheAccount() {
        Authentication auth = signedIn("42");
        doThrow(new IllegalArgumentException("WRONG_PASSWORD")).when(userService)
                .changePassword(EMAIL, "current", "next");

        ResponseEntity<?> res = controller.changePassword(CHANGE, auth, mock(HttpServletRequest.class));

        assertEquals(400, res.getStatusCode().value());
        verify(loginAttemptService).recordFailure("account:42");
    }

    @Test
    void refusedNewPasswordIsNotCountedForTheAccount() {
        Authentication auth = signedIn("42");
        doThrow(new IllegalArgumentException("PASSWORD_UNCHANGED")).when(userService)
                .changePassword(EMAIL, "current", "next");

        controller.changePassword(CHANGE, auth, mock(HttpServletRequest.class));

        verify(loginAttemptService, never()).recordFailure(any());
    }

    private Authentication signedIn(String id) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(id);
        when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Authentication auth = mock(Authentication.class);
        when(auth.getName()).thenReturn(EMAIL);
        return auth;
    }
}
