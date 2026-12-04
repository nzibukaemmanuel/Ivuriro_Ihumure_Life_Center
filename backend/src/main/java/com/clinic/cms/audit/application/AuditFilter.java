package com.clinic.cms.audit.application;

import java.time.Instant;
import java.util.UUID;

/** Optional filters; null means "no filter". {@code from} is inclusive, {@code to} exclusive. */
public record AuditFilter(UUID actorId, String action, String entityType, UUID entityId,
                          Instant from, Instant to) {

    public static AuditFilter none() {
        return new AuditFilter(null, null, null, null, null, null);
    }
}
