package com.clinic.cms.billing.domain;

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

/** One line of a patient's account. Append-only: the database refuses updates and deletes. */
@Getter
@Entity
@Table(name = "billing_entries")
public class BillingEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, updatable = false, length = 20)
    private com.clinic.cms.billing.domain.EntryType entryType;

    @Column(name = "amount_ugx", nullable = false, updatable = false)
    private long amountUgx;

    @Column(updatable = false, length = 200)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", updatable = false, length = 20)
    private PaymentMethod paymentMethod;

    @Column(updatable = false, length = 60)
    private String reference;

    @Column(name = "reverses_id", updatable = false)
    private UUID reversesId;

    @Generated(event = EventType.INSERT)
    @Column(name = "recorded_at", nullable = false, insertable = false, updatable = false)
    private Instant recordedAt;

    @Column(name = "recorded_by", updatable = false)
    private UUID recordedBy;

    /** Set on a charge that belongs to a visit. */
    @Column(name = "visit_id", updatable = false)
    private UUID visitId;

    /** Given by the database to every payment, in order, and never reused. */
    @Generated(event = EventType.INSERT)
    @Column(name = "receipt_number", insertable = false, updatable = false, length = 20)
    private String receiptNumber;

    /** Set when the system raised this charge itself (a consultation, lab test or medicine); never repeated. */
    @Column(name = "source_ref", updatable = false, length = 80)
    private String sourceRef;

    /** Given by the database to every charge reversal, in order, and never reused. */
    @Generated(event = EventType.INSERT)
    @Column(name = "credit_note_number", insertable = false, updatable = false, length = 20)
    private String creditNoteNumber;

    protected BillingEntry() {
        // for JPA
    }

    private BillingEntry(UUID patientId, com.clinic.cms.billing.domain.EntryType type, long amountUgx, String description,
                         PaymentMethod method, String reference, UUID reversesId, UUID actorId) {
        this.patientId = patientId;
        this.entryType = type;
        this.amountUgx = amountUgx;
        this.description = description;
        this.paymentMethod = method;
        this.reference = reference;
        this.reversesId = reversesId;
        this.recordedBy = actorId;
    }

    public static BillingEntry charge(UUID patientId, long amountUgx, String description, UUID actorId) {
        return charge(patientId, null, amountUgx, description, actorId);
    }

    public static BillingEntry charge(UUID patientId, UUID visitId, long amountUgx, String description, UUID actorId) {
        BillingEntry e = new BillingEntry(patientId, EntryType.CHARGE, amountUgx, description.trim(), null, null, null, actorId);
        e.visitId = visitId;
        return e;
    }

    /** A charge raised by the system from the price list, not by a person. {@code sourceRef} makes it happen only once. */
    public static BillingEntry automaticCharge(UUID patientId, UUID visitId, long amountUgx, String description, String sourceRef) {
        BillingEntry e = charge(patientId, visitId, amountUgx, description, null);
        e.sourceRef = sourceRef;
        return e;
    }

    public static BillingEntry payment(UUID patientId, long amountUgx, PaymentMethod method, String reference, UUID actorId) {
        String ref = reference == null || reference.isBlank() ? null : reference.trim();
        return new BillingEntry(patientId, EntryType.PAYMENT, amountUgx, null, method, ref, null, actorId);
    }

    /** Money handed back to the patient out of credit; {@code reason} says why. */
    public static BillingEntry refund(UUID patientId, long amountUgx, PaymentMethod method, String reference, String reason, UUID actorId) {
        String ref = reference == null || reference.isBlank() ? null : reference.trim();
        return new BillingEntry(patientId, EntryType.REFUND, amountUgx, reason.trim(), method, ref, null, actorId);
    }

    /** Undoes {@code original} in full: same patient, same amount, opposite effect, with the reason kept. */
    public static BillingEntry reversalOf(BillingEntry original, String reason, UUID actorId) {
        return new BillingEntry(original.patientId, original.entryType.reversalType(), original.amountUgx,
                reason.trim(), null, null, original.id, actorId);
    }
}
