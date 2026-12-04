package com.clinic.cms.auth.application;

import java.util.UUID;

/**
 * Security-relevant happenings, published as Spring events. The audit module (step 6) listens and
 * writes them to the audit log. Events carry ids and IP only: never emails, passwords or tokens.
 */
public sealed interface AuthEvent {

    /** userId is null when the email matched no account. */
    record LoginFailed(UUID userId, String ip, String reason) implements AuthEvent { }

    record LoginSucceeded(UUID userId, String ip) implements AuthEvent { }

    record AccountLocked(UUID userId, String ip) implements AuthEvent { }

    record SessionRefreshed(UUID userId) implements AuthEvent { }

    /** A refresh token that was already used came back: possible theft, whole session family revoked. */
    record RefreshReuseDetected(UUID userId, UUID familyId) implements AuthEvent { }

    record LoggedOut(UUID userId) implements AuthEvent { }

    record PasswordChanged(UUID userId) implements AuthEvent { }
}
