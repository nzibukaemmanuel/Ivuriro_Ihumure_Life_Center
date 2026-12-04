package com.clinic.cms.audit.application;

import com.fasterxml.jackson.annotation.JsonRawValue;
import java.time.Instant;
import java.util.UUID;

/** One audit entry. {@code details} is already JSON text and is emitted as a JSON object. */
public record AuditLogView(UUID id, Instant occurredAt, UUID actorId, String action, String entityType,
                           UUID entityId, String ipAddress, @JsonRawValue String details) {
}
