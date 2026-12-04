package com.clinic.cms.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.common.error.BusinessRuleException;
import com.clinic.cms.user.application.CreateUserCommand;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.domain.Role;
import com.clinic.cms.user.domain.User;
import com.clinic.cms.user.infrastructure.UserRepository;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class UserServiceTests {

    private static final String STRONG = "correct horse battery staple";

    @Autowired UserService service;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder encoder;

    private User create(String email, String password) {
        return service.createUser(new CreateUserCommand(email, "Test User", password, Set.of("NURSE"), null));
    }

    @Test
    void passwordsAreStoredAsArgon2idHashes() {
        User u = create("hash@clinic.test", STRONG);
        assertThat(u.getPasswordHash()).startsWith("$argon2id$").doesNotContain(STRONG);
        assertThat(encoder.matches(STRONG, u.getPasswordHash())).isTrue();
    }

    @Test
    void newUserMustChangePasswordAndGetsRequestedRole() {
        User u = create("new@clinic.test", STRONG);
        assertThat(u.isMustChangePassword()).isTrue();
        assertThat(u.getRoles()).extracting(Role::getCode).containsExactly("NURSE");
    }

    @Test
    void rejectsDuplicateEmailIgnoringCase() {
        create("same@clinic.test", STRONG);
        assertThatThrownBy(() -> create("SAME@clinic.test", STRONG))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("USER_EMAIL_TAKEN");
    }

    @Test
    void rejectsWeakPassword() {
        assertThatThrownBy(() -> create("weak@clinic.test", "short"))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("WEAK_PASSWORD");
    }

    @Test
    void rejectsUnknownRole() {
        assertThatThrownBy(() -> service.createUser(
                new CreateUserCommand("role@clinic.test", "X", STRONG, Set.of("WIZARD"), null)))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("UNKNOWN_ROLE");
    }

    @Test
    void changePasswordClearsMustChangeFlag() {
        User u = create("chg@clinic.test", STRONG);
        service.changePassword(u.getId(), STRONG, "another long passphrase here");

        User reloaded = users.findById(u.getId()).orElseThrow();
        assertThat(reloaded.isMustChangePassword()).isFalse();
        assertThat(encoder.matches("another long passphrase here", reloaded.getPasswordHash())).isTrue();
    }

    @Test
    void changePasswordRequiresCorrectCurrentPassword() {
        User u = create("cur@clinic.test", STRONG);
        assertThatThrownBy(() -> service.changePassword(u.getId(), "wrong password value", "another long passphrase here"))
                .extracting("code").isEqualTo("INVALID_CURRENT_PASSWORD");
    }

    @Test
    void changePasswordRejectsReuseAndWeakValues() {
        User u = create("reuse@clinic.test", STRONG);
        assertThatThrownBy(() -> service.changePassword(u.getId(), STRONG, STRONG))
                .extracting("code").isEqualTo("PASSWORD_REUSED");
        assertThatThrownBy(() -> service.changePassword(u.getId(), STRONG, "short"))
                .extracting("code").isEqualTo("WEAK_PASSWORD");
    }
}
