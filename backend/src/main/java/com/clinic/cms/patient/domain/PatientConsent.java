package com.clinic.cms.patient.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/** One recorded consent decision. Append-only: the database refuses updates and deletes. */
@Getter
@Entity
@Table(name = "patient_consents")
public class PatientConsent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Enumerated(EnumType.STRING)
    @Column(name = "consent_type", nullable = false, updatable = false, length = 30)
    private ConsentType consentType;

    @Column(nullable = false, updatable = false)
    private boolean granted;

    @Enumerated(EnumType.STRING)
    @Column(name = "given_by", nullable = false, updatable = false, length = 20)
    private ConsentGivenBy givenBy;

    @Column(updatable = false, length = 300)
    private String note;

    @Generated(event = EventType.INSERT)
    @Column(name = "recorded_at", nullable = false, insertable = false, updatable = false)
    private Instant recordedAt;

    @Column(name = "recorded_by", updatable = false)
    private UUID recordedBy;

    protected PatientConsent() {
        // for JPA
    }

    public PatientConsent(UUID patientId, ConsentType type, boolean granted, ConsentGivenBy givenBy,
                          String note, UUID actorId) {
        this.patientId = patientId;
        this.consentType = type;
        this.granted = granted;
        this.givenBy = givenBy;
        this.note = note == null || note.isBlank() ? null : note.trim();
        this.recordedBy = actorId;
    }
}
