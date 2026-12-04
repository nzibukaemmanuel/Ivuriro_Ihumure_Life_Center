package com.clinic.cms.clinical.domain;

import com.clinic.cms.common.error.BusinessRuleException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.generator.EventType;

/** One arrival of a patient at the clinic, from check-in to the end of the consultation. */
@Getter
@Entity
@Table(name = "visits")
public class Visit {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "provider_id", nullable = false, updatable = false)
    private UUID providerId;

    @Column(name = "appointment_id", nullable = false, updatable = false)
    private UUID appointmentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private VisitStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TriagePriority priority;

    @Column(name = "chief_complaint", length = 300)
    private String chiefComplaint;

    @Column(name = "arrived_at", nullable = false, updatable = false)
    private Instant arrivedAt;

    @Generated(event = EventType.INSERT)
    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", insertable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected Visit() {
        // for JPA
    }

    public Visit(UUID patientId, UUID providerId, UUID appointmentId, String chiefComplaint, Instant arrivedAt) {
        this.patientId = patientId;
        this.providerId = providerId;
        this.appointmentId = appointmentId;
        this.chiefComplaint = chiefComplaint;
        this.arrivedAt = arrivedAt;
        this.status = VisitStatus.WAITING;
        this.priority = TriagePriority.ROUTINE;
    }

    /** The doctor opens the consultation. Only a patient the nurse has assessed can be seen. */
    public void startConsultation() {
        if (status == VisitStatus.COMPLETED) {
            throw new BusinessRuleException("VISIT_COMPLETED", "This visit is finished");
        }
        if (status == VisitStatus.WAITING) {
            throw new BusinessRuleException("NOT_TRIAGED", "The nurse has not recorded this patient's vitals yet");
        }
        this.status = VisitStatus.IN_CONSULTATION;
    }

    public void finish() {
        this.status = VisitStatus.COMPLETED;
    }

    /** A nursing assessment was recorded: take its complaint and priority, and let the doctor see the patient. */
    public void assessed(TriagePriority newPriority, String complaint) {
        if (status == VisitStatus.COMPLETED) {
            throw new BusinessRuleException("VISIT_COMPLETED", "This visit is finished. Vitals can no longer be added");
        }
        this.priority = newPriority;
        this.chiefComplaint = complaint;
        if (status == VisitStatus.WAITING) {
            this.status = VisitStatus.READY_FOR_DOCTOR;
        }
    }
}
