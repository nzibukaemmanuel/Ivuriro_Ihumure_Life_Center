package com.clinic.cms.patient.api;

import com.clinic.cms.patient.domain.AlertCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AlertRequest(
        @NotNull AlertCategory category,
        @NotBlank @Size(max = 300) String message) {
}
