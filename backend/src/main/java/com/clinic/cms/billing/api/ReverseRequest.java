package com.clinic.cms.billing.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ReverseRequest(@NotBlank @Size(max = 200) String reason) {
}
