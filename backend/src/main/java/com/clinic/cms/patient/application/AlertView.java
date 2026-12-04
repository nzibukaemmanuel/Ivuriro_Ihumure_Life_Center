package com.clinic.cms.patient.application;

import com.clinic.cms.patient.domain.PatientAlert;
import java.time.Instant;
import java.util.UUID;

public record AlertView(UUID id, String category, String message, boolean active, Instant createdAt, long version) {

    static AlertView from(PatientAlert a) {
        return new AlertView(a.getId(), a.getCategory().name(), a.getMessage(), a.isActive(), a.getCreatedAt(),
                a.getVersion());
    }
}
