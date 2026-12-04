package com.clinic.cms.patient.domain;

import com.clinic.cms.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.UUID;
import lombok.Getter;

/** A short warning shown wherever the patient appears (for example "needs interpreter", "fall risk"). */
@Getter
@Entity
@Table(name = "patient_alerts")
public class PatientAlert extends AuditableEntity {

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AlertCategory category;

    @Column(nullable = false, length = 300)
    private String message;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    private long version;

    protected PatientAlert() {
        // for JPA
    }

    public PatientAlert(UUID patientId, AlertCategory category, String message, UUID actorId) {
        this.patientId = patientId;
        this.category = category;
        this.message = message.trim();
        this.createdBy = actorId;
        this.updatedBy = actorId;
    }

    public void update(String message, boolean active, UUID actorId) {
        this.message = message.trim();
        this.active = active;
        this.updatedBy = actorId;
    }
}
