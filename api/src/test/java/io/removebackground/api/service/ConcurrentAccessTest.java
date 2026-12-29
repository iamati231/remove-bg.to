package io.removebackground.api.service;

import io.removebackground.api.model.User;
import io.removebackground.api.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

@SpringBootTest
@TestPropertySource(properties = {
        "management.health.redis.enabled=false",
        "app.jwt.secret=test-jwt-secret-at-least-32-bytes-long-for-hs256",
        "spring.mail.host=localhost",
        "spring.mail.port=1",
        "spring.mail.username=test",
        "spring.mail.password=test",
        "spring.data.redis.port=1",
        "app.worker.url=http://localhost:1",
        "app.storage.path=target/concurrent-access-test",
})
class ConcurrentAccessTest {

    private static final String PASSWORD = "Concurrent-1!";

    @Autowired
    private UserService users;

    @Autowired
    private ApiKeyService apiKeys;

    @Autowired
    private UserRepository userRepository;

    @MockitoBean
    private EmailService mail;

    @MockitoSpyBean
    private PasswordEncoder passwordEncoder;

    @Test
    void parallelRequestsAllSucceed() throws Exception {
        String email = address("owner");
        users.register(email, PASSWORD, "de");
        String apiKey = apiKeys.getOrCreate(email).getKey();

        int rounds = 10;
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> calls = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
            for (int i = 0; i < rounds; i++) {
                for (Callable<Object> call : List.<Callable<Object>>of(
                        () -> users.login(email, PASSWORD),
                        () -> users.register(address("new"), PASSWORD, "de"),
                        () -> apiKeys.validateAndConsume(apiKey),
                        () -> {
                            users.incrementMonthlyImageCount(email, 1);
                            return null;
                        })) {
                    calls.add(pool.submit(() -> {
                        start.await();
                        return call.call();
                    }));
                }
            }
            start.countDown();
            for (Future<?> call : calls) {
                try {
                    call.get(60, TimeUnit.SECONDS);
                } catch (ExecutionException e) {
                    Throwable cause = e;
                    while (cause.getCause() != null) cause = cause.getCause();
                    failures.add(cause.getMessage());
                }
            }
        }

