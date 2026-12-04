package com.clinic.cms.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.clinic.cms.user.domain.PasswordPolicy;
import org.junit.jupiter.api.Test;

class PasswordPolicyTests {

    private static final String EMAIL = "jane.doe@clinic.test";

    @Test
    void acceptsLongPassphraseWithoutCharacterClassRules() {
        assertThat(PasswordPolicy.violations("correct horse battery staple", EMAIL)).isEmpty();
    }

    @Test
    void rejectsShortPasswordsAndNull() {
        assertThat(PasswordPolicy.violations("Short1!", EMAIL)).hasSize(1);
        assertThat(PasswordPolicy.violations(null, EMAIL)).hasSize(1);
    }

    @Test
    void rejectsTooLongPassword() {
        assertThat(PasswordPolicy.violations("a1b2c3d4".repeat(17), EMAIL))
                .anyMatch(p -> p.contains("at most"));
    }

    @Test
    void rejectsCommonPasswordsCaseInsensitively() {
        assertThat(PasswordPolicy.violations("PassWord1234", EMAIL)).contains("is too common");
    }

    @Test
    void rejectsLowVarietyPasswords() {
        assertThat(PasswordPolicy.violations("aaaaaaaaaaaaaaaa", EMAIL))
                .anyMatch(p -> p.contains("different characters"));
    }

    @Test
    void rejectsPasswordContainingEmailName() {
        assertThat(PasswordPolicy.violations("xx-jane.doe-xx-2026", EMAIL))
                .anyMatch(p -> p.contains("email name"));
    }
}
