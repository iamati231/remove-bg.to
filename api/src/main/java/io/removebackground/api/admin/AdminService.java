package io.removebackground.api.admin;

import io.removebackground.api.model.ApiKey;
import io.removebackground.api.model.User;
import io.removebackground.api.repository.ApiKeyRepository;
import io.removebackground.api.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AdminService {

    private final UserRepository   userRepository;
    private final ApiKeyRepository apiKeyRepository;

    /** Returns all users ordered by registration date (newest first). */
    @Transactional(readOnly = true)
    public List<AdminUserDto> findAllUsers() {
        return userRepository
                .findAll(Sort.by(Sort.Direction.DESC, "createdAt"))
                .stream()
                .map(this::toDto)
                .toList();
    }

    /** Returns a single user by internal ID. */
    @Transactional(readOnly = true)
    public Optional<AdminUserDto> findUserById(String id) {
        return userRepository.findById(id).map(this::toDto);
    }

    /** Changes a user's plan. Returns false when the user does not exist. */
    @Transactional
    public boolean changePlan(String id, User.Plan plan) {
        return userRepository.findById(id).map(u -> {
            u.setPlan(plan);
            userRepository.save(u);
            return true;
        }).orElse(false);
    }

    /** Locks or unlocks an account. Returns false when the user does not exist. */
    @Transactional
    public boolean setLocked(String id, boolean locked, String reason) {
        return userRepository.findById(id).map(u -> {
            u.setLocked(locked);
            u.setLockReason(locked ? reason : null);
            userRepository.save(u);
            return true;
        }).orElse(false);
    }

    /**
     * Soft-deletes a user. The row stays in the DB but {@code deletedAt} is set.
     * Returns false when the user does not exist.
     */
    @Transactional
    public boolean softDelete(String id) {
        return userRepository.findById(id).map(u -> {
            u.setDeletedAt(Instant.now());
            userRepository.save(u);
            return true;
        }).orElse(false);
    }

    // ── Mapping ───────────────────────────────────────────────────────────────

    private AdminUserDto toDto(User u) {
        Optional<ApiKey> key = apiKeyRepository.findByEmailIgnoreCase(u.getEmail());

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
                u.monthlyImagesRemaining(),

                // Payment
                u.getStripeCustomerId(),
                u.getStripeSubscriptionId(),

                // API Key (nullable fields when no key exists)
                key.map(ApiKey::getKey).orElse(null),
                key.map(k -> k.getPlan().name()).orElse(null),
                key.map(ApiKey::getMonthlyUsage).orElse(null),
                key.map(k -> k.getPlan().monthlyLimit).orElse(null),
                key.map(ApiKey::getRemainingRequests).orElse(null),
                key.map(ApiKey::getResetMonth).orElse(null)
        );
    }
}
