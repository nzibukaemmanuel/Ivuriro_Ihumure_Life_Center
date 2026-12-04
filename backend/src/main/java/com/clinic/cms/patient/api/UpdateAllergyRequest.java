package com.clinic.cms.patient.api;

import com.clinic.cms.patient.domain.AllergySeverity;
import com.clinic.cms.patient.domain.AllergyStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The substance is not editable: a wrong one is marked ENTERED_IN_ERROR and the right one added. */
public record UpdateAllergyRequest(
        @NotNull Long version,
        @Size(max = 200) String reaction,
        @NotNull AllergySeverity severity,
        @NotNull AllergyStatus status) {
}
