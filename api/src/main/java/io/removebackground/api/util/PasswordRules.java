package io.removebackground.api.util;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

/** Rules for a new password: length over character mix. Passwords already set are not checked again. */
public final class PasswordRules {

    private static final int MIN_CHARACTERS = 12;
    /** BCrypt takes no more. */
    private static final int MAX_BYTES = 72;

    /** Words passwords get built from, compared without digits and signs: "Passwort2024!" counts as "passwort". */
    // shortcut: a short hand-written list; take a breached-password list if guessable ones still get through.
    private static final Set<String> COMMON_WORDS = Set.of(
            "password", "passwort", "passwortpasswort", "passwordpassword", "meinpasswort", "mypassword",
            "qwertz", "qwerty", "qwertzuiop", "qwertyuiop", "asdfghjkl", "asdfasdfasdf", "qazwsxedc",
            "iloveyou", "ichliebedich", "hallo", "hallohallo", "willkommen", "welcome", "letmein", "admin",
            "administrator", "sonnenschein", "sunshine", "princess", "football", "fussball", "baseball",
            "superman", "starwars", "trustno", "changeme", "computer", "internet", "removebg", "removebgto",
            "removebackground");

    private static final String[] RUNS = {
            "0123456789".repeat(8), "9876543210".repeat(8),
            "abcdefghijklmnopqrstuvwxyz", "zyxwvutsrqponmlkjihgfedcba"};

    private PasswordRules() {
    }

    public static void check(String password, String email) {
        if (password == null || password.codePointCount(0, password.length()) < MIN_CHARACTERS) {
            throw new IllegalArgumentException("PASSWORD_TOO_SHORT");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new IllegalArgumentException("PASSWORD_TOO_LONG");
        }
        if (isGuessable(password.toLowerCase(Locale.ROOT), email.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("PASSWORD_TOO_COMMON");
        }
    }

    private static boolean isGuessable(String password, String email) {
        String words = letters(password);
        String name = email.split("@", 2)[0];
        return password.codePoints().distinct().count() < 5
                || Arrays.stream(RUNS).anyMatch(run -> run.contains(password))
                || COMMON_WORDS.contains(words)
                || password.contains(email) || password.equals(name)
                // Not for one or two letters: initials would rule out too much.
                || (words.length() > 2 && words.equals(letters(name)));
    }

    private static String letters(String s) {
        return s.replaceAll("[^\\p{L}]", "");
    }
}
