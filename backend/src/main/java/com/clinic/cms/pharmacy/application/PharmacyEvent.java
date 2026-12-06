package com.clinic.cms.pharmacy.application;

import java.util.UUID;

/** Pharmacy activity, published for the audit module. Ids, drug codes and quantities only: never dosing instructions or notes. */
public sealed interface PharmacyEvent {

    record Prescribed(UUID actorId, UUID prescriptionId, UUID visitId, int itemCount) implements PharmacyEvent { }

    record PrescriptionCancelled(UUID actorId, UUID prescriptionId) implements PharmacyEvent { }

    record Dispensed(UUID actorId, UUID itemId, UUID prescriptionId, UUID visitId, String drugCode,
                    int quantity) implements PharmacyEvent { }

    record StockReceived(UUID actorId, UUID batchId, String drugCode, int quantity) implements PharmacyEvent { }

    record StockAdjusted(UUID actorId, UUID batchId, String drugCode, int delta) implements PharmacyEvent { }

    record VisitPrescriptionsViewed(UUID actorId, UUID visitId, int resultCount) implements PharmacyEvent { }

    record WorklistViewed(UUID actorId, int resultCount) implements PharmacyEvent { }
}
