package com.clinic.cms.auth.application;

import com.clinic.cms.user.application.UserEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Ends every session of an account when an administrator deactivates it or resets its password.
 * Runs synchronously inside the publisher's transaction, so the account change and the session
 * revocation commit or roll back together.
 */
@Component
@RequiredArgsConstructor
class SessionRevocationListener {

    private final RefreshTokenService refreshTokens;

    @EventListener
    void onDeactivated(UserEvent.Deactivated event) {
        refreshTokens.revokeAllForUser(event.userId());
    }

    @EventListener
    void onPasswordReset(UserEvent.PasswordReset event) {
        refreshTokens.revokeAllForUser(event.userId());
    }
}
