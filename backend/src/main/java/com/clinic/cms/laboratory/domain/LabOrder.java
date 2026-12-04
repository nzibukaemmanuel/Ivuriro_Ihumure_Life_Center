package com.clinic.cms.laboratory.domain;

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

/**
 * One test ordered for a visit. It moves ORDERED, COLLECTED, RESULTED, VERIFIED, or ends CANCELLED. A result can be
 * corrected until it is verified; after that, and once cancelled, the database refuses any change.
 */
@Getter
@Entity
@Table(name = "lab_orders")
public class LabOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "visit_id", nullable = false, updatable = false)
    private UUID visitId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "test_id", nullable = false, updatable = false)
    private UUID testId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    private LabPriority priority;

    @Column(name = "clinical_note", updatable = false, length = 300)
    private String clinicalNote;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private LabOrderStatus status;

    @Column(name = "ordered_by", nullable = false, updatable = false)
    private UUID orderedBy;

    @Generated(event = EventType.INSERT)
    @Column(name = "ordered_at", insertable = false, updatable = false)
    private Instant orderedAt;

    @Column(name = "collected_at")
    private Instant collectedAt;

    @Column(name = "collected_by")
    private UUID collectedBy;

    @Column(name = "result_value", length = 200)
    private String resultValue;

    @Column(name = "result_flag", length = 10)
    private String resultFlag;

    @Column(name = "result_comment", length = 500)
    private String resultComment;

    @Column(name = "resulted_at")
    private Instant resultedAt;

    @Column(name = "resulted_by")
    private UUID resultedBy;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "verified_by")
    private UUID verifiedBy;

    @Column(name = "cancel_reason", length = 300)
    private String cancelReason;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    @UpdateTimestamp
    @Column(name = "updated_at", insertable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected LabOrder() {
        // for JPA
    }

    public LabOrder(UUID visitId, UUID patientId, UUID testId, LabPriority priority, String clinicalNote, UUID orderedBy) {
        this.visitId = visitId;
        this.patientId = patientId;
        this.testId = testId;
        this.priority = priority;
        this.clinicalNote = clinicalNote;
        this.orderedBy = orderedBy;
        this.status = LabOrderStatus.ORDERED;
    }

    public void collect(UUID actorId, Instant now) {
        if (status != LabOrderStatus.ORDERED) {
            throw new BusinessRuleException("LAB_NOT_ORDERED", "This specimen is already " + describe() + "");
        }
        this.status = LabOrderStatus.COLLECTED;
        this.collectedAt = now;
        this.collectedBy = actorId;
    }

    /** Enter, or correct before verification, the result. */
    public void recordResult(String value, String flag, String comment, UUID actorId, Instant now) {
        if (status == LabOrderStatus.ORDERED) {
            throw new BusinessRuleException("SPECIMEN_NOT_COLLECTED", "Record that the specimen was collected before entering a result");
        }
        if (status != LabOrderStatus.COLLECTED && status != LabOrderStatus.RESULTED) {
            throw new BusinessRuleException("LAB_FINAL", "This order is " + describe() + " and can no longer take a result");
        }
        this.status = LabOrderStatus.RESULTED;
        this.resultValue = value;
        this.resultFlag = flag;
        this.resultComment = comment;
        this.resultedAt = now;
        this.resultedBy = actorId;
    }

    public void verify(UUID actorId, Instant now) {
        if (status != LabOrderStatus.RESULTED) {
            throw new BusinessRuleException("LAB_NOT_RESULTED", status == LabOrderStatus.VERIFIED
                    ? "This result is already verified" : "There is no result to verify yet");
        }
        this.status = LabOrderStatus.VERIFIED;
        this.verifiedAt = now;
        this.verifiedBy = actorId;
    }

    /** Only before a result exists: once a result has been entered the order is part of the record. */
    public void cancel(String reason, UUID actorId, Instant now) {
        if (status != LabOrderStatus.ORDERED && status != LabOrderStatus.COLLECTED) {
            throw new BusinessRuleException("LAB_CANNOT_CANCEL", "This order is " + describe() + " and cannot be cancelled");
        }
        this.status = LabOrderStatus.CANCELLED;
        this.cancelReason = reason;
        this.cancelledAt = now;
        this.cancelledBy = actorId;
    }

    private String describe() {
        return switch (status) {
            case ORDERED -> "waiting for the specimen";
            case COLLECTED -> "collected";
            case RESULTED -> "resulted";
            case VERIFIED -> "verified";
            case CANCELLED -> "cancelled";
        };
    }
}
