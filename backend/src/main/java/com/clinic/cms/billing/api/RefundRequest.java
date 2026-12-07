package com.clinic.cms.billing.api;

import com.clinic.cms.billing.domain.PaymentMethod;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RefundRequest(@NotNull Long amountUgx, @NotNull PaymentMethod method, @Size(max = 60) String reference,
                            @NotBlank @Size(max = 200) String reason) {
}
