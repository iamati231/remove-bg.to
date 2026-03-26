package io.removebackground.api.controller;

import io.removebackground.api.model.User;
import io.removebackground.api.service.ClientIpService;
import io.removebackground.api.service.LoginAttemptService;
import io.removebackground.api.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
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
    private final LoginAttemptService loginAttemptService;
    private final ClientIpService clientIpService;

    @Value("${app.jwt.cookie-name:auth_token}")
    private String jwtCookieName;
    @Value("${app.jwt.cookie-secure:true}")
    private boolean jwtCookieSecure;
    @Value("${app.jwt.cookie-same-site:Strict}")
    private String jwtCookieSameSite;
    @Value("${app.jwt.cookie-domain:}")
    private String jwtCookieDomain;
    @Value("${app.jwt.expiry-days:30}")
    private int jwtExpiryDays;

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody Map<String, String> body, HttpServletRequest request, HttpServletResponse response) {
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
    public ResponseEntity<?> login(@RequestBody Map<String, String> body, HttpServletRequest request, HttpServletResponse response) {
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
        clearAuthCookie(response);
        return ResponseEntity.ok(Map.of("success", true));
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

    private void setAuthCookie(HttpServletResponse response, String token) {
        int maxAge = jwtExpiryDays * 24 * 60 * 60;
        StringBuilder cookie = new StringBuilder();
        cookie.append(jwtCookieName).append("=").append(token)
                .append("; Path=/")
                .append("; Max-Age=").append(maxAge)
                .append("; HttpOnly")
                .append("; SameSite=").append(jwtCookieSameSite);
        if (jwtCookieSecure) cookie.append("; Secure");
        if (jwtCookieDomain != null && !jwtCookieDomain.isBlank()) {
            cookie.append("; Domain=").append(jwtCookieDomain.trim());
        }
        response.addHeader("Set-Cookie", cookie.toString());
    }

    private void clearAuthCookie(HttpServletResponse response) {
        StringBuilder cookie = new StringBuilder();
        cookie.append(jwtCookieName).append("=")
                .append("; Path=/")
                .append("; Max-Age=0")
                .append("; HttpOnly")
                .append("; SameSite=").append(jwtCookieSameSite);
        if (jwtCookieSecure) cookie.append("; Secure");
        if (jwtCookieDomain != null && !jwtCookieDomain.isBlank()) {
            cookie.append("; Domain=").append(jwtCookieDomain.trim());
        }
        response.addHeader("Set-Cookie", cookie.toString());
    }
}
