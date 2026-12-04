package com.clinic.cms.pharmacy.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AdjustStockRequest(@NotNull(message = "Enter how many to add or remove") Integer delta,
                                 @NotBlank(message = "Say why the stock is being adjusted") @Size(max = 200) String reason) {
}
