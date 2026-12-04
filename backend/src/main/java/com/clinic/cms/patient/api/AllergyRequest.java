package com.clinic.cms.patient.api;

import com.clinic.cms.patient.domain.AllergySeverity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record AllergyRequest(
        @NotBlank @Size(max = 120) String substance,
        @Size(max = 200) String reaction,
        @NotNull AllergySeverity severity,
        LocalDate notedOn) {
}
