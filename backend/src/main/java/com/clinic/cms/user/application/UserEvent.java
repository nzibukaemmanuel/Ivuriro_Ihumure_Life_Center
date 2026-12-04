package com.clinic.cms.user.application;

import java.util.UUID;

/**
 * Administrative changes to accounts, published as Spring events. The auth module reacts to the
 * ones that must end sessions; the audit module (step 6) records all of them. Ids only, no PII.
 */
public sealed interface UserEvent {

    record Created(UUID actorId, UUID userId) implements UserEvent { }

    record Updated(UUID actorId, UUID userId) implements UserEvent { }

    record Deactivated(UUID actorId, UUID userId) implements UserEvent { }

    record Activated(UUID actorId, UUID userId) implements UserEvent { }

    record PasswordReset(UUID actorId, UUID userId) implements UserEvent { }
}
