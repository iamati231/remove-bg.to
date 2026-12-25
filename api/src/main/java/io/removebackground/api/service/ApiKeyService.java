package io.removebackground.api.service;

import io.removebackground.api.model.ApiKey;
import io.removebackground.api.model.User;
import io.removebackground.api.repository.ApiKeyRepository;
import io.removebackground.api.repository.UserRepository;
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
    private final UserRepository userRepository;

    // ── Public API ────────────────────────────────────────────────────────────

    /** Returns existing key for email or creates one. Plan is synced with the user plan. */
    @Transactional
    public ApiKey getOrCreate(String email) {
        String lower = email.toLowerCase().trim();
        ApiKey key = apiKeyRepository.findByEmailIgnoreCase(lower).orElseGet(() -> {
            String token = "rmbg_" + UUID.randomUUID().toString().replace("-", "");
            ApiKey created = new ApiKey(token, lower);
            log.info("Created API key for {}", lower);
            return created;
        });

        ApiKey.Plan targetPlan = resolvePlanForEmail(lower);
        if (key.getPlan() != targetPlan) {
            key.setPlan(targetPlan);
            if (targetPlan == ApiKey.Plan.FREE) {
                key.setStripeSubscriptionId(null);
            }
            log.info("Synced API key plan for {} to {}", lower, targetPlan);
        }
        return apiKeyRepository.save(key);
    }

    @Transactional(readOnly = true)
    public Optional<ApiKey> findByToken(String token) {
        return apiKeyRepository.findById(token);
    }

    /** A locked or deleted account takes its API key with it. */
    @Transactional(readOnly = true)
    public boolean isAccountDisabled(ApiKey key) {
        return userRepository.findByEmailIgnoreCase(key.getEmail()).map(ApiKeyService::isDisabled).orElse(false);
    }

    private static boolean isDisabled(User user) {
        return user.isLocked() || user.getDeletedAt() != null;
    }

    /** Whether the key's owner has quota left, from the same counter as below. Counts nothing. */
    @Transactional(readOnly = true)
    public boolean hasQuota(String token) {
        return apiKeyRepository.findById(token)
                .flatMap(key -> userRepository.findByEmailIgnoreCase(key.getEmail()))
                .map(user -> !isDisabled(user) && user.monthlyImagesRemaining() > 0)
                .orElse(false);
    }

    /**
     * Validates the key and increments usage.
     * Uses User.monthlyImageCount as the single source of truth so that
     * REST API calls and web-UI uploads share the same monthly counter.
     * Returns false if key not found, user not found or disabled, or rate limit exceeded.
     */
    @Transactional
    public boolean validateAndConsume(String token) {
        Optional<ApiKey> opt = apiKeyRepository.findById(token);
        if (opt.isEmpty()) return false;
        ApiKey key = opt.get();

        // Delegate limit check + increment to the User record (shared with web-UI jobs)
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(key.getEmail());
        if (userOpt.isEmpty()) return false;
        User user = userOpt.get();
        if (isDisabled(user) || user.monthlyImagesRemaining() <= 0) return false;
        user.incrementMonthlyImageCount(1, "API");
        userRepository.save(user);

        // Also keep ApiKey.monthlyUsage in sync for display on the API dashboard
        key.resetIfNewMonth();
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
            log.info("Upgraded key {} to plan {}", mask(token), plan);
        });
    }

    @Transactional
    public void downgradePlan(String stripeSubId) {
        apiKeyRepository.findByStripeSubscriptionId(stripeSubId).ifPresent(key -> {
            key.setPlan(ApiKey.Plan.FREE);
            key.setStripeSubscriptionId(null);
            apiKeyRepository.save(key);
            log.info("Downgraded key {} to FREE (subscription cancelled)", mask(key.getKey()));
        });
    }

    @Transactional(readOnly = true)
    public Optional<ApiKey> findBySubscriptionId(String subId) {
        return apiKeyRepository.findByStripeSubscriptionId(subId);
    }

    @Transactional
    public void syncPlanForEmail(String email, User.Plan userPlan, String stripeSubId) {
        String lower = email.toLowerCase().trim();
        apiKeyRepository.findByEmailIgnoreCase(lower).ifPresent(key -> {
            ApiKey.Plan target = keyPlan(userPlan);
            if (key.getPlan() != target || (target != ApiKey.Plan.FREE && stripeSubId != null && !stripeSubId.equals(key.getStripeSubscriptionId()))) {
                key.setPlan(target);
                key.setStripeSubscriptionId(target == ApiKey.Plan.FREE ? null : stripeSubId);
                apiKeyRepository.save(key);
                log.info("Synced API key {} to {} from user plan", mask(key.getKey()), target);
            }
        });
    }

    private ApiKey.Plan resolvePlanForEmail(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .map(User::getPlan)
                .map(ApiKeyService::keyPlan)
                .orElse(ApiKey.Plan.FREE);
    }

    public static ApiKey.Plan keyPlan(User.Plan plan) {
        return switch (plan) {
            case STARTER -> ApiKey.Plan.STARTER;
            case PRO -> ApiKey.Plan.PRO;
            default -> ApiKey.Plan.FREE;
        };
    }

    /** Masks an API key token for safe logging — keeps only enough prefix to correlate log lines. */
    public static String mask(String token) {
        if (token == null) return "null";
        return token.length() <= 9 ? "***" : token.substring(0, 9) + "…";
    }

}
