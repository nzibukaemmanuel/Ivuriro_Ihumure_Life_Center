package com.clinic.cms.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.auth.domain.RefreshToken;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.user.domain.Permission;
import com.clinic.cms.user.domain.Role;
import com.clinic.cms.user.domain.User;
import com.clinic.cms.user.infrastructure.RoleRepository;
import com.clinic.cms.user.infrastructure.UserRepository;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class UserPersistenceTests {

    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired RefreshTokenRepository tokens;

    @Test
    void migrationSeedsTheFourInitialRoles() {
        assertThat(roles.findAll()).extracting(Role::getCode)
                .contains("ADMINISTRATOR", "DOCTOR", "RECEPTIONIST", "NURSE");
    }

    @Test
    void administratorHoldsAllSystemAdministrationPermissions() {
        Role admin = roles.findByCode("ADMINISTRATOR").orElseThrow();
        assertThat(admin.getPermissions()).extracting(Permission::getCode)
                .contains("USER_READ", "USER_WRITE", "ROLE_READ", "AUDIT_READ");
    }

    @Test
    void nonAdminRolesHaveNoSystemAdministrationPermissions() {
        assertThat(roles.findByCode("NURSE").orElseThrow().getPermissions()).extracting(Permission::getCode)
                .doesNotContain("USER_READ", "USER_WRITE", "ROLE_READ", "AUDIT_READ");
    }

    @Test
    void savesUserWithRolesAndNormalizesEmail() {
        User u = new User("  Jane.Doe@Clinic.Test ", "Jane Doe", "hash");
        u.replaceRoles(Set.copyOf(roles.findByCodeIn(Set.of("DOCTOR"))));
        users.saveAndFlush(u);

        User found = users.findByEmail("jane.doe@clinic.test").orElseThrow();
        assertThat(found.getId()).isNotNull();
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.isMustChangePassword()).isTrue();
        assertThat(found.getRoles()).extracting(Role::getCode).containsExactly("DOCTOR");
    }

    @Test
    void duplicateEmailIsRejectedByTheDatabase() {
        users.saveAndFlush(new User("dup@clinic.test", "A", "hash"));
        assertThatThrownBy(() -> users.saveAndFlush(new User("DUP@clinic.test", "B", "hash")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void accountLocksAfterFiveFailedAttemptsAndUnlocksOnSuccess() {
        User u = new User("lock@clinic.test", "Lock", "hash");
        Instant now = Instant.now();
        for (int i = 0; i < User.MAX_FAILED_ATTEMPTS; i++) {
            assertThat(u.isLocked(now)).isFalse();
            u.recordFailedLogin(now);
        }
        assertThat(u.isLocked(now)).isTrue();
        assertThat(u.isLocked(now.plusSeconds(User.LOCK_MINUTES * 60 + 1))).isFalse();

        u.recordSuccessfulLogin(now);
        assertThat(u.isLocked(now)).isFalse();
        assertThat(u.getFailedLoginAttempts()).isZero();
    }

    @Test
    void revokingAFamilyRevokesEveryTokenInIt() {
        User u = users.saveAndFlush(new User("tok@clinic.test", "Tok", "hash"));
        UUID family = UUID.randomUUID();
        Instant now = Instant.now();
        tokens.save(new RefreshToken(u.getId(), family, "a".repeat(64), now.plusSeconds(600)));
        tokens.save(new RefreshToken(u.getId(), family, "b".repeat(64), now.plusSeconds(600)));
        tokens.save(new RefreshToken(u.getId(), UUID.randomUUID(), "c".repeat(64), now.plusSeconds(600)));
        tokens.flush();

        assertThat(tokens.revokeFamily(family, now)).isEqualTo(2);
        tokens.flush();

        assertThat(tokens.findByTokenHash("c".repeat(64)).orElseThrow().isRevoked()).isFalse();
    }
}
