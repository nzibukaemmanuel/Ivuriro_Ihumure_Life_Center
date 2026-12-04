package com.clinic.cms.common.security;

import java.util.UUID;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/** Refuses a token whose account has been deactivated or removed (the request then gets 401). */
final class ActiveAccountValidator implements OAuth2TokenValidator<Jwt> {

    private static final OAuth2Error INACTIVE = new OAuth2Error("invalid_token", "The account is not active", null);

    private final AccountStatusCheck accounts;

    ActiveAccountValidator(AccountStatusCheck accounts) {
        this.accounts = accounts;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        try {
            UUID userId = UUID.fromString(jwt.getSubject());
            return accounts.isActive(userId) ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(INACTIVE);
        } catch (IllegalArgumentException | NullPointerException e) {
            return OAuth2TokenValidatorResult.failure(INACTIVE); // a subject that is not a user id is never valid
        }
    }
}
