package com.clinic.cms.patient.api;

import com.clinic.cms.patient.domain.ConsentGivenBy;
import com.clinic.cms.patient.domain.ConsentType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** @param granted false records a refusal or a withdrawal; @param note required when someone else gives the consent */
public record ConsentRequest(
        @NotNull ConsentType consentType,
        @NotNull Boolean granted,
        @NotNull ConsentGivenBy givenBy,
        @Size(max = 300) String note) {
}
