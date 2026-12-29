package io.removebackground.api.service;

import io.removebackground.api.model.User;
import io.removebackground.api.repository.UserRepository;
import io.removebackground.api.security.JwtUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The rules a new password has to meet: at registration, on change and on reset. */
class PasswordRulesTest {

    private static final String EMAIL = "max.muster@example.test";
    private static final String GOOD = "Blaue Giraffen tanzen";

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final UserService users = new UserService(userRepository, passwordEncoder, mock(JwtUtil.class),
            mock(EmailService.class), mock(ApiKeyService.class), transaction);

    static Stream<String> acceptable() {
        return Stream.of(
                "gartenzaunig",                 // twelve letters are enough
                GOOD,                           // spaces count
                "abcdefgh".repeat(9),           // 72 bytes, the most the hash takes
                "Muster und Farben 7");
    }

    @ParameterizedTest
    @MethodSource("acceptable")
    void accepts(String password) {
        assertThatCode(() -> users.register(EMAIL, password, "de")).doesNotThrowAnyException();
    }

    static Stream<Object> refused() {
        return Stream.of(
                arguments("elf-Zeichen", "PASSWORD_TOO_SHORT"),
                arguments("\uD83C\uDF33".repeat(11), "PASSWORD_TOO_SHORT"),   // 11 characters, 22 in UTF-16
                arguments("abcdefgh".repeat(9) + "i", "PASSWORD_TOO_LONG"),
                arguments("äöüßé".repeat(8), "PASSWORD_TOO_LONG"),            // 40 characters, 80 bytes
                arguments("123456789012", "PASSWORD_TOO_COMMON"),
                arguments("1q2w3e4r5t6y", "PASSWORD_TOO_COMMON"),
                arguments("abababababab", "PASSWORD_TOO_COMMON"),
                arguments("Passwort2024!!", "PASSWORD_TOO_COMMON"),
                arguments("qwertzuiop123", "PASSWORD_TOO_COMMON"),
                arguments("MaxMuster2024!", "PASSWORD_TOO_COMMON"),
                arguments(EMAIL, "PASSWORD_TOO_COMMON"));
    }

    @ParameterizedTest
    @MethodSource("refused")
    void refuses(String password, String error) {
        assertThatThrownBy(() -> users.register(EMAIL, password, "de")).hasMessage(error);
    }

    @Test
    void aVeryShortMailNameDoesNotRuleOutItsLetters() {
        assertThatCode(() -> users.register("ai@example.test", "ai-7294-6183-05", "de")).doesNotThrowAnyException();
    }

    @Test
    void answersAboutThePasswordFirst() {
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(new User(EMAIL, "hash")));

        assertThatThrownBy(() -> users.register(EMAIL, "zu-kurz", "de")).hasMessage("PASSWORD_TOO_SHORT");
    }

    @Test
    void changeNeedsADifferentPassword() {
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(new User(EMAIL, "hash")));
        when(passwordEncoder.matches(GOOD, "hash")).thenReturn(true);

        assertThatThrownBy(() -> users.changePassword(EMAIL, GOOD, GOOD)).hasMessage("PASSWORD_UNCHANGED");

        verify(passwordEncoder, never()).encode(any());
        verifyNoInteractions(transaction);
    }

    @Test
    void resetAppliesTheSameRules() {
        User user = new User(EMAIL, "hash");
        user.setResetPasswordTokenExpiry(Instant.now().plusSeconds(60));
        when(userRepository.findByResetPasswordToken("token")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> users.resetPassword("token", "MaxMuster2024!")).hasMessage("PASSWORD_TOO_COMMON");

        verifyNoInteractions(transaction);
    }
}
