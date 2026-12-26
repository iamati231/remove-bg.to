package io.removebackground.api.admin;

import com.stripe.exception.StripeException;
import io.removebackground.api.model.ApiKey;
import io.removebackground.api.model.User;
import io.removebackground.api.repository.ApiKeyRepository;
import io.removebackground.api.repository.UserRepository;
import io.removebackground.api.service.ApiKeyService;
import io.removebackground.api.service.EmailService;
import io.removebackground.api.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Account management for the panel. The rules live here, not in the buttons. */
@Service
@RequiredArgsConstructor
public class AdminService {

    private final UserRepository     userRepository;
    private final ApiKeyRepository   apiKeyRepository;
    private final ApiKeyService      apiKeyService;
    private final UserService        userService;
    private final EmailService       emailService;
    private final AdminStripeService stripeService;

    /** Returns all users ordered by registration date (newest first). */
    @Transactional(readOnly = true)
    public List<AdminUserDto> findAllUsers() {
        Map<String, ApiKey> keys = keysByEmail();
        return userRepository
                .findAll(Sort.by(Sort.Direction.DESC, "createdAt"))
                .stream()
                .map(user -> toDto(user, keys.get(user.getEmail().toLowerCase())))
                .toList();
    }

    /** Returns a single user by internal ID. */
    @Transactional(readOnly = true)
    public Optional<AdminUserDto> findUserById(String id) {
        return userRepository.findById(id).map(user -> toDto(user, keyOf(user).orElse(null)));
    }

