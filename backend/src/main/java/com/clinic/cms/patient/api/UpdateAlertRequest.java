package com.clinic.cms.patient.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateAlertRequest(
        @NotNull Long version,
        @NotBlank @Size(max = 300) String message,
        @NotNull Boolean active) {
}
