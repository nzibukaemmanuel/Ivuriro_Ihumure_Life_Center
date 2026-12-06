package com.clinic.cms.pharmacy.application;

import com.clinic.cms.clinical.application.VisitLookup;
import com.clinic.cms.clinical.application.VisitLookup.VisitBrief;
import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.BusinessRuleException;
import com.clinic.cms.common.error.FieldValidationException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.patient.application.PatientLookup;
import com.clinic.cms.patient.application.PatientLookup.PatientBrief;
import com.clinic.cms.patient.application.PatientSafetyService;
import com.clinic.cms.pharmacy.application.PharmacyViews.BatchView;
import com.clinic.cms.pharmacy.application.PharmacyViews.DrugRef;
import com.clinic.cms.pharmacy.application.PharmacyViews.DrugView;
import com.clinic.cms.pharmacy.application.PharmacyViews.ItemView;
import com.clinic.cms.pharmacy.application.PharmacyViews.PersonRef;
import com.clinic.cms.pharmacy.application.PharmacyViews.PrescriptionView;
import com.clinic.cms.pharmacy.application.PharmacyViews.UsedBatch;
import com.clinic.cms.pharmacy.infrastructure.PharmacyStore;
import com.clinic.cms.pharmacy.infrastructure.PharmacyStore.BatchRow;
import com.clinic.cms.pharmacy.infrastructure.PharmacyStore.DrugRow;
import com.clinic.cms.pharmacy.infrastructure.PharmacyStore.ItemRow;
import com.clinic.cms.pharmacy.infrastructure.PharmacyStore.RxRow;
import com.clinic.cms.pharmacy.infrastructure.PharmacyStore.UsedFor;
import com.clinic.cms.user.application.StaffDirectory;
import com.clinic.cms.user.application.StaffMember;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Medicines, stock and prescriptions. The visit's own doctor prescribes; the pharmacist dispenses item by item from the
 * batch that expires first, never from expired stock; stock only changes through the movement log.
 */
@Service
@RequiredArgsConstructor
public class PharmacyService {

    private static final ZoneId CLINIC_ZONE = ZoneId.of("Africa/Kampala");
    private static final int MAX_ITEMS = 10;
    private static final int MAX_BATCH_QUANTITY = 100_000;
    private static final String ITEMS = "items";

    private final PharmacyStore store;
    private final VisitLookup visits;
    private final PatientLookup patients;
    private final PatientSafetyService safety;
    private final StaffDirectory staff;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** What the doctor typed for one medicine. */
    public record ItemInput(UUID drugId, String dose, String frequency, Integer durationDays, Integer quantity, String instructions) { }

    // ---- stock ----

    @Transactional(readOnly = true)
    public List<DrugView> drugs() {
        return store.drugs(today()).stream().map(PharmacyService::drugView).toList();
    }

    @Transactional(readOnly = true)
    public List<BatchView> batches(UUID drugId) {
        DrugRow drug = store.drug(drugId, today()).orElseThrow(() -> new NotFoundException("Medicine not found"));
        LocalDate today = today();
        List<BatchRow> rows = store.batches(drug.id());
        Map<UUID, String> names = staffNames(rows.stream().map(BatchRow::receivedBy).collect(Collectors.toSet()));
        return rows.stream().map(b -> new BatchView(b.id(), b.batchNumber(), b.expiryDate(), b.quantityReceived(), b.quantityOnHand(),
                b.supplier(), b.receivedAt(), names.get(b.receivedBy()), b.expiryDate().isBefore(today))).toList();
    }

    @Transactional
    public BatchView receive(UUID actorId, UUID drugId, String batchNumber, LocalDate expiry, Integer quantity, String supplier) {
        DrugRow drug = store.drug(drugId, today()).orElseThrow(() -> new FieldValidationException(
                List.of(new FieldViolation("drugId", "Choose a medicine from the list"))));
        List<FieldViolation> problems = new ArrayList<>();
        String number = batchNumber == null ? "" : batchNumber.trim();
        if (number.isEmpty() || number.length() > 40) {
            problems.add(new FieldViolation("batchNumber", "Enter the batch number from the packaging"));
        }
        if (expiry == null || !expiry.isAfter(today())) {
            problems.add(new FieldViolation("expiryDate", "The expiry date must be in the future"));
        }
        if (quantity == null || quantity < 1 || quantity > MAX_BATCH_QUANTITY) {
            problems.add(new FieldViolation("quantity", "Quantity must be between 1 and " + MAX_BATCH_QUANTITY));
        }
        if (!problems.isEmpty()) {
            throw new FieldValidationException(problems);
        }
        store.lockDrug(drug.id());
        if (store.batchExists(drug.id(), number)) {
            throw new BusinessRuleException("BATCH_EXISTS", "Batch " + number + " of this medicine was already received. "
                    + "Use a stock adjustment to correct its quantity");
        }
        UUID id = store.insertBatch(drug.id(), number, expiry, quantity, blankToNull(supplier), actorId);
        store.movement(id, drug.id(), "RECEIPT", quantity, null, null, actorId);
        events.publishEvent(new PharmacyEvent.StockReceived(actorId, id, drug.code(), quantity));
        return batchView(store.batch(id).orElseThrow());
    }

