package io.removebackground.api.controller;

import io.removebackground.api.model.ApiKey;
import io.removebackground.api.service.ApiKeyService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/keys")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class ApiKeyController {

    private final ApiKeyService apiKeyService;

    /** Register or retrieve a free API key by email. */
    @PostMapping
    public ResponseEntity<?> register(@RequestBody Map<String, String> body) {
        String email = body.get("email");
        if (email == null || !email.contains("@")) {
            return ResponseEntity.badRequest().body(Map.of("error", "Gültige E-Mail-Adresse erforderlich."));
        }
        ApiKey key = apiKeyService.getOrCreate(email);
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
        return Map.of(
                "key",       k.getKey(),
                "email",     k.getEmail(),
                "plan",      k.getPlan().name(),
                "usage",     k.getMonthlyUsage(),
                "limit",     k.getPlan().monthlyLimit,
                "remaining", k.getRemainingRequests(),
                "resetMonth", k.getResetMonth()
        );
    }

    private Map<String, String> error(String msg) {
        return Map.of("error", msg, "timestamp", Instant.now().toString());
    }
}
