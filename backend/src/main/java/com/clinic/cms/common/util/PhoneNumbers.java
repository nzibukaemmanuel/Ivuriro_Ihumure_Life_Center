package com.clinic.cms.common.util;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Ugandan phone numbers (patients and staff). Staff type them every way (0700 123 456, 256700123456, +256-700-123-456);
 * we store one form, +256XXXXXXXXX, so the same number always matches itself in searches.
 */
public final class PhoneNumbers {

    private static final Pattern SEPARATORS = Pattern.compile("[\\s\\-().]");
    private static final Pattern NATIONAL = Pattern.compile("(?:\\+?256|0)(\\d{9})");

    private PhoneNumbers() {
    }

    /** @return the +256 form, or empty if the text is not a Ugandan number */
    public static Optional<String> normalize(String raw) {
        String compact = SEPARATORS.matcher(raw.trim()).replaceAll("");
        var m = NATIONAL.matcher(compact);
        return m.matches() ? Optional.of("+256" + m.group(1)) : Optional.empty();
    }
}