    public User require(String id) {
        return userRepository.findById(id).orElseThrow(() -> new Refused(HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    /** Not for subscribers: the next Stripe event would undo the change, and billing would go on. */
    @Transactional
    public void changePlan(String id, User.Plan plan) {
        User user = require(id);
        if (user.getStripeSubscriptionId() != null || keyOf(user).map(ApiKey::getStripeSubscriptionId).isPresent()) {
            throw new Refused(HttpStatus.CONFLICT, "HAS_SUBSCRIPTION");
        }
        user.setPlan(plan);
        userRepository.save(user);
        apiKeyService.syncPlanForEmail(user.getEmail(), plan, null);
    }

    @Transactional
    public void setLocked(String id, boolean locked, String reason) {
        User user = require(id);
        // Otherwise an admin could shut the last one out of the panel for good.
        if (locked && user.isAdmin()) throw new Refused(HttpStatus.CONFLICT, "ADMIN_ACCOUNT");
        user.setLocked(locked);
        user.setLockReason(locked ? reason : null);
        userRepository.save(user);
    }

    /**
     * Marks the account as deleted and lets its subscriptions end with the paid period, because its
     * owner can no longer cancel them. Stripe comes first: if it fails, the account stays.
     */
    public void softDelete(String id) throws StripeException {
        User user = require(id);
        if (user.isAdmin()) throw new Refused(HttpStatus.CONFLICT, "ADMIN_ACCOUNT");
        stripeService.cancelAtPeriodEnd(user);
        // Read again: cancelling stored the end date on the account.
        User current = require(id);
        current.setDeletedAt(Instant.now());
        userRepository.save(current);
    }

    @Transactional
    public void restore(String id) {
        User user = require(id);
        user.setDeletedAt(null);
        userRepository.save(user);
    }

    /**
     * Removes a deleted account and its API key for good. Its subscriptions are cancelled first, or
     * nothing happens. Job files are left alone: they expire on their own.
     */
    public void purge(String id, String typedEmail) throws StripeException {
        User user = require(id);
        if (user.isAdmin()) throw new Refused(HttpStatus.CONFLICT, "ADMIN_ACCOUNT");
        if (user.getDeletedAt() == null) throw new Refused(HttpStatus.CONFLICT, "NOT_DELETED");
        if (!user.getEmail().equalsIgnoreCase(typedEmail)) {
            throw new Refused(HttpStatus.BAD_REQUEST, "EMAIL_MISMATCH");
        }
        stripeService.cancelNow(user);
        keyOf(user).ifPresent(apiKeyRepository::delete);
        userRepository.deleteById(id);
    }

    @Transactional
    public void resetUsage(String id) {
        User user = require(id);
        user.setMonthlyImageCount(0);
        user.setMonthlyApiJobCount(0);
        user.setMonthlyUiJobCount(0);
        userRepository.save(user);
        keyOf(user).ifPresent(key -> {
            key.setMonthlyUsage(0);
            apiKeyRepository.save(key);
        });
    }

    public void resetHdCredit(String id) {
        userService.refundHdCredit(require(id).getEmail());
    }

    public void resendVerification(String id) {
        User user = mailRecipient(id);
        if (user.isEmailVerified()) throw new Refused(HttpStatus.CONFLICT, "ALREADY_VERIFIED");
        requireSent(userService.resendVerification(user.getEmail(), "de"));
    }

    public void sendPasswordReset(String id) {
        requireSent(userService.forgotPassword(mailRecipient(id).getEmail(), "de"));
    }

    private static void requireSent(boolean sent) {
        if (!sent) throw new Refused(HttpStatus.BAD_GATEWAY, "MAIL_FAILED");
    }

    private User mailRecipient(String id) {
        User user = require(id);
        if (user.getDeletedAt() != null) throw new Refused(HttpStatus.CONFLICT, "DELETED");
        if (!emailService.isEnabled()) throw new Refused(HttpStatus.CONFLICT, "MAIL_OFF");
        return user;
    }

    /** The owner gets a new key on their next visit of the API page. */
    public void revokeApiKey(String id) throws StripeException {
        User user = require(id);
        ApiKey key = keyOf(user).orElseThrow(() -> new Refused(HttpStatus.NOT_FOUND, "NO_KEY"));
        // A subscription bought for the key alone would go on billing with nothing pointing at it.
        if (stripeService.billsTheKeyAlone(user)) {
            throw new Refused(HttpStatus.CONFLICT, "KEY_SUBSCRIPTION");
        }
        apiKeyRepository.delete(key);
    }

    /** Accounts whose records do not add up, judged from the database alone. */
    @Transactional(readOnly = true)
    public List<Finding> attention() {
        Map<String, ApiKey> keys = keysByEmail();
        List<Finding> found = new ArrayList<>();
        for (User user : userRepository.findAll()) {
            ApiKey key = keys.get(user.getEmail().toLowerCase());
            boolean disabled = user.isLocked() || user.getDeletedAt() != null;
            boolean subscribed = user.getStripeSubscriptionId() != null;
            boolean keySubscribed = key != null && key.getStripeSubscriptionId() != null;
            String keysOwn = AdminStripeService.ownSubscription(user, key);
            if (disabled && subscribed && user.getSubscriptionCancelAt() == null) {
                found.add(finding("DISABLED_WITH_SUBSCRIPTION", user));
            } else if (keysOwn != null && user.isLocked() && user.getDeletedAt() == null) {
                // Only for a lock: a deletion cancels this one too, and no date is kept for it.
                found.add(new Finding("DISABLED_WITH_SUBSCRIPTION", user.getId(), user.getEmail(), keysOwn,
                        "Abo des API-Keys"));
            }
            if (!user.isAdmin() && user.getPlan() != User.Plan.FREE && !subscribed && !keySubscribed) {
                found.add(finding("PAID_WITHOUT_SUBSCRIPTION", user));
            }
            if (user.getPlan() == User.Plan.FREE && subscribed) {
                found.add(finding("FREE_WITH_SUBSCRIPTION", user));
            }
            if (key != null && keysOwn == null && key.getPlan() != ApiKeyService.keyPlan(user.getPlan())) {
                found.add(finding("KEY_PLAN_MISMATCH", user));
            }
        }
        return found;
    }

    private static Finding finding(String type, User user) {
        return new Finding(type, user.getId(), user.getEmail(), user.getStripeSubscriptionId(), user.getPlan().name());
    }

    private Optional<ApiKey> keyOf(User user) {
        return apiKeyRepository.findByEmailIgnoreCase(user.getEmail());
    }

    private Map<String, ApiKey> keysByEmail() {
        return apiKeyRepository.findAll().stream()
                .collect(Collectors.toMap(key -> key.getEmail().toLowerCase(), Function.identity(), (a, b) -> a));
    }

    // ── Mapping ───────────────────────────────────────────────────────────────

    private AdminUserDto toDto(User u, ApiKey key) {
        // Both counters reset lazily, so reset before reading them.
        int remaining = u.monthlyImagesRemaining();
        if (key != null) key.resetIfNewMonth();

        return new AdminUserDto(
                // General
                u.getId(),
                u.getEmail(),
                u.getFirstName(),
                u.getLastName(),
                u.getCreatedAt(),
                u.getLastLoginAt(),

                // Account
                u.getPlan().name(),
                u.isEmailVerified(),
                u.isAdmin(),
                u.isLocked(),
                u.getLockReason(),
                u.getDeletedAt(),

                // Usage
                u.getMonthlyImageCount(),
                u.getMonthlyApiJobCount(),
                u.getMonthlyUiJobCount(),
                u.monthlyJobLimit(),
                remaining,

                // Payment
                u.getStripeCustomerId(),
                u.getStripeSubscriptionId(),

                // API Key; the API enforces the account's counter, so that is what remains
                key == null ? null : ApiKeyService.mask(key.getKey()),
                key == null ? null : key.getPlan().name(),
                key == null ? null : key.getMonthlyUsage(),
                key == null ? null : key.getPlan().monthlyLimit,
                key == null ? null : remaining,
                key == null ? null : key.getResetMonth(),

                u.getSubscriptionCancelAt(),
                AdminStripeService.ownSubscription(u, key),
                u.isHdCreditAvailable()
        );
    }
}
