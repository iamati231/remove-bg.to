package io.removebackground.api.controller;

import io.removebackground.api.model.User;
import io.removebackground.api.security.JwtUtil;
import io.removebackground.api.service.ClientIpService;
import io.removebackground.api.service.LoginAttemptService;
import io.removebackground.api.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final UserService userService;
    private final JwtUtil jwtUtil;
    private final LoginAttemptService loginAttemptService;
    private final ClientIpService clientIpService;

    @Value("${app.jwt.expiry-days:30}")
    private int expiryDays;

    @Value("${app.cookie.secure:false}")
    private boolean secureCookie;

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody Map<String, String> body,
                                      HttpServletRequest request,
                                      HttpServletResponse response) {
        String email = body.getOrDefault("email", "").trim().toLowerCase();
        String password = body.getOrDefault("password", "");
        String lang = body.getOrDefault("lang", "de");
        if (email.isBlank() || !email.contains("@") || password.length() < 8) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_INPUT"));
        }

        String ip = clientIpService.resolve(request);
        if (loginAttemptService.isBlocked(ip)) {
            return ResponseEntity.status(429).body(Map.of("error", "TOO_MANY_ATTEMPTS"));
        }

        try {
            String token = userService.register(email, password, lang);
            var user = userService.findByEmail(email).orElseThrow();
            setAuthCookie(response, token);
            return ResponseEntity.ok(buildUserResponse(user));
        } catch (IllegalArgumentException e) {
            loginAttemptService.recordFailure(ip);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> body,
                                   HttpServletRequest request,
                                   HttpServletResponse response) {
        String email = body.get("email");
        String password = body.get("password");
        if (email == null || password == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_INPUT"));
        }

        String ip = clientIpService.resolve(request);
        if (loginAttemptService.isBlocked(ip)) {
            return ResponseEntity.status(429).body(Map.of("error", "TOO_MANY_ATTEMPTS"));
        }

        try {
            String token = userService.login(email, password);
            User user = userService.findByEmail(email).orElseThrow();
            loginAttemptService.clearAttempts(ip);
            setAuthCookie(response, token);
            return ResponseEntity.ok(buildUserResponse(user));
        } catch (IllegalArgumentException e) {
            loginAttemptService.recordFailure(ip);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout(HttpServletResponse response) {
        // Clear the cookie by setting Max-Age=0
        ResponseCookie cookie = ResponseCookie.from("auth_token", "")
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite("Strict")
                .maxAge(0)
                .path("/")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        return ResponseEntity.ok(Map.of("success", true));
    }

    private void setAuthCookie(HttpServletResponse response, String token) {
        ResponseCookie cookie = ResponseCookie.from("auth_token", token)
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite("Strict")
                .maxAge(Duration.ofDays(expiryDays))
                .path("/")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private Map<String, Object> buildUserResponse(User user) {
        var map = new LinkedHashMap<String, Object>();
        map.put("email", user.getEmail());
        map.put("plan", user.getPlan().name());
        map.put("emailVerified", user.isEmailVerified());
        map.put("maxFileSizeMb", user.getPlan().maxFileSizeBytes() / 1024 / 1024);
        map.put("maxFilesPerJob", user.getPlan().maxFilesPerJob());
        map.put("hdDownloadAvailable", user.getPlan() == User.Plan.FREE && user.isHdCreditAvailable());
        map.put("monthlyImagesRemaining", user.monthlyImagesRemaining());
        return map;
    }

    @GetMapping("/me")
    public ResponseEntity<?> me(Authentication auth) {
        if (auth == null) return ResponseEntity.status(401).body(Map.of("error", "Not authenticated"));
        return userService.findByEmail(auth.getName())
                .map(user -> {
                    var map = new java.util.LinkedHashMap<String, Object>();
                    map.put("email", user.getEmail());
                    map.put("plan", user.getPlan().name());
                    map.put("maxFileSizeMb", user.getPlan().maxFileSizeBytes() / 1024 / 1024);
                    map.put("maxFilesPerJob", user.getPlan().maxFilesPerJob());
                    map.put("hdDownloadAvailable", user.getPlan() == User.Plan.FREE && user.isHdCreditAvailable());
                    map.put("emailVerified", user.isEmailVerified());
                    map.put("monthlyImagesRemaining", user.monthlyImagesRemaining());
                    return ResponseEntity.ok(map);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/verify/{token}")
    public ResponseEntity<?> verifyEmail(@PathVariable String token) {
        boolean ok = userService.verifyEmail(token);
        if (ok) return ResponseEntity.ok(Map.of("success", true));
        return ResponseEntity.badRequest().body(Map.of("error", "Token ungültig oder abgelaufen."));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<?> forgotPassword(@RequestBody Map<String, String> body) {
        String email = body.getOrDefault("email", "").trim().toLowerCase();
        String lang = body.getOrDefault("lang", "de");
        if (email.isBlank() || !email.contains("@")) {
            return ResponseEntity.badRequest().body(Map.of("error", "Ungültige E-Mail-Adresse."));
        }
        // Always return success to prevent email enumeration
        userService.forgotPassword(email, lang);
        return ResponseEntity.ok(Map.of("success", true));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<?> resetPassword(@RequestBody Map<String, String> body) {
        String token = body.getOrDefault("token", "");
        String newPassword = body.getOrDefault("password", "");
        if (token.isBlank() || newPassword.length() < 8) {
            return ResponseEntity.badRequest().body(Map.of("error", "Token und Passwort (min. 8 Zeichen) erforderlich."));
        }
        boolean ok = userService.resetPassword(token, newPassword);
        if (ok) return ResponseEntity.ok(Map.of("success", true));
        return ResponseEntity.badRequest().body(Map.of("error", "Token ungültig oder abgelaufen."));
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<?> resendVerification(@RequestBody Map<String, String> body, Authentication auth) {
        String email = auth != null ? auth.getName() : body.getOrDefault("email", "");
        String lang = body.getOrDefault("lang", "de");
        try {
            userService.resendVerification(email, lang);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
