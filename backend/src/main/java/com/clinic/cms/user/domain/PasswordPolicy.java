package com.clinic.cms.user.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Length-based password policy (NIST SP 800-63B style): long passwords, no forced character
 * classes, and a block on obviously weak choices. Breached-password lookup is a later hardening item.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 128;

    private static final Set<String> COMMON = Set.of(
            "password1234", "123456789012", "qwertyuiop12", "administrator", "welcome12345",
            "changeme1234", "letmein12345", "iloveyou1234", "passwordpassword");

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
}
