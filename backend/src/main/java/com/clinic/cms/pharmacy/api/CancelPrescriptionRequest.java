package com.clinic.cms.pharmacy.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CancelPrescriptionRequest(@NotBlank(message = "Say why the prescription is being cancelled") @Size(max = 300) String reason) {
}
