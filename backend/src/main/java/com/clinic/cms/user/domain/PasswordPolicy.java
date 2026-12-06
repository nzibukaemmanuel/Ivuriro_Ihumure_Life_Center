package com.clinic.cms.user.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Length-based password policy (NIST SP 800-63B style): long passwords, no forced character
 * classes, and a block on obviously weak choices: a short list of well-known passwords, passwords made only of
 * easy words (such as "welcomewelcome1" or the clinic's own name), and keyboard or alphabet runs. This is an offline
 * check; a lookup against a breached-password service would need a decision about sending data out.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 128;

    private static final Set<String> COMMON = Set.of(
            "password1234", "123456789012", "qwertyuiop12", "administrator", "welcome12345",
            "changeme1234", "letmein12345", "iloveyou1234", "passwordpassword");

    /** Words that make a password easy to guess when they are all there is (digits and symbols are ignored). */
    private static final Set<String> EASY_WORDS = Set.of(
            "password", "passw", "pass", "word", "welcome", "letmein", "qwerty", "qwertyuiop", "asdfgh", "asdfghjkl",
            "zxcvbn", "administrator", "admin", "root", "user", "login", "changeme", "iloveyou", "monkey", "dragon",
            "master", "secret", "love", "abc", "test", "guest", "clinic", "hospital", "doctor", "nurse", "staff",
            "ivuriro", "ihumure", "life", "center", "centre", "uganda", "kampala", "rwanda", "kigali", "football",
            "sunshine", "princess", "shadow", "freedom", "whatever", "hello", "trustno", "one", "two", "three");

    private static final String[] RUNS = {
            "qwertyuiop", "asdfghjkl", "zxcvbnm", "abcdefghijklmnopqrstuvwxyz", "0123456789"};

    private PasswordPolicy() {
    }

    /** Returns human-readable rule violations; empty means the password is acceptable. */
    public static List<String> violations(String password, String email) {
        List<String> problems = new ArrayList<>();
        if (password == null || password.length() < MIN_LENGTH) {
            problems.add("must be at least " + MIN_LENGTH + " characters long");
            return problems;
        }
        if (password.length() > MAX_LENGTH) {
            problems.add("must be at most " + MAX_LENGTH + " characters long");
        }
        String lower = password.toLowerCase(Locale.ROOT);
        if (COMMON.contains(lower)) {
            problems.add("is too common");
        }
        if (onlyEasyWords(lower)) {
            problems.add("is too easy to guess: add words of your own");
        }
        if (hasRun(lower, 8)) {
            problems.add("must not contain a keyboard or alphabet run such as qwertyuiop or 12345678");
        }
        if (password.chars().distinct().count() < 5) {
            problems.add("must contain at least 5 different characters");
        }
        if (email != null && !email.isBlank()) {
            String local = email.trim().toLowerCase(Locale.ROOT).split("@")[0];
            if (local.length() >= 4 && lower.contains(local)) {
                problems.add("must not contain your email name");
            }
        }
        return problems;
    }

    /** True when the letters of the password can be built entirely from {@link #EASY_WORDS}. */
    static boolean onlyEasyWords(String lower) {
        String letters = lower.replaceAll("[^a-z]", "");
        if (letters.isEmpty()) {
            return false;
        }
        boolean[] ok = new boolean[letters.length() + 1];
        ok[0] = true;
        for (int end = 1; end <= letters.length(); end++) {
            for (int start = 0; start < end && !ok[end]; start++) {
                ok[end] = ok[start] && EASY_WORDS.contains(letters.substring(start, end));
            }
        }
        return ok[letters.length()];
    }

    /** True when {@code length} characters in a row follow a keyboard row, the alphabet or the digits, forwards or backwards. */
    static boolean hasRun(String lower, int length) {
        for (String run : RUNS) {
            String back = new StringBuilder(run).reverse().toString();
            for (int i = 0; i + length <= run.length(); i++) {
                if (lower.contains(run.substring(i, i + length)) || lower.contains(back.substring(i, i + length))) {
                    return true;
                }
            }
        }
        return false;
    }
}
