package com.clinic.cms.billing.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * The amount is a whole number of Uganda shillings; its range is checked by the service so the message is plain.
 * {@code visitId} is optional: set it to put the charge on one of the patient's visits, and so on that visit's invoice.
 */
public record ChargeRequest(@NotBlank @Size(max = 200) String description, @NotNull Long amountUgx, UUID visitId) {
}