        assertThat(failures).isEmpty();
        // Half of the writers add one image each, so none of them may be lost.
        assertThat(user(email).getMonthlyImageCount()).isEqualTo(2 * rounds);
    }

    @Test
    void mailIsSentOutsideTransactions() {
        List<Boolean> inTransaction = new ArrayList<>();
        when(mail.isEnabled()).thenReturn(true);
        when(mail.sendVerificationEmail(any(), any(), any(), anyBoolean()))
                .thenAnswer(i -> inTransaction.add(TransactionSynchronizationManager.isActualTransactionActive()));
        when(mail.sendPasswordResetEmail(any(), any(), any()))
                .thenAnswer(i -> inTransaction.add(TransactionSynchronizationManager.isActualTransactionActive()));

        String email = address("mail");
        users.register(email, PASSWORD, "de");
        assertThat(users.resendVerification(email, "de")).isTrue();
        assertThat(users.forgotPassword(email, "de")).isTrue();

        assertThat(inTransaction).containsExactly(false, false, false);
    }

    @Test
    void passwordsAreHashedOutsideTransactions() {
        List<Boolean> inTransaction = new ArrayList<>();
        Answer<Object> record = call -> {
            inTransaction.add(TransactionSynchronizationManager.isActualTransactionActive());
            return call.callRealMethod();
        };
        doAnswer(record).when(passwordEncoder).encode(any());
        doAnswer(record).when(passwordEncoder).matches(any(), any());

        String email = address("hash");
        users.register(email, PASSWORD, "de");
        users.login(email, PASSWORD);
        users.changePassword(email, PASSWORD, "Umgezogen-nach-2!");
        users.forgotPassword(email, "de");
        assertThat(users.resetPassword(user(email).getResetPasswordToken(), "Neu-gesetzt-3!")).isTrue();

        // register, login, change (old and new), reset
        assertThat(inTransaction).containsExactly(false, false, false, false, false);
    }

    @Test
    void loginKeepsAChangeMadeWhileThePasswordWasChecked() {
        String email = address("kept");
        users.register(email, PASSWORD, "de");
        doAnswer(call -> {
            users.incrementMonthlyImageCount(email, 1);
            return call.callRealMethod();
        }).when(passwordEncoder).matches(any(), any());

        users.login(email, PASSWORD);

        assertThat(user(email).getMonthlyImageCount()).isEqualTo(1);
    }

    @Test
    void loginAndChangeAreRefusedWhenThePasswordWasReplacedMeanwhile() {
        String email = address("replaced");
        users.register(email, PASSWORD, "de");
        doAnswer(call -> {
            Object matched = call.callRealMethod();
            change(email, u -> u.setPasswordHash("replaced"));
            return matched;
        }).when(passwordEncoder).matches(any(), any());

        assertThatThrownBy(() -> users.login(email, PASSWORD)).hasMessage("INVALID_CREDENTIALS");
        change(email, u -> u.setPasswordHash(passwordEncoder.encode(PASSWORD)));
        assertThatThrownBy(() -> users.changePassword(email, PASSWORD, "Umgezogen-nach-2!")).hasMessage("WRONG_PASSWORD");
        assertThat(user(email).getPasswordHash()).isEqualTo("replaced");
    }

    @Test
    void loginAndChangeAreRefusedWhenTheAccountIsClosedMeanwhile() {
        refusedWhenClosedMeanwhile(u -> u.setLocked(true), u -> u.setLocked(false), "ACCOUNT_LOCKED");
        refusedWhenClosedMeanwhile(u -> u.setDeletedAt(Instant.now()), u -> u.setDeletedAt(null), "INVALID_CREDENTIALS");
    }

    private void refusedWhenClosedMeanwhile(Consumer<User> close, Consumer<User> reopen, String loginError) {
        String email = address("closed");
        users.register(email, PASSWORD, "de");
        String hash = user(email).getPasswordHash();
        doAnswer(call -> {
            Object matched = call.callRealMethod();
            change(email, close);
            return matched;
        }).when(passwordEncoder).matches(any(), any());

        assertThatThrownBy(() -> users.login(email, PASSWORD)).hasMessage(loginError);
        change(email, reopen);
        assertThatThrownBy(() -> users.changePassword(email, PASSWORD, "Umgezogen-nach-2!")).hasMessage("WRONG_PASSWORD");
        assertThat(user(email).getPasswordHash()).isEqualTo(hash);
    }

    @Test
    void changeAndResetKeepOtherChangesAndATokenWorksOnce() {
        String email = address("once");
        users.register(email, PASSWORD, "de");
        doAnswer(call -> {
            users.incrementMonthlyImageCount(email, 1);
            return call.callRealMethod();
        }).when(passwordEncoder).encode(any());

        users.changePassword(email, PASSWORD, "Umgezogen-nach-2!");
        users.forgotPassword(email, "de");
        String token = user(email).getResetPasswordToken();
        assertThat(users.resetPassword(token, "Neu-gesetzt-3!")).isTrue();

        assertThat(user(email).getMonthlyImageCount()).isEqualTo(2);
        assertThat(users.resetPassword(token, "Nochmal-neu-4!")).isFalse();
    }

    @Test
    void registerAndResetCheckAgainAfterHashing() {
        String taken = address("taken");
        String email = address("reset");
        users.register(email, PASSWORD, "de");
        users.forgotPassword(email, "de");
        String token = user(email).getResetPasswordToken();
        doAnswer(call -> {
            userRepository.save(new User(taken, "other"));
            return call.callRealMethod();
        }).when(passwordEncoder).encode(any());

        assertThatThrownBy(() -> users.register(taken, PASSWORD, "de")).hasMessage("EMAIL_ALREADY_REGISTERED");

        doAnswer(call -> {
            change(email, u -> u.setResetPasswordToken(null));
            return call.callRealMethod();
        }).when(passwordEncoder).encode(any());

        assertThat(users.resetPassword(token, "Neu-gesetzt-3!")).isFalse();
    }

    private User user(String email) {
        return userRepository.findByEmailIgnoreCase(email).orElseThrow();
    }

    private void change(String email, Consumer<User> edit) {
        User user = user(email);
        edit.accept(user);
        userRepository.save(user);
    }

    private static String address(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@example.com";
    }
}