    @Transactional
    public BatchView adjust(UUID actorId, UUID batchId, Integer delta, String reason) {
        BatchRow batch = store.batch(batchId).orElseThrow(() -> new NotFoundException("Batch not found"));
        List<FieldViolation> problems = new ArrayList<>();
        if (delta == null || delta == 0 || Math.abs(delta) > MAX_BATCH_QUANTITY) {
            problems.add(new FieldViolation("delta", "Enter how many to add (positive) or remove (negative)"));
        }
        if (reason == null || reason.isBlank()) {
            problems.add(new FieldViolation("reason", "Say why the stock is being adjusted, for example damaged or counted wrong"));
        }
        if (!problems.isEmpty()) {
            throw new FieldValidationException(problems);
        }
        store.lockDrug(batch.drugId());
        if (!store.adjust(batchId, delta)) {
            throw new BusinessRuleException("STOCK_BELOW_ZERO", "That would take the batch below zero");
        }
        store.movement(batchId, batch.drugId(), "ADJUSTMENT", delta, reason.trim(), null, actorId);
        String code = store.drug(batch.drugId(), today()).map(DrugRow::code).orElse("?");
        events.publishEvent(new PharmacyEvent.StockAdjusted(actorId, batchId, code, delta));
        return batchView(store.batch(batchId).orElseThrow());
    }

    // ---- prescriptions ----

    @Transactional
    public PrescriptionView prescribe(UUID actorId, UUID visitId, String notes, List<ItemInput> input) {
        VisitBrief visit = visits.find(visitId).orElseThrow(() -> new NotFoundException("Visit not found"));
        if (!visit.providerId().equals(actorId)) {
            throw new AccessDeniedException("Only the doctor this patient is with can write a prescription");
        }
        if (visit.completed()) {
            throw new BusinessRuleException("VISIT_COMPLETED", "This visit is finished. Prescriptions can no longer be added to it");
        }
        List<ItemInput> list = input == null ? List.of() : input;
        checkItems(list);
        UUID id = store.insertPrescription(visitId, visit.patientId(), actorId, blankToNull(notes));
        for (ItemInput i : list) {
            store.insertItem(id, i.drugId(), i.dose().trim(), i.frequency().trim(), i.durationDays(), i.quantity(), blankToNull(i.instructions()));
        }
        events.publishEvent(new PharmacyEvent.Prescribed(actorId, id, visitId, list.size()));
        PrescriptionView saved = views(List.of(store.prescription(id).orElseThrow())).get(0);
        return new PrescriptionView(saved.id(), saved.visitId(), saved.patient(), saved.prescribedBy(), saved.createdAt(), saved.notes(),
                saved.status(), saved.cancelReason(), saved.items(), allergyWarnings(visit.patientId(), saved.items()));
    }

    @Transactional
    public List<PrescriptionView> forVisit(UUID actorId, UUID visitId) {
        visits.find(visitId).orElseThrow(() -> new NotFoundException("Visit not found"));
        List<PrescriptionView> found = views(store.prescriptionsForVisit(visitId));
        events.publishEvent(new PharmacyEvent.VisitPrescriptionsViewed(actorId, visitId, found.size()));
        return found;
    }

    /** Prescriptions waiting to be dispensed (oldest first), or recently finished ones. */
    @Transactional
    public List<PrescriptionView> worklist(UUID actorId, boolean finished) {
        List<PrescriptionView> found = views(finished ? store.completed() : store.pending());
        events.publishEvent(new PharmacyEvent.WorklistViewed(actorId, found.size()));
        return found;
    }

