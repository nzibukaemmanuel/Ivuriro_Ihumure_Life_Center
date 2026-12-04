package com.clinic.cms.auth.application;

import com.clinic.cms.common.error.UnauthorizedException;

/** Missing, unknown, expired, revoked or reused refresh token. The message never says which. */
public class InvalidRefreshTokenException extends UnauthorizedException {
    public InvalidRefreshTokenException() {
        super("INVALID_REFRESH_TOKEN", "Session is no longer valid, please sign in again");
    }
}
