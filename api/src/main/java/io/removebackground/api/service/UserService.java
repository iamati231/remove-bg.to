package io.removebackground.api.service;

import io.removebackground.api.model.User;
import io.removebackground.api.repository.UserRepository;
import io.removebackground.api.security.JwtUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService implements UserDetailsService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final EmailService emailService;
    private final ApiKeyService apiKeyService;

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        return userRepository.findByEmailIgnoreCase(email)
                .map(u -> {
                    String[] roles = u.isAdmin() ? new String[]{"USER", "ADMIN"} : new String[]{"USER"};
                    return org.springframework.security.core.userdetails.User
                            .withUsername(u.getEmail())
                            .password(u.getPasswordHash())
                            .roles(roles)
                            .build();
                })
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + email));
    }

    @Transactional
    public String register(String email, String rawPassword, String lang) {
        String lower = email.toLowerCase().trim();
        if (userRepository.findByEmailIgnoreCase(lower).isPresent()) {
            throw new IllegalArgumentException("EMAIL_ALREADY_REGISTERED");
        }
        validatePasswordStrength(rawPassword);
        User user = new User(lower, passwordEncoder.encode(rawPassword));

        // Email verification
        String token = generateSecureToken();
        user.setVerificationToken(token);
        user.setVerificationTokenExpiry(Instant.now().plus(1, java.time.temporal.ChronoUnit.HOURS));
        user.setEmailVerified(!emailService.isEnabled()); // auto-verify if no mail configured

        userRepository.save(user);

        if (emailService.isEnabled()) {
            emailService.sendVerificationEmail(lower, token, lang != null ? lang : "de", true);
        }

        return jwtUtil.generate(lower);
    }

    @Transactional
    public String login(String email, String password) {
        User user = userRepository.findByEmailIgnoreCase(email.toLowerCase().trim())
                .orElseThrow(() -> new IllegalArgumentException("INVALID_CREDENTIALS"));
        if (user.getDeletedAt() != null) {
            throw new IllegalArgumentException("INVALID_CREDENTIALS");
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new IllegalArgumentException("INVALID_CREDENTIALS");
        }
        if (user.isLocked()) {
            throw new IllegalArgumentException("ACCOUNT_LOCKED");
        }
        user.setLastLoginAt(Instant.now());
        userRepository.save(user);
        return jwtUtil.generate(user.getEmail());
    }

    @Transactional(readOnly = true)
    public Optional<User> findByEmail(String email) {
        return userRepository.findByEmailIgnoreCase(email);
    }

    @Transactional
    public boolean verifyEmail(String token) {
        return userRepository.findByVerificationToken(token)
                .filter(u -> u.getVerificationTokenExpiry() != null
                             && u.getVerificationTokenExpiry().isAfter(Instant.now()))
                .map(u -> {
                    u.setEmailVerified(true);
                    u.setVerificationToken(null);
                    u.setVerificationTokenExpiry(null);
                    userRepository.save(u);
                    return true;
                })
                .orElse(false);
    }

    @Transactional
    public void resendVerification(String email, String lang) {
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new IllegalArgumentException("USER_NOT_FOUND"));
        if (user.isEmailVerified()) return;
        String token = generateSecureToken();
        user.setVerificationToken(token);
        user.setVerificationTokenExpiry(Instant.now().plus(1, java.time.temporal.ChronoUnit.HOURS));
        userRepository.save(user);
        emailService.sendVerificationEmail(email, token, lang != null ? lang : "de", false);
    }

    @Transactional
    public void changePassword(String email, String currentPassword, String newPassword) {
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new IllegalArgumentException("USER_NOT_FOUND"));
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new IllegalArgumentException("WRONG_PASSWORD");
        }
        validatePasswordStrength(newPassword);
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setTokensValidAfter(Instant.now());
        userRepository.save(user);
        log.info("Password changed for {}", email);
    }

    @Transactional
    public void incrementMonthlyImageCount(String email, int count) {
        incrementMonthlyImageCount(email, count, "UI");
    }

    @Transactional
    public void incrementMonthlyImageCount(String email, int count, String source) {
        userRepository.findByEmailIgnoreCase(email).ifPresent(u -> {
            u.incrementMonthlyImageCount(count, source);
            userRepository.save(u);
        });
    }

    @Transactional
    public void updateProfile(String email, String firstName, String lastName) {
        userRepository.findByEmailIgnoreCase(email).ifPresent(u -> {
            u.setFirstName(firstName != null ? firstName.trim() : null);
            u.setLastName(lastName != null ? lastName.trim() : null);
            userRepository.save(u);
        });
    }

    @Transactional(readOnly = true)
    public int getMonthlyImagesRemaining(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .map(User::monthlyImagesRemaining)
                .orElse(50);
    }

    @Transactional
    public void upgradePlan(String stripeCustomerId, String stripeSubscriptionId, User.Plan plan) {
        userRepository.findByStripeCustomerId(stripeCustomerId).ifPresent(user -> {
            user.setPlan(plan);
            user.setStripeSubscriptionId(stripeSubscriptionId);
            userRepository.save(user);
            apiKeyService.syncPlanForEmail(user.getEmail(), plan, stripeSubscriptionId);
            log.info("User {} upgraded to plan {}", user.getEmail(), plan);
        });
    }

    @Transactional
    public void downgradePlan(String stripeSubscriptionId) {
        userRepository.findByStripeSubscriptionId(stripeSubscriptionId).ifPresent(user -> {
            user.setPlan(User.Plan.FREE);
            user.setStripeSubscriptionId(null);
            userRepository.save(user);
            apiKeyService.syncPlanForEmail(user.getEmail(), User.Plan.FREE, null);
            log.info("User {} downgraded to FREE", user.getEmail());
        });
    }

    @Transactional(readOnly = true)
    public boolean isHdCreditAvailable(String email) {
        return findByEmail(email).map(User::isHdCreditAvailable).orElse(false);
    }

    @Transactional
    public boolean consumeHdCredit(String email) {
        Optional<User> opt = userRepository.findByEmailIgnoreCase(email.toLowerCase().trim());
        if (opt.isEmpty()) return false;
        User user = opt.get();
        if (!user.isHdCreditAvailable()) return false;
        user.setHdCreditUsedAt(Instant.now());
        userRepository.save(user);
        log.info("HD credit consumed for {}", email);
        return true;
    }

    /** Gives the credit back after a download that never reached the user. */
    @Transactional
    public void refundHdCredit(String email) {
        userRepository.findByEmailIgnoreCase(email).ifPresent(user -> {
            user.setHdCreditUsedAt(null);
            userRepository.save(user);
            log.info("HD credit refunded for {}", email);
        });
    }

    @Transactional
    public void forgotPassword(String email, String lang) {
        userRepository.findByEmailIgnoreCase(email.toLowerCase().trim()).ifPresent(user -> {
            String token = generateSecureToken();
            user.setResetPasswordToken(token);
            user.setResetPasswordTokenExpiry(Instant.now().plus(1, java.time.temporal.ChronoUnit.HOURS));
            userRepository.save(user);
            emailService.sendPasswordResetEmail(email, token, lang != null ? lang : "de");
            log.info("Password reset requested for {}", email);
        });
    }

    @Transactional
    public boolean resetPassword(String token, String newPassword) {
        validatePasswordStrength(newPassword);
        return userRepository.findByResetPasswordToken(token)
                .filter(u -> u.getResetPasswordTokenExpiry() != null
                             && u.getResetPasswordTokenExpiry().isAfter(Instant.now()))
                .map(u -> {
                    u.setPasswordHash(passwordEncoder.encode(newPassword));
                    u.setResetPasswordToken(null);
                    u.setResetPasswordTokenExpiry(null);
                    u.setTokensValidAfter(Instant.now());
                    userRepository.save(u);
                    log.info("Password reset successful for {}", u.getEmail());
                    return true;
                })
                .orElse(false);
    }

    /**
     * Validates password strength. Requirements:
     * - At least 8 characters
     * - At least one letter (a-z or A-Z)
     * - At least one digit or special character
     *
     * @throws IllegalArgumentException with key {@code PASSWORD_TOO_WEAK} if requirements not met
     */
    public static void validatePasswordStrength(String password) {
        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException("PASSWORD_TOO_SHORT");
        }
        boolean hasLetter  = password.chars().anyMatch(Character::isLetter);
        boolean hasNonLetter = password.chars().anyMatch(c -> !Character.isLetter(c));
        if (!hasLetter || !hasNonLetter) {
            throw new IllegalArgumentException("PASSWORD_TOO_WEAK");
        }
    }

    private static String generateSecureToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    @Transactional
    public void setStripeCustomerId(String email, String stripeCustomerId) {
        userRepository.findByEmailIgnoreCase(email).ifPresent(user -> {
            user.setStripeCustomerId(stripeCustomerId);
            userRepository.save(user);
        });
    }
}
