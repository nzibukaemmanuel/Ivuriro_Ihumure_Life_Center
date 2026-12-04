package com.clinic.cms.billing.application;

import com.clinic.cms.billing.domain.BillingEntry;
import com.clinic.cms.billing.domain.EntryType;
import com.clinic.cms.billing.domain.PaymentMethod;
import com.clinic.cms.billing.infrastructure.BillingEntryRepository;
import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.BusinessRuleException;
import com.clinic.cms.common.error.FieldValidationException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.patient.application.PatientLookup;
import com.clinic.cms.patient.application.PatientLookup.PatientBrief;
import com.clinic.cms.user.application.StaffDirectory;
import com.clinic.cms.user.application.StaffMember;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Charges, payments and what patients owe. The balance is always worked out from the ledger, never stored.
 * Every change locks the patient's row first, so two accountants working on the same account at the same
 * moment cannot both pass a balance check and overpay or double-reverse.
 */
@Service
@RequiredArgsConstructor
public class BillingService {

    /** Largest single amount accepted, in UGX: a typo such as an extra zero is caught instead of stored. */
    public static final long MAX_AMOUNT_UGX = 100_000_000L;

    private static final Set<PaymentMethod> NEEDS_REFERENCE = Set.of(PaymentMethod.MOBILE_MONEY, PaymentMethod.BANK);

    private final BillingEntryRepository entries;
    private final PatientLookup patients;
    private final StaffDirectory staff;
    private final JdbcClient jdbc;
    private final ApplicationEventPublisher events;

    @Transactional
    public EntryView addCharge(UUID actorId, UUID patientId, long amountUgx, String description) {
        requireAmount(amountUgx);
        requireText("description", description);
        lockPatient(patientId);
        BillingEntry saved = entries.saveAndFlush(BillingEntry.charge(patientId, amountUgx, description, actorId));
        events.publishEvent(new BillingEvent.ChargeAdded(actorId, saved.getId(), patientId, amountUgx));
        return toView(saved, false, Map.of());
    }

    @Transactional
    public EntryView recordPayment(UUID actorId, UUID patientId, long amountUgx, PaymentMethod method, String reference) {
        requireAmount(amountUgx);
        if (NEEDS_REFERENCE.contains(method) && (reference == null || reference.isBlank())) {
            throw new FieldValidationException(List.of(new FieldViolation("reference",
                    "Enter the transaction or slip number for a mobile money or bank payment")));
        }
        lockPatient(patientId);
        long owed = balanceOf(patientId);
        if (amountUgx > owed) {
            throw new BusinessRuleException("PAYMENT_EXCEEDS_BALANCE", owed == 0
                    ? "This patient owes nothing, so there is nothing to pay"
                    : "This is more than the patient owes (UGX " + owed + "). Record the exact amount");
        }
        BillingEntry saved = entries.saveAndFlush(BillingEntry.payment(patientId, amountUgx, method, reference, actorId));
        events.publishEvent(new BillingEvent.PaymentRecorded(actorId, saved.getId(), patientId, amountUgx, method));
        return toView(saved, false, Map.of());
    }

    /** Undoes a charge or a payment in full. The original stays in the history, marked as reversed. */
    @Transactional
    public EntryView reverse(UUID actorId, UUID entryId, String reason) {
        requireText("reason", reason);
        BillingEntry original = entries.findById(entryId).orElseThrow(() -> new NotFoundException("Entry not found"));
        lockPatient(original.getPatientId());
        if (original.getEntryType().isReversal()) {
            throw new BusinessRuleException("CANNOT_REVERSE_A_REVERSAL",
                    "A reversal cannot be undone. Record a new charge or payment instead");
        }
        if (entries.existsByReversesId(entryId)) {
            throw new BusinessRuleException("ALREADY_REVERSED", "This entry has already been reversed");
        }
        if (original.getEntryType() == EntryType.CHARGE && balanceOf(original.getPatientId()) - original.getAmountUgx() < 0) {
            throw new BusinessRuleException("REVERSAL_WOULD_CREDIT",
                    "Payments already cover more than would remain. Reverse the payment first");
        }
        BillingEntry saved = entries.saveAndFlush(BillingEntry.reversalOf(original, reason, actorId));
        events.publishEvent(new BillingEvent.Reversed(actorId, saved.getId(), entryId, original.getPatientId(),
                saved.getEntryType(), saved.getAmountUgx()));
        return toView(saved, false, Map.of());
    }

    @Transactional
    public AccountView account(UUID actorId, UUID patientId) {
        PatientBrief patient = patients.find(patientId).orElseThrow(() -> new NotFoundException("Patient not found"));
        List<BillingEntry> rows = entries.findTop200ByPatientIdOrderByRecordedAtDescIdDesc(patientId);
        Set<UUID> reversed = rows.stream().map(BillingEntry::getReversesId).filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, String> names = new HashMap<>();
        rows.stream().map(BillingEntry::getRecordedBy).filter(java.util.Objects::nonNull).distinct()
                .forEach(id -> staff.find(id).map(StaffMember::fullName).ifPresent(n -> names.put(id, n)));

        long[] totals = totals(patientId);
        events.publishEvent(new BillingEvent.AccountViewed(actorId, patientId));
        return new AccountView(new AccountView.PatientRef(patient.id(), patient.patientNumber(), patient.fullName(), patient.archived()),
                totals[0], totals[1], totals[0] - totals[1],
                rows.stream().map(e -> toView(e, reversed.contains(e.getId()), names)).toList(),
                rows.size() == 200);
    }

