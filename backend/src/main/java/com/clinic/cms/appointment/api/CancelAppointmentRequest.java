package com.clinic.cms.appointment.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The reason stays on the record, for example "Patient called to cancel". */
record CancelAppointmentRequest(@NotNull Long version, @NotBlank @Size(max = 300) String reason) {
}
