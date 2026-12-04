package com.clinic.cms.appointment.domain;

import com.clinic.cms.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

/**
 * One patient seeing one provider for one period. The database refuses overlapping appointments for the
 * same provider or the same patient, so double-booking cannot happen even when two people book at once.
 */
@Getter
@Entity
@Table(name = "appointments")
public class Appointment extends AuditableEntity {

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "provider_id", nullable = false)
    private UUID providerId;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private AppointmentSource source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private AppointmentStatus status = AppointmentStatus.SCHEDULED;

    @Column(length = 300)
    private String reason;

    @Column(name = "cancel_reason", length = 300)
    private String cancelReason;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    @Column(name = "checked_in_at")
    private Instant checkedInAt;

    @Column(name = "checked_in_by")
    private UUID checkedInBy;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    private long version;

    protected Appointment() {
        // for JPA
    }

    public Appointment(UUID patientId, UUID providerId, Instant startsAt, Instant endsAt, AppointmentSource source,
                       String reason, UUID actorId) {
        this.patientId = patientId;
        this.providerId = providerId;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.source = source;
        this.reason = reason == null || reason.isBlank() ? null : reason.trim();
        this.createdBy = actorId;
        this.updatedBy = actorId;
    }

    /** Frees the slot. The reason is validated by the service; the database refuses a cancellation without one. */
    public void cancel(String reason, UUID actorId) {
        this.status = AppointmentStatus.CANCELLED;
        this.cancelReason = reason == null || reason.isBlank() ? null : reason.trim();
        this.cancelledAt = Instant.now();
        this.cancelledBy = actorId;
        this.updatedBy = actorId;
    }

    /** Moves the appointment to another slot (possibly with another provider). The service has checked the slot is free. */
    public void reschedule(UUID newProviderId, Instant newStart, Instant newEnd, UUID actorId) {
        this.providerId = newProviderId;
        this.startsAt = newStart;
        this.endsAt = newEnd;
        this.updatedBy = actorId;
    }

    /** The patient did not come. Frees the slot like a cancellation, but keeps the record that they did not attend. */
    public void markNoShow(UUID actorId) {
        this.status = AppointmentStatus.NO_SHOW;
        this.updatedBy = actorId;
    }

    /** The consultation is finished. */
    public void complete(UUID actorId) {
        this.status = AppointmentStatus.COMPLETED;
        this.updatedBy = actorId;
    }

    /** The patient has arrived. The service has checked the appointment is for today. */
    public void checkIn(UUID actorId, Instant now) {
        this.status = AppointmentStatus.CHECKED_IN;
        this.checkedInAt = now;
        this.checkedInBy = actorId;
        this.updatedBy = actorId;
    }

    /** A walk-in is created already present: there was no booking, the patient is simply here. */
    public static Appointment walkIn(UUID patientId, UUID providerId, Instant start, Instant end, String reason,
                                     UUID actorId, Instant now) {
        Appointment a = new Appointment(patientId, providerId, start, end, AppointmentSource.WALK_IN, reason, actorId);
        a.checkIn(actorId, now);
        return a;
    }
}
