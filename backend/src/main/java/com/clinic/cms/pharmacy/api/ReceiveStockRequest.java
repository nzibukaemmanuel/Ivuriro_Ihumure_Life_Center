package com.clinic.cms.pharmacy.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

public record ReceiveStockRequest(@NotNull(message = "Choose a medicine") UUID drugId,
                                  @NotBlank(message = "Enter the batch number") @Size(max = 40) String batchNumber,
                                  @NotNull(message = "Enter the expiry date") LocalDate expiryDate,
                                  @NotNull(message = "Enter the quantity received") Integer quantity,
                                  @Size(max = 100) String supplier) {
}
