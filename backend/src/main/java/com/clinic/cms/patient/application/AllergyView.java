package com.clinic.cms.patient.application;

import com.clinic.cms.patient.domain.PatientAllergy;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record AllergyView(UUID id, String substance, String reaction, String severity, String status,
                          LocalDate notedOn, Instant createdAt, long version) {

    static AllergyView from(PatientAllergy a) {
        return new AllergyView(a.getId(), a.getSubstance(), a.getReaction(), a.getSeverity().name(),
                a.getStatus().name(), a.getNotedOn(), a.getCreatedAt(), a.getVersion());
    }
}
