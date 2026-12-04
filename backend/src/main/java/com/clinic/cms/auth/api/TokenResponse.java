package com.clinic.cms.auth.api;

import com.clinic.cms.auth.application.AuthSession;
import java.time.Instant;

/** Body returned after login, refresh and password change. The refresh token travels only in the cookie. */
public record TokenResponse(String accessToken, String tokenType, Instant expiresAt, boolean mustChangePassword) {

    static TokenResponse from(AuthSession session) {
        return new TokenResponse(session.accessToken().value(), "Bearer", session.accessToken().expiresAt(),
                session.user().mustChangePassword());
    }
}