    @Transactional
    public PrescriptionView cancel(UUID actorId, UUID prescriptionId, String reason) {
        RxRow rx = store.prescription(prescriptionId).orElseThrow(() -> new NotFoundException("Prescription not found"));
        if (!rx.prescribedBy().equals(actorId)) {
            throw new AccessDeniedException("Only the doctor who wrote this prescription can cancel it");
        }
        if (reason == null || reason.isBlank()) {
            throw new FieldValidationException(List.of(new FieldViolation("reason", "Say why the prescription is being cancelled")));
        }
        if ("CANCELLED".equals(rx.status())) {
            throw new BusinessRuleException("RX_CANCELLED", "This prescription is already cancelled");
        }
        if (store.items(List.of(rx.id())).stream().anyMatch(i -> "DISPENSED".equals(i.status()))) {
            throw new BusinessRuleException("RX_PARTLY_DISPENSED", "Some of this prescription has already been dispensed, so it cannot be cancelled");
        }
        store.cancel(rx.id(), reason.trim());
        events.publishEvent(new PharmacyEvent.PrescriptionCancelled(actorId, rx.id()));
        return views(List.of(store.prescription(rx.id()).orElseThrow())).get(0);
    }

    /** Dispenses one item from the batches expiring first. Nothing changes unless the whole quantity can be supplied. */
    @Transactional
    public PrescriptionView dispense(UUID actorId, UUID itemId) {
        ItemRow item = store.itemForUpdate(itemId).orElseThrow(() -> new NotFoundException("Prescription item not found"));
        RxRow rx = store.prescription(item.prescriptionId()).orElseThrow();
        if (!"ACTIVE".equals(rx.status())) {
            throw new BusinessRuleException("RX_CANCELLED", "This prescription was cancelled");
        }
        if (!"PENDING".equals(item.status())) {
            throw new BusinessRuleException("ITEM_NOT_PENDING", "This medicine has already been dispensed");
        }
        store.lockDrug(item.drugId());
        LocalDate today = today();
        DrugRow drug = store.drug(item.drugId(), today).orElseThrow();
        List<BatchRow> batches = store.usableBatches(item.drugId(), today);
        long available = batches.stream().mapToLong(BatchRow::quantityOnHand).sum();
        if (available < item.quantity()) {
            throw new BusinessRuleException("INSUFFICIENT_STOCK", "Only " + available + " " + drug.unit() + "(s) of " + label(drug)
                    + " in stock, and " + item.quantity() + " are needed. Expired stock is not counted");
        }
        int remaining = item.quantity();
        for (BatchRow b : batches) {
            if (remaining == 0) {
                break;
            }
            int take = Math.min(remaining, b.quantityOnHand());
            if (!store.take(b.id(), take)) {
                throw new BusinessRuleException("INSUFFICIENT_STOCK", "Stock changed while dispensing. Try again");
            }
            store.movement(b.id(), item.drugId(), "DISPENSE", -take, null, item.id(), actorId);
            remaining -= take;
        }
        store.markDispensed(item.id(), actorId);
        events.publishEvent(new PharmacyEvent.Dispensed(actorId, item.id(), rx.id(), rx.visitId(), drug.code(), item.quantity()));
        return views(List.of(store.prescription(rx.id()).orElseThrow())).get(0);
    }

    // ---- helpers ----

