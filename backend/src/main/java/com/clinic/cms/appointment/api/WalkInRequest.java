package com.clinic.cms.appointment.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

record WalkInRequest(@NotNull UUID patientId, @NotNull UUID providerId, @Size(max = 300) String reason) {
}
