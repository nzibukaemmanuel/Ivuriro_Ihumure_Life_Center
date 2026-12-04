package com.clinic.cms.patient.domain;

import com.clinic.cms.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;

/** An allergy on a patient record. Never deleted: a wrong entry becomes ENTERED_IN_ERROR, a gone one RESOLVED. */
@Getter
@Entity
@Table(name = "patient_allergies")
public class PatientAllergy extends AuditableEntity {

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(nullable = false, length = 120)
    private String substance;

    @Column(length = 200)
    private String reaction;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AllergySeverity severity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AllergyStatus status = AllergyStatus.ACTIVE;

    @Column(name = "noted_on")
    private LocalDate notedOn;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    private long version;

    protected PatientAllergy() {
        // for JPA
    }

    public PatientAllergy(UUID patientId, String substance, String reaction, AllergySeverity severity,
                          LocalDate notedOn, UUID actorId) {
        this.patientId = patientId;
        this.substance = substance.trim();
        this.reaction = blankToNull(reaction);
        this.severity = severity;
        this.notedOn = notedOn;
        this.createdBy = actorId;
        this.updatedBy = actorId;
    }

    public void update(String reaction, AllergySeverity severity, AllergyStatus status, UUID actorId) {
        this.reaction = blankToNull(reaction);
        this.severity = severity;
        this.status = status;
        this.updatedBy = actorId;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