    @Transactional
    public DebtorsView debtors(UUID actorId, int page, int size) {
        int pageSize = Math.min(Math.max(size, 1), 100);
        int pageNo = Math.max(page, 0);

        String owing = """
                select patient_id,
                       sum(case entry_type when 'CHARGE' then amount_ugx when 'CHARGE_REVERSAL' then -amount_ugx else 0 end) as charged,
                       sum(case entry_type when 'PAYMENT' then amount_ugx when 'PAYMENT_REVERSAL' then -amount_ugx else 0 end) as paid,
                       min(recorded_at) filter (where entry_type = 'CHARGE') as oldest_charge,
                       max(recorded_at) filter (where entry_type = 'PAYMENT') as last_payment
                  from billing_entries group by patient_id
                """;
        long count = jdbc.sql("select count(*) from (" + owing + ") t where charged - paid > 0").query(Long.class).single();
        long totalOwed = jdbc.sql("select coalesce(sum(charged - paid), 0) from (" + owing + ") t where charged - paid > 0")
                .query(Long.class).single();

        record Row(UUID patientId, long charged, long paid, Instant oldest, Instant last) { }
        List<Row> rows = jdbc.sql("select * from (" + owing + ") t where charged - paid > 0 "
                        + "order by charged - paid desc, patient_id limit :size offset :offset")
                .param("size", pageSize).param("offset", (long) pageNo * pageSize)
                .query((rs, n) -> new Row(rs.getObject("patient_id", UUID.class), rs.getLong("charged"), rs.getLong("paid"),
                        instant(rs.getTimestamp("oldest_charge")), instant(rs.getTimestamp("last_payment"))))
                .list();

        Map<UUID, PatientBrief> names = patients.findAll(rows.stream().map(Row::patientId).toList());
        List<DebtorsView.Debtor> content = rows.stream().map(r -> {
            PatientBrief p = names.get(r.patientId());
            return new DebtorsView.Debtor(r.patientId(), p == null ? "" : p.patientNumber(), p == null ? "Unknown patient" : p.fullName(),
                    r.charged(), r.paid(), r.charged() - r.paid(), r.oldest(), r.last());
        }).toList();

        events.publishEvent(new BillingEvent.DebtorsListed(actorId, content.size()));
        int totalPages = (int) ((count + pageSize - 1) / pageSize);
        return new DebtorsView(content, pageNo, pageSize, count, totalPages, totalOwed);
    }

    // ---- helpers ----

    /** Serialises everything that changes this patient's account until the transaction ends (also proves the patient exists). */
    private void lockPatient(UUID patientId) {
        patients.find(patientId).orElseThrow(() -> new NotFoundException("Patient not found"));
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:id, 0))").param("id", patientId.toString())
                .query((rs, n) -> 1).list();
    }

    private long balanceOf(UUID patientId) {
        long[] t = totals(patientId);
        return t[0] - t[1];
    }

    /** {charged, paid}: reversals already taken off. */
    private long[] totals(UUID patientId) {
        return jdbc.sql("""
                select coalesce(sum(case entry_type when 'CHARGE' then amount_ugx when 'CHARGE_REVERSAL' then -amount_ugx else 0 end), 0),
                       coalesce(sum(case entry_type when 'PAYMENT' then amount_ugx when 'PAYMENT_REVERSAL' then -amount_ugx else 0 end), 0)
                  from billing_entries where patient_id = :id
                """).param("id", patientId)
                .query((rs, n) -> new long[] {rs.getLong(1), rs.getLong(2)}).single();
    }

    private static void requireAmount(long amountUgx) {
        if (amountUgx < 1 || amountUgx > MAX_AMOUNT_UGX) {
            throw new FieldValidationException(List.of(new FieldViolation("amountUgx",
                    "Amount must be between UGX 1 and UGX " + MAX_AMOUNT_UGX)));
        }
    }

    private static void requireText(String field, String value) {
        if (value == null || value.isBlank()) {
            throw new FieldValidationException(List.of(new FieldViolation(field, "This is required")));
        }
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private static EntryView toView(BillingEntry e, boolean reversed, Map<UUID, String> names) {
        return new EntryView(e.getId(), e.getEntryType().name(), e.getAmountUgx(), e.getDescription(),
                e.getPaymentMethod() == null ? null : e.getPaymentMethod().name(), e.getReference(), e.getReversesId(),
                reversed, e.getRecordedAt(), e.getRecordedBy() == null ? null : names.get(e.getRecordedBy()));
    }
}
