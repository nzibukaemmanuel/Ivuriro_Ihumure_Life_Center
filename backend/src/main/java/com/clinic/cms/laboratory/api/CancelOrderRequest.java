package com.clinic.cms.laboratory.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CancelOrderRequest(@NotNull(message = "Send the version you are changing") Long version,
                                 @NotBlank(message = "Say why the test is being cancelled") @Size(max = 300) String reason) {
}
