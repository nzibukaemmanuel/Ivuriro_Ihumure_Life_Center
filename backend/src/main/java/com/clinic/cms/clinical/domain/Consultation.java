package com.clinic.cms.clinical.domain;

import com.clinic.cms.common.error.BusinessRuleException;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.generator.EventType;

/** The doctor's note for a visit: a draft until completed, then frozen (the database refuses any change). */
@Getter
@Entity
@Table(name = "consultations")
public class Consultation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "visit_id", nullable = false, updatable = false)
    private UUID visitId;

    @Column(name = "doctor_id", nullable = false, updatable = false)
    private UUID doctorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ConsultationStatus status;

    @Column(columnDefinition = "text")
    private String history;

    @Column(columnDefinition = "text")
    private String examination;

    @Column(columnDefinition = "text")
    private String plan;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "consultation_diagnoses", joinColumns = @JoinColumn(name = "consultation_id"))
    @OrderColumn(name = "position")
    private List<Diagnosis> diagnoses = new ArrayList<>();

    @Generated(event = EventType.INSERT)
    @Column(name = "started_at", insertable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @UpdateTimestamp
    @Column(name = "updated_at", insertable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected Consultation() {
        // for JPA
    }

    public Consultation(UUID visitId, UUID doctorId) {
        this.visitId = visitId;
        this.doctorId = doctorId;
        this.status = ConsultationStatus.DRAFT;
    }

    public boolean isDraft() {
        return status == ConsultationStatus.DRAFT;
    }

    public void saveDraft(String history, String examination, String plan, List<Diagnosis> diagnoses) {
        requireDraft();
        this.history = history;
        this.examination = examination;
        this.plan = plan;
        this.diagnoses.clear();
        this.diagnoses.addAll(diagnoses);
    }

    public void complete(Instant now) {
        requireDraft();
        this.status = ConsultationStatus.COMPLETED;
        this.completedAt = now;
    }

    private void requireDraft() {
        if (!isDraft()) {
            throw new BusinessRuleException("CONSULTATION_COMPLETED",
                    "This note is complete and cannot be changed. Add an addendum instead");
        }
    }
}
