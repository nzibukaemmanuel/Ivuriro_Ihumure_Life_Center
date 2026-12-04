package com.clinic.cms.appointment.api;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;

/** @param version the version the editor last saw; @param providerId null keeps the current provider */
record RescheduleRequest(@NotNull Long version, UUID providerId, @NotNull Instant startsAt) {
}
