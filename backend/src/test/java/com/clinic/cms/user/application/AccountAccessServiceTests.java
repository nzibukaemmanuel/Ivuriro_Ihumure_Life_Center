package com.clinic.cms.user.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.user.application.CredentialCheck.Status;
import com.clinic.cms.user.domain.User;
import com.clinic.cms.user.infrastructure.UserRepository;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class AccountAccessServiceTests {

    private static final String PASSWORD = "correct horse battery staple";

    @Autowired AccountAccessService access;
    @Autowired UserService userService;
    @Autowired UserRepository users;

    private User create(String email, String role) {
        return userService.createUser(new CreateUserCommand(email, "Test User", PASSWORD, Set.of(role), null));
    }

    @Test
    void correctPasswordSucceedsAndReturnsRolesAndPermissions() {
        create("admin@clinic.test", "ADMINISTRATOR");

        CredentialCheck check = access.verifyCredentials("ADMIN@clinic.test", PASSWORD, Instant.now());

        assertThat(check.status()).isEqualTo(Status.SUCCESS);
        assertThat(check.user().roles()).containsExactly("ADMINISTRATOR");
        assertThat(check.user().permissions()).contains("USER_WRITE", "AUDIT_READ");
        assertThat(check.user().mustChangePassword()).isTrue();
    }

    @Test
    void wrongPasswordAndUnknownEmailBothFailWithoutDetail() {
        create("known@clinic.test", "NURSE");

        assertThat(access.verifyCredentials("known@clinic.test", "wrong password here", Instant.now()).status())
                .isEqualTo(Status.BAD_CREDENTIALS);
        CredentialCheck unknown = access.verifyCredentials("nobody@clinic.test", PASSWORD, Instant.now());
        assertThat(unknown.status()).isEqualTo(Status.BAD_CREDENTIALS);
        assertThat(unknown.userId()).isNull();
    }

    @Test
    void fifthFailureLocksTheAccountAndLockedAccountRejectsCorrectPassword() {
        create("lock@clinic.test", "NURSE");
        Instant now = Instant.now();

        for (int i = 1; i < User.MAX_FAILED_ATTEMPTS; i++) {
            assertThat(access.verifyCredentials("lock@clinic.test", "wrong password " + i, now).status())
                    .isEqualTo(Status.BAD_CREDENTIALS);
        }
        assertThat(access.verifyCredentials("lock@clinic.test", "wrong password 5", now).status())
                .isEqualTo(Status.JUST_LOCKED);
        assertThat(access.verifyCredentials("lock@clinic.test", PASSWORD, now).status()).isEqualTo(Status.LOCKED);

        Instant later = now.plusSeconds(User.LOCK_MINUTES * 60 + 5);
        assertThat(access.verifyCredentials("lock@clinic.test", PASSWORD, later).status()).isEqualTo(Status.SUCCESS);
    }

    @Test
    void successResetsTheFailureCounter() {
        create("reset@clinic.test", "NURSE");
        Instant now = Instant.now();
        for (int i = 0; i < User.MAX_FAILED_ATTEMPTS - 1; i++) {
            access.verifyCredentials("reset@clinic.test", "wrong password " + i, now);
        }
        assertThat(access.verifyCredentials("reset@clinic.test", PASSWORD, now).status()).isEqualTo(Status.SUCCESS);
        assertThat(access.verifyCredentials("reset@clinic.test", "wrong password x", now).status())
                .isEqualTo(Status.BAD_CREDENTIALS);
    }

    @Test
    void disabledAccountCannotSignInEvenWithCorrectPassword() {
        create("off@clinic.test", "NURSE").deactivate();

        CredentialCheck check = access.verifyCredentials("off@clinic.test", PASSWORD, Instant.now());

        assertThat(check.status()).isEqualTo(Status.DISABLED);
        assertThat(check.user()).isNull();
    }

    @Test
    void findActiveHidesDisabledUsers() {
        User active = create("a@clinic.test", "DOCTOR");
        User disabled = create("d@clinic.test", "DOCTOR");
        disabled.deactivate();
        users.flush();

        assertThat(access.findActive(active.getId())).isPresent();
        assertThat(access.findActive(disabled.getId())).isEmpty();
    }
}
