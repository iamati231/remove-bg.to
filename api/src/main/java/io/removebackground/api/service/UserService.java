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
import org.springframework.transaction.support.TransactionTemplate;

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
    // For the methods that hash passwords or send mail: both happen outside the transaction,
    // which holds the only connection.
    private final TransactionTemplate transaction;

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

    public String register(String email, String rawPassword, String lang) {
        String lower = email.toLowerCase().trim();
        String token = generateSecureToken();
        requireFreeAddress(lower);
        validatePasswordStrength(rawPassword);
        String passwordHash = passwordEncoder.encode(rawPassword);
        transaction.executeWithoutResult(status -> {
            requireFreeAddress(lower); // another registration may have come first
            User user = new User(lower, passwordHash);

            // Email verification
            user.setVerificationToken(token);
            user.setVerificationTokenExpiry(Instant.now().plus(1, java.time.temporal.ChronoUnit.HOURS));
            user.setEmailVerified(!emailService.isEnabled()); // auto-verify if no mail configured

            userRepository.save(user);
        });

        if (emailService.isEnabled()) {
            emailService.sendVerificationEmail(lower, token, lang != null ? lang : "de", true);
        }

        return jwtUtil.generate(lower);
    }

    public String login(String email, String password) {
        User found = userRepository.findByEmailIgnoreCase(email.toLowerCase().trim())
                .filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> new IllegalArgumentException("INVALID_CREDENTIALS"));
        String id = found.getId();
        String checkedHash = found.getPasswordHash();
        if (!passwordEncoder.matches(password, checkedHash)) {
            throw new IllegalArgumentException("INVALID_CREDENTIALS");
        }
        return transaction.execute(status -> {
            // Read again: the account may have changed while the password was checked.
            User user = userRepository.findById(id)
                    .filter(u -> u.getDeletedAt() == null && checkedHash.equals(u.getPasswordHash()))
                    .orElseThrow(() -> new IllegalArgumentException("INVALID_CREDENTIALS"));
            if (user.isLocked()) {
                throw new IllegalArgumentException("ACCOUNT_LOCKED");
            }
            user.setLastLoginAt(Instant.now());
            userRepository.save(user);
            return jwtUtil.generate(user.getEmail());
        });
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

    /** Returns whether the address has what it needs: verified already, or a mail on its way. */
    public boolean resendVerification(String email, String lang) {
        String token = generateSecureToken();
        boolean verified = transaction.execute(status -> {
            User user = userRepository.findByEmailIgnoreCase(email)
                    .orElseThrow(() -> new IllegalArgumentException("USER_NOT_FOUND"));
            if (user.isEmailVerified()) return true;
            user.setVerificationToken(token);
            user.setVerificationTokenExpiry(Instant.now().plus(1, java.time.temporal.ChronoUnit.HOURS));
            userRepository.save(user);
            return false;
        });
        return verified || emailService.sendVerificationEmail(email, token, lang != null ? lang : "de", false);
    }

    public void changePassword(String email, String currentPassword, String newPassword) {
        User found = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new IllegalArgumentException("USER_NOT_FOUND"));
        String id = found.getId();
        String checkedHash = found.getPasswordHash();
        if (!passwordEncoder.matches(currentPassword, checkedHash)) {
            throw new IllegalArgumentException("WRONG_PASSWORD");
        }
        validatePasswordStrength(newPassword);
        String passwordHash = passwordEncoder.encode(newPassword);
        transaction.executeWithoutResult(status -> {
            // Read again: the account may have changed while the passwords were hashed.
            User user = userRepository.findById(id)
                    .filter(u -> u.getDeletedAt() == null && !u.isLocked() && checkedHash.equals(u.getPasswordHash()))
                    .orElseThrow(() -> new IllegalArgumentException("WRONG_PASSWORD"));
            user.setPasswordHash(passwordHash);
            user.setTokensValidAfter(Instant.now());
            userRepository.save(user);
        });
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

    /** Stores what the account's subscription grants and mirrors it onto the account's API key. */
    @Transactional
    public void setSubscription(String email, User.Plan plan, String stripeSubscriptionId, Instant cancelAt) {
        userRepository.findByEmailIgnoreCase(email).ifPresent(user -> {
            user.setPlan(plan);
            user.setStripeSubscriptionId(stripeSubscriptionId);
            user.setSubscriptionCancelAt(cancelAt);
            userRepository.save(user);
            apiKeyService.syncPlanForEmail(user.getEmail(), plan, stripeSubscriptionId);
            log.info("User {} is on plan {}", user.getEmail(), plan);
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

    /** Returns whether a mail went out. The public endpoint must not tell: it would reveal who has an account. */
    public boolean forgotPassword(String email, String lang) {
        String token = generateSecureToken();
        boolean known = transaction.execute(status ->
                userRepository.findByEmailIgnoreCase(email.toLowerCase().trim()).map(user -> {
                    user.setResetPasswordToken(token);
                    user.setResetPasswordTokenExpiry(Instant.now().plus(1, java.time.temporal.ChronoUnit.HOURS));
                    userRepository.save(user);
                    return true;
                }).orElse(false));
        if (!known) return false;
        boolean sent = emailService.sendPasswordResetEmail(email, token, lang != null ? lang : "de");
        log.info("Password reset requested for {}", email);
        return sent;
    }

    public boolean resetPassword(String token, String newPassword) {
        validatePasswordStrength(newPassword);
        // No hashing for a token that is unknown or expired.
        if (findResettable(token).isEmpty()) return false;
        String passwordHash = passwordEncoder.encode(newPassword);
        // Looked up again, so that a token works once.
        return transaction.execute(status -> findResettable(token)
                .map(u -> {
                    u.setPasswordHash(passwordHash);
                    u.setResetPasswordToken(null);
                    u.setResetPasswordTokenExpiry(null);
                    u.setTokensValidAfter(Instant.now());
                    userRepository.save(u);
                    log.info("Password reset successful for {}", u.getEmail());
                    return true;
                })
                .orElse(false));
    }

    private Optional<User> findResettable(String token) {
        return userRepository.findByResetPasswordToken(token)
                .filter(u -> u.getResetPasswordTokenExpiry() != null
                             && u.getResetPasswordTokenExpiry().isAfter(Instant.now()));
    }

    private void requireFreeAddress(String email) {
        if (userRepository.findByEmailIgnoreCase(email).isPresent()) {
            throw new IllegalArgumentException("EMAIL_ALREADY_REGISTERED");
        }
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
