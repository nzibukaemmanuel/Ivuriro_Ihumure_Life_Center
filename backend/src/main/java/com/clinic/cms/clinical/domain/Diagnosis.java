package com.clinic.cms.clinical.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** One diagnosis on a note. The ICD-10 code is optional (a doctor may describe something that has no code yet). */
@Embeddable
public record Diagnosis(
        @Column(name = "icd10_code", length = 10) String icd10Code,
        @Column(name = "description", nullable = false, length = 200) String description,
        @Column(name = "is_primary", nullable = false) boolean primary) {
}
