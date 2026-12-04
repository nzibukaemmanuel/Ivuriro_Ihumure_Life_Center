package com.clinic.cms.billing.api;

import com.clinic.cms.billing.domain.PaymentMethod;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PaymentRequest(@NotNull Long amountUgx, @NotNull PaymentMethod method, @Size(max = 60) String reference) {
}