    private LocalDate today() {
        return LocalDate.now(clock.withZone(CLINIC_ZONE));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String label(DrugRow d) {
        return d.name() + (d.strength() == null ? "" : " " + d.strength());
    }

    private void checkItems(List<ItemInput> list) {
        List<FieldViolation> problems = new ArrayList<>();
        if (list.isEmpty() || list.size() > MAX_ITEMS) {
            problems.add(new FieldViolation(ITEMS, "Prescribe between 1 and " + MAX_ITEMS + " medicines"));
        }
        Set<UUID> seen = new HashSet<>();
        for (ItemInput i : list) {
            if (i.drugId() == null || store.drug(i.drugId(), today()).isEmpty()) {
                problems.add(new FieldViolation(ITEMS, "Choose each medicine from the list"));
            } else if (!seen.add(i.drugId())) {
                problems.add(new FieldViolation(ITEMS, "The same medicine is listed twice"));
            }
            if (i.dose() == null || i.dose().isBlank() || i.frequency() == null || i.frequency().isBlank()) {
                problems.add(new FieldViolation(ITEMS, "Every medicine needs a dose and how often to take it"));
            }
            if (i.durationDays() == null || i.durationDays() < 1 || i.durationDays() > 365) {
                problems.add(new FieldViolation(ITEMS, "Days must be between 1 and 365"));
            }
            if (i.quantity() == null || i.quantity() < 1 || i.quantity() > 10_000) {
                problems.add(new FieldViolation(ITEMS, "Quantity to dispense must be between 1 and 10000"));
            }
        }
        if (!problems.isEmpty()) {
            throw new FieldValidationException(problems.stream().distinct().toList());
        }
    }

    /** A medicine whose name contains, or is contained in, one of the patient's active allergens is flagged (not blocked). */
    private List<String> allergyWarnings(UUID patientId, List<ItemView> items) {
        List<String> active = safety.listAllergies(patientId).stream().filter(a -> "ACTIVE".equals(a.status()))
                .map(a -> a.substance().toLowerCase(Locale.ROOT)).toList();
        List<String> warnings = new ArrayList<>();
        for (ItemView i : items) {
            String drug = i.drug().name().toLowerCase(Locale.ROOT);
            for (String allergen : active) {
                if (drug.contains(allergen) || allergen.contains(drug)) {
                    warnings.add("The patient has a recorded allergy to " + allergen + ", and " + i.drug().name() + " was prescribed");
                }
            }
        }
        return warnings;
    }

    private Map<UUID, String> staffNames(Collection<UUID> ids) {
        Map<UUID, String> names = new HashMap<>();
        ids.stream().filter(java.util.Objects::nonNull).distinct()
                .forEach(id -> names.put(id, staff.find(id).map(StaffMember::fullName).orElse("Unknown")));
        return names;
    }

    private static DrugView drugView(DrugRow d) {
        return new DrugView(d.id(), d.code(), d.name(), d.form(), d.strength(), d.unit(), d.reorderLevel(), d.onHand(), d.expired(),
                d.nextExpiry(), d.onHand() <= d.reorderLevel());
    }

    private BatchView batchView(BatchRow b) {
        return new BatchView(b.id(), b.batchNumber(), b.expiryDate(), b.quantityReceived(), b.quantityOnHand(), b.supplier(),
                b.receivedAt(), staffNames(List.of(b.receivedBy())).get(b.receivedBy()), b.expiryDate().isBefore(today()));
    }

    private List<PrescriptionView> views(List<RxRow> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<UUID> rxIds = rows.stream().map(RxRow::id).toList();
        List<ItemRow> items = store.items(rxIds);
        Map<UUID, DrugRow> drugs = store.drugs(today()).stream().collect(Collectors.toMap(DrugRow::id, d -> d));
        Map<UUID, List<UsedBatch>> used = new HashMap<>();
        for (UsedFor u : store.usedFor(items.stream().map(ItemRow::id).toList())) {
            used.computeIfAbsent(u.itemId(), k -> new ArrayList<>())
                    .add(new UsedBatch(u.used().batchNumber(), u.used().expiryDate(), u.used().quantity()));
        }
        Map<UUID, PatientBrief> people = patients.findAll(rows.stream().map(RxRow::patientId).distinct().toList());
        Set<UUID> staffIds = new HashSet<>();
        rows.forEach(r -> staffIds.add(r.prescribedBy()));
        items.forEach(i -> staffIds.add(i.dispensedBy()));
        Map<UUID, String> names = staffNames(staffIds);

        Map<UUID, List<ItemRow>> byRx = items.stream().collect(Collectors.groupingBy(ItemRow::prescriptionId));
        return rows.stream().map(r -> {
            List<ItemRow> mine = byRx.getOrDefault(r.id(), List.of());
            PatientBrief p = people.get(r.patientId());
            List<ItemView> itemViews = mine.stream().map(i -> {
                DrugRow d = drugs.get(i.drugId());
                return new ItemView(i.id(), new DrugRef(d.id(), d.code(), d.name(), d.form(), d.strength(), d.unit()), i.dose(), i.frequency(),
                        i.durationDays(), i.quantity(), i.instructions(), i.status(), i.dispensedAt(),
                        i.dispensedBy() == null ? null : names.get(i.dispensedBy()), used.getOrDefault(i.id(), List.of()));
            }).toList();
            return new PrescriptionView(r.id(), r.visitId(),
                    new PersonRef(r.patientId(), p == null ? "" : p.patientNumber(), p == null ? "Unknown patient" : p.fullName()),
                    names.get(r.prescribedBy()), r.createdAt(), r.notes(), summary(r, mine), r.cancelReason(), itemViews, List.of());
        }).toList();
    }

    private static String summary(RxRow r, List<ItemRow> items) {
        if ("CANCELLED".equals(r.status())) {
            return "CANCELLED";
        }
        long dispensed = items.stream().filter(i -> "DISPENSED".equals(i.status())).count();
        if (dispensed == 0) {
            return "PENDING";
        }
        return dispensed == items.size() ? "DISPENSED" : "PARTIAL";
    }
}
