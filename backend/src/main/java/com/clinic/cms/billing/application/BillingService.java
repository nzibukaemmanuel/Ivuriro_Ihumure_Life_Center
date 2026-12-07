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
import com.clinic.cms.clinical.application.VisitLookup;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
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
    private final VisitLookup visits;

    @Value("${clinic.name:IHUMURE LIFE CENTER}")
    private String clinicName;
    @Value("${clinic.address:}")
    private String clinicAddress;
    @Value("${clinic.phone:}")
    private String clinicPhone;

    @Transactional
    public EntryView addCharge(UUID actorId, UUID patientId, long amountUgx, String description, UUID visitId) {
        requireAmount(amountUgx);
        requireText("description", description);
        lockPatient(patientId);
        if (visitId != null) {
            var visit = visits.find(visitId).orElse(null);
            if (visit == null || !visit.patientId().equals(patientId)) {
                throw new FieldValidationException(List.of(new FieldViolation("visitId", "Choose one of this patient's visits")));
            }
            if (invoiceNumberOf(visitId) != null) {
                throw new BusinessRuleException("INVOICE_ISSUED",
                        "An invoice has already been issued for this visit, so no more charges can be added to it");
            }
        }
        BillingEntry saved = entries.saveAndFlush(BillingEntry.charge(patientId, visitId, amountUgx, description, actorId));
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

    /** Hands back money out of the patient's credit (what they paid beyond what they owe). Never more than the credit. */
    @Transactional
    public EntryView refund(UUID actorId, UUID patientId, long amountUgx, PaymentMethod method, String reference, String reason) {
        requireAmount(amountUgx);
        requireText("reason", reason);
        if (NEEDS_REFERENCE.contains(method) && (reference == null || reference.isBlank())) {
            throw new FieldValidationException(List.of(new FieldViolation("reference",
                    "Enter the transaction or slip number for a mobile money or bank refund")));
        }
        lockPatient(patientId);
        long credit = -balanceOf(patientId);
        if (credit <= 0) {
            throw new BusinessRuleException("NO_CREDIT", "This patient has no credit to refund");
        }
        if (amountUgx > credit) {
            throw new BusinessRuleException("REFUND_EXCEEDS_CREDIT",
                    "The patient only has UGX " + credit + " in credit. Refund that amount or less");
        }
        BillingEntry saved = entries.saveAndFlush(BillingEntry.refund(patientId, amountUgx, method, reference, reason, actorId));
        events.publishEvent(new BillingEvent.RefundRecorded(actorId, saved.getId(), patientId, amountUgx, method));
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
        if (original.getEntryType() == EntryType.REFUND) {
            throw new BusinessRuleException("CANNOT_REVERSE_A_REFUND",
                    "A refund cannot be undone. Record a payment if the money came back");
        }
        // Cancelling a charge that was already paid leaves the patient with credit; it can be refunded.
        BillingEntry saved = entries.saveAndFlush(BillingEntry.reversalOf(original, reason, actorId));
        events.publishEvent(new BillingEvent.Reversed(actorId, saved.getId(), entryId, original.getPatientId(),
                saved.getEntryType(), saved.getAmountUgx()));
        return toView(saved, false, Map.of());
    }

    /** The patient's visits, so a charge can be put on one; those already invoiced show their invoice number. */
    @Transactional
    public List<VisitOption> visitOptions(UUID patientId) {
        patients.find(patientId).orElseThrow(() -> new NotFoundException("Patient not found"));
        Map<UUID, String> numbers = new HashMap<>();
        jdbc.sql("select visit_id, invoice_number from invoices where patient_id = :id").param("id", patientId)
                .query((rs, n) -> {
                    numbers.put(rs.getObject("visit_id", UUID.class), rs.getString("invoice_number"));
                    return 1;
                }).list();
        return visits.forPatient(patientId).stream()
                .map(v -> new VisitOption(v.id(), v.arrivedAt(), v.completed(), numbers.get(v.id()))).toList();
    }

    /** The receipt for one payment. Works out the balance as it stood right after that payment. */
    @Transactional
    public ReceiptView receipt(UUID actorId, UUID entryId) {
        BillingEntry e = entries.findById(entryId).orElseThrow(() -> new NotFoundException("Entry not found"));
        if (e.getEntryType() != EntryType.PAYMENT) {
            throw new BusinessRuleException("NOT_A_PAYMENT", "Receipts are only printed for payments");
        }
        PatientBrief p = patients.find(e.getPatientId()).orElseThrow(() -> new NotFoundException("Patient not found"));
        long balanceAfter = jdbc.sql("""
                select coalesce(sum(case entry_type when 'CHARGE' then amount_ugx when 'CHARGE_REVERSAL' then -amount_ugx
                                                    when 'PAYMENT' then -amount_ugx when 'PAYMENT_REVERSAL' then amount_ugx when 'REFUND' then amount_ugx end), 0)
                  from billing_entries
                 where patient_id = :patient
                   and (recorded_at < :at or (recorded_at = :at and id <= :id))
                """).param("patient", e.getPatientId()).param("at", Timestamp.from(e.getRecordedAt())).param("id", e.getId())
                .query(Long.class).single();
        events.publishEvent(new BillingEvent.DocumentViewed(actorId, "RECEIPT", e.getId(), e.getPatientId()));
        return new ReceiptView(clinic(), e.getReceiptNumber(), e.getRecordedAt(), e.getAmountUgx(), e.getPaymentMethod().name(),
                e.getReference(), new AccountView.PatientRef(p.id(), p.patientNumber(), p.fullName(), p.archived()),
                staffName(e.getRecordedBy()), balanceAfter, entries.existsByReversesId(e.getId()));
    }

    /** Issues the visit's invoice, or returns the one already issued. Charges are frozen on the visit from then on. */
    @Transactional
    public InvoiceView issueInvoice(UUID actorId, UUID visitId) {
        var visit = visits.find(visitId).orElseThrow(() -> new NotFoundException("Visit not found"));
        lockPatient(visit.patientId());
        if (invoiceNumberOf(visitId) != null) {
            return invoiceFor(visitId);
        }
        long total = lines(visitId).stream().filter(l -> !l.reversed()).mapToLong(InvoiceView.Line::amountUgx).sum();
        if (total <= 0) {
            throw new BusinessRuleException("NOTHING_TO_INVOICE", "This visit has no charges to invoice");
        }
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                insert into invoices (id, invoice_number, patient_id, visit_id, total_ugx, issued_by)
                values (:id, 'INV-' || lpad(nextval('invoice_number_seq')::text, 6, '0'), :patient, :visit, :total, :by)
                """).param("id", id).param("patient", visit.patientId()).param("visit", visitId).param("total", total)
                .param("by", actorId).update();
        events.publishEvent(new BillingEvent.InvoiceIssued(actorId, id, visit.patientId(), visitId, total));
        return invoiceFor(visitId);
    }

    /** The invoice already issued for a visit. */
    @Transactional
    public InvoiceView invoice(UUID actorId, UUID visitId) {
        InvoiceView view = invoiceFor(visitId);
        events.publishEvent(new BillingEvent.DocumentViewed(actorId, "INVOICE", visitId, view.patient().id()));
        return view;
    }

    private InvoiceView invoiceFor(UUID visitId) {
        record Head(UUID patientId, String number, Instant issuedAt, UUID by, long total) { }
        Head h = jdbc.sql("select patient_id, invoice_number, issued_at, issued_by, total_ugx from invoices where visit_id = :v")
                .param("v", visitId)
                .query((rs, n) -> new Head(rs.getObject("patient_id", UUID.class), rs.getString("invoice_number"),
                        rs.getTimestamp("issued_at").toInstant(), rs.getObject("issued_by", UUID.class), rs.getLong("total_ugx")))
                .optional().orElseThrow(() -> new NotFoundException("No invoice has been issued for this visit"));
        PatientBrief p = patients.find(h.patientId()).orElseThrow(() -> new NotFoundException("Patient not found"));
        List<InvoiceView.Line> lines = lines(visitId);
        Instant visitDate = visits.forPatient(h.patientId()).stream().filter(v -> v.id().equals(visitId))
                .map(VisitLookup.VisitSummary::arrivedAt).findFirst().orElse(null);
        return new InvoiceView(clinic(), h.number(), h.issuedAt(), staffName(h.by()),
                new AccountView.PatientRef(p.id(), p.patientNumber(), p.fullName(), p.archived()), visitId, visitDate, lines,
                lines.stream().filter(l -> !l.reversed()).mapToLong(InvoiceView.Line::amountUgx).sum(), h.total());
    }

    private List<InvoiceView.Line> lines(UUID visitId) {
        return jdbc.sql("""
                select c.description, c.amount_ugx, c.recorded_at,
                       exists (select 1 from billing_entries r where r.reverses_id = c.id) as reversed
                  from billing_entries c where c.visit_id = :v and c.entry_type = 'CHARGE'
                 order by c.recorded_at, c.id
                """).param("v", visitId)
                .query((rs, n) -> new InvoiceView.Line(rs.getString("description"), rs.getLong("amount_ugx"),
                        rs.getBoolean("reversed"), rs.getTimestamp("recorded_at").toInstant()))
                .list();
    }

    /** The credit note for one reversed charge. */
    @Transactional
    public CreditNoteView creditNote(UUID actorId, UUID entryId) {
        BillingEntry e = entries.findById(entryId).orElseThrow(() -> new NotFoundException("Entry not found"));
        if (e.getEntryType() != EntryType.CHARGE_REVERSAL) {
            throw new BusinessRuleException("NOT_A_CREDIT_NOTE", "Credit notes are only printed for reversed charges");
        }
        BillingEntry charge = entries.findById(e.getReversesId()).orElseThrow();
        PatientBrief p = patients.find(e.getPatientId()).orElseThrow(() -> new NotFoundException("Patient not found"));
        events.publishEvent(new BillingEvent.DocumentViewed(actorId, "CREDIT_NOTE", e.getId(), e.getPatientId()));
        return new CreditNoteView(clinic(), e.getCreditNoteNumber(), e.getRecordedAt(), e.getAmountUgx(), e.getDescription(),
                charge.getDescription(), charge.getRecordedAt(),
                charge.getVisitId() == null ? null : invoiceNumberOf(charge.getVisitId()),
                new AccountView.PatientRef(p.id(), p.patientNumber(), p.fullName(), p.archived()), staffName(e.getRecordedBy()));
    }

    private String invoiceNumberOf(UUID visitId) {
        return jdbc.sql("select invoice_number from invoices where visit_id = :v").param("v", visitId)
                .query(String.class).optional().orElse(null);
    }

    private String staffName(UUID id) {
        return id == null ? null : staff.find(id).map(StaffMember::fullName).orElse(null);
    }

    private ClinicInfo clinic() {
        return new ClinicInfo(clinicName, clinicAddress, clinicPhone);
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
                       sum(case entry_type when 'PAYMENT' then amount_ugx when 'PAYMENT_REVERSAL' then -amount_ugx when 'REFUND' then -amount_ugx else 0 end) as paid,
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
                       coalesce(sum(case entry_type when 'PAYMENT' then amount_ugx when 'PAYMENT_REVERSAL' then -amount_ugx when 'REFUND' then -amount_ugx else 0 end), 0)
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
                reversed, e.getRecordedAt(), e.getRecordedBy() == null ? null : names.get(e.getRecordedBy()),
                e.getVisitId(), e.getReceiptNumber(), e.getCreditNoteNumber(), e.getSourceRef() != null);
    }
}
