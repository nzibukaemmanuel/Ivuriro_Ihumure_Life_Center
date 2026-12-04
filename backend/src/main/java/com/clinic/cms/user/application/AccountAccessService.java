package com.clinic.cms.user.application;

import com.clinic.cms.user.domain.Permission;
import com.clinic.cms.user.domain.Role;
import com.clinic.cms.user.domain.User;
import com.clinic.cms.user.infrastructure.UserRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the auth module may ask of the user module: verify a login (with lockout bookkeeping) and
 * look up a current snapshot. Keeps entities and repositories private to the user module.
 */
@Service
public class AccountAccessService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    /** Compared against when the email is unknown, so response time does not reveal which emails exist. */
    private final String timingDummyHash;

    public AccountAccessService(UserRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.timingDummyHash = passwordEncoder.encode("timing-equalisation-only");
    }

    /** Failed attempts are recorded and committed; the caller turns every failure into one generic error. */
    @Transactional
    public CredentialCheck verifyCredentials(String email, String password, Instant now) {
        Optional<User> found = users.findByEmail(User.normalizeEmail(email));
        if (found.isEmpty()) {
            passwordEncoder.matches(password, timingDummyHash);
            return new CredentialCheck(CredentialCheck.Status.BAD_CREDENTIALS, null, null);
        }
        User user = found.get();

        if (user.isLocked(now)) {
            return new CredentialCheck(CredentialCheck.Status.LOCKED, user.getId(), null);
        }
        boolean passwordOk = passwordEncoder.matches(password, user.getPasswordHash());
        if (!user.isActive()) {
            return new CredentialCheck(CredentialCheck.Status.DISABLED, user.getId(), null);
        }
        if (!passwordOk) {
            user.recordFailedLogin(now);
            CredentialCheck.Status status = user.isLocked(now)
                    ? CredentialCheck.Status.JUST_LOCKED : CredentialCheck.Status.BAD_CREDENTIALS;
            return new CredentialCheck(status, user.getId(), null);
        }
        user.recordSuccessfulLogin(now);
        return new CredentialCheck(CredentialCheck.Status.SUCCESS, user.getId(), snapshot(user));
    }

    /** Fresh data (including current permissions) for an account that is still allowed to sign in. */
    @Transactional(readOnly = true)
    public Optional<UserSnapshot> findActive(UUID userId) {
        return users.findWithRolesById(userId).filter(User::isActive).map(AccountAccessService::snapshot);
    }

    private static UserSnapshot snapshot(User user) {
        Set<String> roles = user.getRoles().stream().map(Role::getCode).collect(Collectors.toSet());
        Set<String> permissions = user.getRoles().stream()
                .flatMap(r -> r.getPermissions().stream())
                .map(Permission::getCode)
                .collect(Collectors.toSet());
        return new UserSnapshot(user.getId(), user.getEmail(), user.getFullName(),
                user.isMustChangePassword(), roles, permissions);
    }
}
