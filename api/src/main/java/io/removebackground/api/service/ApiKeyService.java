package io.removebackground.api.service;

import io.removebackground.api.model.ApiKey;
import io.removebackground.api.repository.ApiKeyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ApiKeyService {

    private final ApiKeyRepository apiKeyRepository;

    // ── Public API ────────────────────────────────────────────────────────────

    /** Returns existing key for email or creates a new FREE-tier key. */
    @Transactional
    public ApiKey getOrCreate(String email) {
        String lower = email.toLowerCase().trim();
        return apiKeyRepository.findByEmailIgnoreCase(lower).orElseGet(() -> {
            String token = "rmbg_" + UUID.randomUUID().toString().replace("-", "");
            ApiKey key = new ApiKey(token, lower);
            ApiKey saved = apiKeyRepository.save(key);
            log.info("Created API key for {}", lower);
            return saved;
        });
    }

    @Transactional(readOnly = true)
    public Optional<ApiKey> findByToken(String token) {
        return apiKeyRepository.findById(token);
    }

    /**
     * Validates the key and increments usage.
     * Returns false if key not found or rate limit exceeded.
     */
    @Transactional
    public boolean validateAndConsume(String token) {
        Optional<ApiKey> opt = apiKeyRepository.findById(token);
        if (opt.isEmpty()) return false;
        ApiKey key = opt.get();
        key.resetIfNewMonth();
        if (!key.isWithinLimit()) return false;
        key.setMonthlyUsage(key.getMonthlyUsage() + 1);
        apiKeyRepository.save(key);
        return true;
    }

    @Transactional
    public void upgradePlan(String token, ApiKey.Plan plan, String stripeSubId) {
        apiKeyRepository.findById(token).ifPresent(key -> {
            key.setPlan(plan);
            key.setStripeSubscriptionId(stripeSubId);
            apiKeyRepository.save(key);
            log.info("Upgraded key {} to plan {}", token, plan);
        });
    }

    @Transactional
    public void downgradePlan(String stripeSubId) {
        apiKeyRepository.findByStripeSubscriptionId(stripeSubId).ifPresent(key -> {
            key.setPlan(ApiKey.Plan.FREE);
            key.setStripeSubscriptionId(null);
            apiKeyRepository.save(key);
            log.info("Downgraded key {} to FREE (subscription cancelled)", key.getKey());
        });
    }

    @Transactional(readOnly = true)
    public Optional<ApiKey> findBySubscriptionId(String subId) {
        return apiKeyRepository.findByStripeSubscriptionId(subId);
    }
}
