package com.clinic.cms.user.application;

import java.util.UUID;

/**
 * Result of checking a login. {@code userId} is set whenever the email matched an account, so the
 * caller can audit the attempt; {@code user} is set only on SUCCESS.
 */
public record CredentialCheck(Status status, UUID userId, UserSnapshot user) {

    public enum Status {
        SUCCESS,
        BAD_CREDENTIALS,
        /** The account was already locked, so the password was not even checked. */
        LOCKED,
        /** This failed attempt reached the limit and locked the account. */
        JUST_LOCKED,
        DISABLED
    }

    public boolean succeeded() {
        return status == Status.SUCCESS;
    }
}
