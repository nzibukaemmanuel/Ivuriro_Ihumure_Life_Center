package com.clinic.cms.pharmacy.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What the pharmacy screens receive. */
public final class PharmacyViews {

    private PharmacyViews() {
    }

    /** {@code onHand} counts only stock that has not expired; {@code expired} is what is still on the shelf past its date. */
    public record DrugView(UUID id, String code, String name, String form, String strength, String unit, int reorderLevel,
                           long onHand, long expired, LocalDate nextExpiry, boolean low) { }

    public record BatchView(UUID id, String batchNumber, LocalDate expiryDate, int quantityReceived, int quantityOnHand,
                            String supplier, Instant receivedAt, String receivedBy, boolean expired) { }

    public record PersonRef(UUID id, String patientNumber, String fullName) { }

    public record DrugRef(UUID id, String code, String name, String form, String strength, String unit) { }

    public record UsedBatch(String batchNumber, LocalDate expiryDate, int quantity) { }

    public record ItemView(UUID id, DrugRef drug, String dose, String frequency, int durationDays, int quantity,
                           String instructions, String status, Instant dispensedAt, String dispensedBy, List<UsedBatch> batches) { }

    /** {@code status} is PENDING, PARTIAL, DISPENSED or CANCELLED. {@code allergyWarnings} is only filled when prescribing. */
    public record PrescriptionView(UUID id, UUID visitId, PersonRef patient, String prescribedBy, Instant createdAt, String notes,
                                   String status, String cancelReason, List<ItemView> items, List<String> allergyWarnings) { }
}
