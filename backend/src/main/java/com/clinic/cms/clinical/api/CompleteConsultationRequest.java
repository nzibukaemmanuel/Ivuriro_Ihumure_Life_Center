package com.clinic.cms.clinical.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** feeUgx is what the doctor charges this patient for the visit; leave it out to use the price list, 0 for no charge. */
public record CompleteConsultationRequest(
        @NotNull(message = "Send the version you are completing") Long version,
        @Min(value = 0, message = "The fee cannot be negative")
        @Max(value = 100_000_000, message = "The fee is too large") Long feeUgx) {
}
