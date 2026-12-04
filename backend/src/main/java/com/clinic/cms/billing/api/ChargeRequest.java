package com.clinic.cms.billing.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The amount is a whole number of Uganda shillings; its range is checked by the service so the message is plain. */
public record ChargeRequest(@NotBlank @Size(max = 200) String description, @NotNull Long amountUgx) {
}
