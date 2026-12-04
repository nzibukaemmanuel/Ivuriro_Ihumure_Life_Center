package com.clinic.cms.auth.application;

import com.clinic.cms.common.error.UnauthorizedException;
import com.clinic.cms.user.application.AccountAccessService;
import com.clinic.cms.user.application.CredentialCheck;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.application.UserSnapshot;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/**
 * Orchestrates sign-in, session refresh, sign-out and password change.
 * Deliberately NOT transactional itself: failed-login bookkeeping must commit even though the
 * request then ends in an error, so each collaborator opens its own short transaction.
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String GENERIC_FAILURE = "Invalid credentials, or the account is temporarily unavailable";

    private final AccountAccessService accounts;
    private final UserService userService;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokens;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public AuthSession login(String email, String password, String ip) {
        CredentialCheck check = accounts.verifyCredentials(email, password, clock.instant());

        if (!check.succeeded()) {
            events.publishEvent(new AuthEvent.LoginFailed(check.userId(), ip, check.status().name()));
            if (check.status() == CredentialCheck.Status.JUST_LOCKED) {
                events.publishEvent(new AuthEvent.AccountLocked(check.userId(), ip));
            }
            // One message for every failure so attackers cannot tell unknown, locked, disabled or wrong password apart.
            throw new UnauthorizedException("INVALID_CREDENTIALS", GENERIC_FAILURE);
        }
        events.publishEvent(new AuthEvent.LoginSucceeded(check.userId(), ip));
        return newSession(check.user());
    }

    /** Rotates the refresh token and returns a new access token built from the user's CURRENT permissions. */
    public AuthSession refresh(String rawRefreshToken) {
        RefreshTokenService.Rotation rotation = refreshTokens.rotate(rawRefreshToken);

        UserSnapshot user = accounts.findActive(rotation.userId()).orElse(null);
        if (user == null) {
            // Account was disabled after the session started: end every session now.
            refreshTokens.revokeAllForUser(rotation.userId());
            throw new InvalidRefreshTokenException();
        }
        events.publishEvent(new AuthEvent.SessionRefreshed(user.id()));
        return new AuthSession(accessTokenFor(user), rotation.next(), user);
    }

    public void logout(String rawRefreshToken) {
        refreshTokens.revoke(rawRefreshToken).ifPresent(id -> events.publishEvent(new AuthEvent.LoggedOut(id)));
    }

    /** Changes the password, ends all existing sessions, and starts a fresh unrestricted one. */
    public AuthSession changePassword(UUID userId, String currentPassword, String newPassword) {
        userService.changePassword(userId, currentPassword, newPassword);
        refreshTokens.revokeAllForUser(userId);
        events.publishEvent(new AuthEvent.PasswordChanged(userId));
        UserSnapshot user = accounts.findActive(userId).orElseThrow(InvalidRefreshTokenException::new);
        return newSession(user);
    }

    public UserSnapshot currentUser(UUID userId) {
        return accounts.findActive(userId)
                .orElseThrow(() -> new UnauthorizedException("INVALID_CREDENTIALS", GENERIC_FAILURE));
    }

    private AuthSession newSession(UserSnapshot user) {
        return new AuthSession(accessTokenFor(user), refreshTokens.startSession(user.id()), user);
    }

    private AccessToken accessTokenFor(UserSnapshot user) {
        return jwtService.issueAccessToken(user.id(), user.permissions(), user.mustChangePassword());
    }
}
