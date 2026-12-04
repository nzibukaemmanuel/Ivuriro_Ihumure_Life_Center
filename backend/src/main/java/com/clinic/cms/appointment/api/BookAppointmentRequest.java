package com.clinic.cms.appointment.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

record BookAppointmentRequest(@NotNull UUID patientId, @NotNull UUID providerId, @NotNull Instant startsAt,
                              @Size(max = 300) String reason) {
}
