package com.clinic.cms.audit.application;

import com.fasterxml.jackson.annotation.JsonRawValue;
import java.time.Instant;
import java.util.UUID;

/**
 * One audit entry. {@code details} is already JSON text and is emitted as a JSON object. {@code actorName} is the
 * staff member's current name, or null for system actions and for accounts that no longer exist.
 */
public record AuditLogView(UUID id, Instant occurredAt, UUID actorId, String actorName, String action, String entityType,
                           UUID entityId, String ipAddress, @JsonRawValue String details) {
}
