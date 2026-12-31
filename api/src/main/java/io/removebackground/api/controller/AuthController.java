package io.removebackground.api.controller;

import io.removebackground.api.model.User;
import io.removebackground.api.security.JwtUtil;
import io.removebackground.api.service.ClientIpService;
import io.removebackground.api.service.JwtBlacklistService;
import io.removebackground.api.service.LoginAttemptService;
import io.removebackground.api.service.UserService;
import jakarta.servlet.http.Cookie;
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
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    // For typos, not the full address syntax: one @, a dot in the domain, no spaces or control characters.
    private static final Pattern EMAIL_SHAPE =
            Pattern.compile("[^@\\s\\p{Cntrl}]+@[^@\\s\\p{Cntrl}]+\\.[^@\\s\\p{Cntrl}]+");

    private final UserService userService;
    private final LoginAttemptService loginAttemptService;
    private final ClientIpService clientIpService;
    private final JwtUtil jwtUtil;
    private final JwtBlacklistService jwtBlacklistService;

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
        // 254 characters is the longest address mail servers take.
        if (email.length() > 254 || !EMAIL_SHAPE.matcher(email).matches() || password.isBlank()) {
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
            // A password that misses the rules says nothing about any account.
            if (!e.getMessage().startsWith("PASSWORD_")) loginAttemptService.recordFailure(ip);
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
            setAuthCookie(response, token);
            return ResponseEntity.ok(buildUserResponse(user));
        } catch (IllegalArgumentException e) {
            loginAttemptService.recordFailure(ip);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout(HttpServletRequest request, HttpServletResponse response) {
        String token = resolveCookieToken(request);
        if (token != null && jwtUtil.isValid(token)) {
            jwtBlacklistService.blacklist(jwtUtil.extractJti(token), jwtUtil.extractExpiry(token));
        }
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
        map.put("subscriptionCancelAt", user.getSubscriptionCancelAt());
        return map;
    }

    @GetMapping("/me")
    public ResponseEntity<?> me(Authentication auth) {
        if (auth == null) return ResponseEntity.status(401).body(Map.of("error", "Not authenticated"));
        return userService.findByEmail(auth.getName())
                .map(user -> {
                    var map = new java.util.LinkedHashMap<String, Object>();
                    map.put("email", user.getEmail());
                    map.put("firstName", user.getFirstName());
                    map.put("lastName", user.getLastName());
                    map.put("plan", user.getPlan().name());
                    map.put("maxFileSizeMb", user.getPlan().maxFileSizeBytes() / 1024 / 1024);
                    map.put("maxFilesPerJob", user.getPlan().maxFilesPerJob());
                    map.put("hdDownloadAvailable", user.getPlan() == User.Plan.FREE && user.isHdCreditAvailable());
                    map.put("emailVerified", user.isEmailVerified());
                    map.put("monthlyImagesRemaining", user.monthlyImagesRemaining());
                    map.put("monthlyJobLimit", user.monthlyJobLimit());
                    map.put("monthlyApiJobCount", user.getMonthlyApiJobCount());
                    map.put("monthlyUiJobCount", user.getMonthlyUiJobCount());
                    map.put("admin", user.isAdmin());
                    map.put("subscriptionCancelAt", user.getSubscriptionCancelAt());
                    return ResponseEntity.ok(map);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/profile")
    public ResponseEntity<?> updateProfile(@RequestBody Map<String, String> body, Authentication auth) {
        if (auth == null) return ResponseEntity.status(401).body(Map.of("error", "Not authenticated"));
        String firstName = body.getOrDefault("firstName", "").trim();
        String lastName  = body.getOrDefault("lastName",  "").trim();
        try {
            userService.updateProfile(auth.getName(),
                    firstName.isBlank() ? null : firstName,
                    lastName.isBlank()  ? null : lastName);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
        return ResponseEntity.ok(Map.of("success", true));
    }

    @GetMapping("/verify/{token}")
    public ResponseEntity<?> verifyEmail(@PathVariable String token) {
        boolean ok = userService.verifyEmail(token);
        if (ok) return ResponseEntity.ok(Map.of("success", true));
        return ResponseEntity.badRequest().body(Map.of("error", "INVALID_OR_EXPIRED_TOKEN"));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<?> forgotPassword(@RequestBody Map<String, String> body,
                                            HttpServletRequest request) {
        String ip = clientIpService.resolve(request);
        if (loginAttemptService.isBlocked(ip)) {
            return ResponseEntity.status(429).body(Map.of("error", "TOO_MANY_ATTEMPTS"));
        }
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
    public ResponseEntity<?> resetPassword(@RequestBody Map<String, String> body, HttpServletRequest request) {
        String token = body.getOrDefault("token", "");
        String newPassword = body.getOrDefault("password", "");
        if (token.isBlank() || newPassword.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Token und Passwort erforderlich."));
        }

        String ip = clientIpService.resolve(request);
        if (loginAttemptService.isBlocked(ip)) {
            return ResponseEntity.status(429).body(Map.of("error", "TOO_MANY_ATTEMPTS"));
        }

        boolean ok;
        try {
            ok = userService.resetPassword(token, newPassword);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
        if (ok) {
            return ResponseEntity.ok(Map.of("success", true));
        }
        loginAttemptService.recordFailure(ip);
        return ResponseEntity.badRequest().body(Map.of("error", "Token ungültig oder abgelaufen."));
    }

    @PostMapping("/change-password")
    public ResponseEntity<?> changePassword(@RequestBody Map<String, String> body,
                                            Authentication auth,
                                            HttpServletRequest request) {
        if (auth == null) return ResponseEntity.status(401).body(Map.of("error", "Authentication required."));
        String currentPassword = body.getOrDefault("currentPassword", "");
        String newPassword = body.getOrDefault("newPassword", "");
        if (currentPassword.isBlank() || newPassword.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_INPUT"));
        }
        // Counted per account: the caller holds a session and may come from any address.
        String account = "account:" + userService.findByEmail(auth.getName()).map(User::getId).orElse("unknown");
        if (loginAttemptService.isBlocked(account)) {
            return ResponseEntity.status(429).body(Map.of("error", "TOO_MANY_ATTEMPTS"));
        }
        try {
            userService.changePassword(auth.getName(), currentPassword, newPassword);
            // Invalidate the current token — the client must re-login with the new password
            String token = resolveCookieToken(request);
            if (token != null && jwtUtil.isValid(token)) {
                jwtBlacklistService.blacklist(jwtUtil.extractJti(token), jwtUtil.extractExpiry(token));
            }
            return ResponseEntity.ok(Map.of("success", true));
        } catch (IllegalArgumentException e) {
            if ("WRONG_PASSWORD".equals(e.getMessage())) loginAttemptService.recordFailure(account);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<?> resendVerification(@RequestBody Map<String, String> body,
                                                Authentication auth,
                                                HttpServletRequest request) {
        String ip = clientIpService.resolve(request);
        if (loginAttemptService.isBlocked(ip)) {
            return ResponseEntity.status(429).body(Map.of("error", "TOO_MANY_ATTEMPTS"));
        }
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

    /** Extracts the raw JWT string from the HttpOnly auth cookie, or null if absent. */
    private String resolveCookieToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie cookie : cookies) {
            if (jwtCookieName.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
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
