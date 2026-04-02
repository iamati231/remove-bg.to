package io.removebackground.api.controller;

import io.removebackground.api.model.ApiKey;
import io.removebackground.api.model.User;
import io.removebackground.api.repository.UserRepository;
import io.removebackground.api.service.ApiKeyService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/keys")
@RequiredArgsConstructor
public class ApiKeyController {

    private final ApiKeyService apiKeyService;
    private final UserRepository userRepository;

    /** Get or create API key for the currently authenticated user. */
    @GetMapping("/me")
    public ResponseEntity<?> getMyKey(Authentication auth) {
        if (auth == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Authentication required."));
        }
        ApiKey key = apiKeyService.getOrCreate(auth.getName());
        return ResponseEntity.ok(toResponse(key));
    }

    /** Register or retrieve a free API key — requires an authenticated session. */
    @PostMapping
    public ResponseEntity<?> register(Authentication auth) {
        if (auth == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Authentication required."));
        }
        ApiKey key = apiKeyService.getOrCreate(auth.getName());
        return ResponseEntity.ok(toResponse(key));
    }

    /** Get key info and usage stats. */
    @GetMapping("/{token}")
    public ResponseEntity<?> getInfo(@PathVariable String token) {
        return apiKeyService.findByToken(token)
                .map(k -> ResponseEntity.ok(toResponse(k)))
                .orElse(ResponseEntity.notFound().build());
    }

    private Map<String, Object> toResponse(ApiKey k) {
        k.resetIfNewMonth();
        // Use User.monthlyImageCount as the unified counter (shared with web-UI uploads)
        User user = userRepository.findByEmailIgnoreCase(k.getEmail()).orElse(null);
        int usage     = user != null ? user.getMonthlyImageCount() : k.getMonthlyUsage();
        int limit     = k.getPlan().monthlyLimit;
        int remaining = user != null ? user.monthlyImagesRemaining() : k.getRemainingRequests();
        var m = new java.util.LinkedHashMap<String, Object>();
        m.put("key",        k.getKey());
        // email is intentionally omitted — callers already know their own email
        m.put("plan",       k.getPlan().name());
        m.put("usage",      usage);
        m.put("limit",      limit);
        m.put("remaining",  remaining);
        m.put("resetMonth", k.getResetMonth());
        m.put("maxFilesPerJob", switch (k.getPlan()) {
            case PRO -> 10;
            default  -> 5;
        });
        return m;
    }

    private Map<String, String> error(String msg) {
        return Map.of("error", msg, "timestamp", Instant.now().toString());
    }
}
