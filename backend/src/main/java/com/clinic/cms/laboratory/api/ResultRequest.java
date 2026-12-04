package com.clinic.cms.laboratory.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** {@code abnormal} only matters for tests with a written result; numeric results are flagged against the normal range. */
public record ResultRequest(@NotNull(message = "Send the version you are changing") Long version,
                            @NotBlank(message = "Enter the result") @Size(max = 200) String value,
                            Boolean abnormal,
                            @Size(max = 500, message = "Keep the comment under 500 characters") String comment) {
}
