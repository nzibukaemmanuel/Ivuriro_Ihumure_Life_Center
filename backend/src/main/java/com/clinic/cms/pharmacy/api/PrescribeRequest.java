package com.clinic.cms.pharmacy.api;

import com.clinic.cms.pharmacy.application.PharmacyService.ItemInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public record PrescribeRequest(@Size(max = 300) String notes,
                               @NotEmpty(message = "Prescribe at least one medicine") @Size(max = 10) List<@Valid Item> items) {

    public record Item(@NotNull(message = "Choose a medicine") UUID drugId,
                       @NotBlank(message = "Enter the dose") @Size(max = 60) String dose,
                       @NotBlank(message = "Enter how often") @Size(max = 60) String frequency,
                       @NotNull(message = "Enter the number of days") Integer durationDays,
                       @NotNull(message = "Enter the quantity to dispense") Integer quantity,
                       @Size(max = 200) String instructions) { }

    List<ItemInput> inputs() {
        return items.stream()
                .map(i -> new ItemInput(i.drugId(), i.dose(), i.frequency(), i.durationDays(), i.quantity(), i.instructions()))
                .toList();
    }
}
