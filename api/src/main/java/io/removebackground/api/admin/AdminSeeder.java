package io.removebackground.api.admin;

import io.removebackground.api.model.User;
import io.removebackground.api.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates an admin user on startup when ADMIN_SEED_EMAIL and ADMIN_SEED_PASSWORD
 * environment variables are set.
 *
 * - If the user does not exist, it is created with admin = true.
 * - If the user already exists, admin is set to true (idempotent).
 * - Once the account is set up, unset the env vars so the seeder becomes a no-op.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminSeeder implements ApplicationRunner {

    private final UserRepository  userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${ADMIN_SEED_EMAIL:}")
    private String seedEmail;

    @Value("${ADMIN_SEED_PASSWORD:}")
    private String seedPassword;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (seedEmail.isBlank() || seedPassword.isBlank()) {
            return; // env vars not set — nothing to do
        }

        String email = seedEmail.toLowerCase().trim();

        userRepository.findByEmailIgnoreCase(email).ifPresentOrElse(
                existing -> {
                    boolean changed = false;
                    if (!existing.isAdmin()) {
                        existing.setAdmin(true);
                        changed = true;
                    }
                    if (existing.getPlan() != User.Plan.PRO) {
                        existing.setPlan(User.Plan.PRO);
                        changed = true;
                    }
                    if (changed) {
                        userRepository.save(existing);
                        log.info("AdminSeeder: updated {} — admin=true, plan=PRO", email);
                    } else {
                        log.info("AdminSeeder: {} is already admin/PRO — nothing to do", email);
                    }
                },
                () -> {
                    User admin = new User(email, passwordEncoder.encode(seedPassword));
                    admin.setAdmin(true);
                    admin.setPlan(User.Plan.PRO);
                    admin.setEmailVerified(true);
                    userRepository.save(admin);
                    log.info("AdminSeeder: created admin user {} with plan PRO", email);
                }
        );
    }
}
