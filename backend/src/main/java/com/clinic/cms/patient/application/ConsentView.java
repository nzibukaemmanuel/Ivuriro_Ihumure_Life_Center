package com.clinic.cms.patient.application;

import com.clinic.cms.patient.domain.PatientConsent;
import java.time.Instant;
import java.util.UUID;

/** One recorded decision in the history. */
public record ConsentView(UUID id, String consentType, boolean granted, String givenBy, String note,
                          Instant recordedAt, UUID recordedBy) {

    static ConsentView from(PatientConsent c) {
        return new ConsentView(c.getId(), c.getConsentType().name(), c.isGranted(), c.getGivenBy().name(),
                c.getNote(), c.getRecordedAt(), c.getRecordedBy());
    }
}
