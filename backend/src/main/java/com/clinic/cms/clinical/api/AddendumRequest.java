package com.clinic.cms.clinical.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AddendumRequest(@NotBlank(message = "Write the addendum") @Size(max = 2000) String text) {
}
