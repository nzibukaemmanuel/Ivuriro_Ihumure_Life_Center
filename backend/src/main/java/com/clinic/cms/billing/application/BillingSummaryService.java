package com.clinic.cms.billing.application;

import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.FieldValidationException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.patient.application.PatientLookup;
import com.clinic.cms.patient.application.PatientLookup.PatientBrief;
import com.clinic.cms.user.application.StaffDirectory;
import com.clinic.cms.user.application.StaffMember;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The end-of-day cash-up and the patient statement: read-only views built from the ledger. */
@Service
@RequiredArgsConstructor
public class BillingSummaryService {

    private static final ZoneId CLINIC_ZONE = ZoneId.of("Africa/Kampala");
    private static final int STATEMENT_LIMIT = 1000;

    private final JdbcClient jdbc;
    private final PatientLookup patients;
    private final StaffDirectory staff;
    private final ApplicationEventPublisher events;

    @Value("${clinic.name:IHUMURE LIFE CENTER}")
    private String clinicName;
    @Value("${clinic.address:}")
    private String clinicAddress;
    @Value("${clinic.phone:}")
    private String clinicPhone;

    private record Row(String receipt, Instant at, UUID patientId, String method, String reference, long amount, UUID by, boolean reversed) { }

    @Transactional
    public CashUpView cashUp(UUID actorId, LocalDate date) {
        if (date == null) {
            throw new FieldValidationException(List.of(new FieldViolation("date", "This is required")));
        }
        Timestamp start = Timestamp.from(date.atStartOfDay(CLINIC_ZONE).toInstant());
        Timestamp end = Timestamp.from(date.plusDays(1).atStartOfDay(CLINIC_ZONE).toInstant());
        List<Row> rows = jdbc.sql("""
                select p.receipt_number, p.recorded_at, p.patient_id, p.payment_method, p.reference, p.amount_ugx, p.recorded_by,
                       exists (select 1 from billing_entries r where r.reverses_id = p.id) as reversed
                  from billing_entries p
                 where p.entry_type = 'PAYMENT' and p.recorded_at >= :s and p.recorded_at < :e
                 order by p.recorded_at, p.id
                """).param("s", start).param("e", end)
                .query((rs, n) -> new Row(rs.getString("receipt_number"), rs.getTimestamp("recorded_at").toInstant(),
                        rs.getObject("patient_id", UUID.class), rs.getString("payment_method"), rs.getString("reference"),
                        rs.getLong("amount_ugx"), rs.getObject("recorded_by", UUID.class), rs.getBoolean("reversed")))
                .list();

        Map<UUID, PatientBrief> people = patients.findAll(rows.stream().map(Row::patientId).distinct().toList());
        Map<UUID, String> names = new HashMap<>();
        rows.stream().map(Row::by).filter(java.util.Objects::nonNull).distinct()
                .forEach(id -> names.put(id, staff.find(id).map(StaffMember::fullName).orElse("Unknown")));

        long[] totals = new long[3];
        long reversed = 0;
        int count = 0;
        Map<UUID, long[]> byTaker = new LinkedHashMap<>();
        List<CashUpView.Payment> payments = new ArrayList<>();
        for (Row r : rows) {
            PatientBrief p = people.get(r.patientId());
            payments.add(new CashUpView.Payment(r.receipt(), r.at(), p == null ? "" : p.patientNumber(),
                    p == null ? "Unknown patient" : p.fullName(), r.method(), r.reference(), r.amount(),
                    r.by() == null ? null : names.get(r.by()), r.reversed()));
            if (r.reversed()) {
                reversed += r.amount();
                continue;
            }
            int slot = "CASH".equals(r.method()) ? 0 : "MOBILE_MONEY".equals(r.method()) ? 1 : 2;
            totals[slot] += r.amount();
            count++;
            long[] t = byTaker.computeIfAbsent(r.by() == null ? new UUID(0, 0) : r.by(), k -> new long[4]);
            t[slot] += r.amount();
            t[3]++;
        }
        long refunded = 0;
        List<Row> refunds = jdbc.sql("""
                select payment_method, amount_ugx, recorded_by from billing_entries
                 where entry_type = 'REFUND' and recorded_at >= :s and recorded_at < :e
                """).param("s", start).param("e", end)
                .query((rs, n) -> new Row(null, null, null, rs.getString("payment_method"), null, rs.getLong("amount_ugx"),
                        rs.getObject("recorded_by", UUID.class), false)).list();
        for (Row r : refunds) {
            int slot = "CASH".equals(r.method()) ? 0 : "MOBILE_MONEY".equals(r.method()) ? 1 : 2;
            totals[slot] -= r.amount();
            refunded += r.amount();
            long[] t = byTaker.computeIfAbsent(r.by() == null ? new UUID(0, 0) : r.by(), k -> new long[4]);
            t[slot] -= r.amount();
            if (r.by() != null && !names.containsKey(r.by())) {
                names.put(r.by(), staff.find(r.by()).map(StaffMember::fullName).orElse("Unknown"));
            }
        }
        List<CashUpView.Taker> takers = byTaker.entrySet().stream().map(e -> {
            long[] t = e.getValue();
            boolean none = e.getKey().equals(new UUID(0, 0));
            return new CashUpView.Taker(none ? null : e.getKey(), none ? null : names.get(e.getKey()), t[0], t[1], t[2],
                    t[0] + t[1] + t[2], (int) t[3]);
        }).sorted((a, b) -> Long.compare(b.totalUgx(), a.totalUgx())).toList();

        events.publishEvent(new BillingEvent.CashUpViewed(actorId, date.toString(), payments.size()));
        return new CashUpView(date, totals[0], totals[1], totals[2], totals[0] + totals[1] + totals[2], count, reversed, refunded,
                takers, payments);
    }

    @Transactional
    public StatementView statement(UUID actorId, UUID patientId) {
        PatientBrief p = patients.find(patientId).orElseThrow(() -> new NotFoundException("Patient not found"));
        List<StatementView.Line> all = jdbc.sql("""
                select recorded_at, entry_type, description, payment_method, reference, receipt_number, credit_note_number, amount_ugx,
                       sum(case entry_type when 'CHARGE' then amount_ugx when 'CHARGE_REVERSAL' then -amount_ugx
                                           when 'PAYMENT' then -amount_ugx when 'PAYMENT_REVERSAL' then amount_ugx when 'REFUND' then amount_ugx end)
                           over (order by recorded_at, id) as balance
                  from billing_entries where patient_id = :id order by recorded_at, id
                """).param("id", patientId)
                .query((rs, n) -> {
                    String type = rs.getString("entry_type");
                    long amount = rs.getLong("amount_ugx");
                    boolean raises = type.equals("CHARGE") || type.equals("PAYMENT_REVERSAL") || type.equals("REFUND");
                    String number = rs.getString("receipt_number") != null ? rs.getString("receipt_number") : rs.getString("credit_note_number");
                    String detail = rs.getString("description");
                    if (rs.getString("payment_method") != null) {
                        detail = (detail == null ? "" : detail + " ") + rs.getString("payment_method").replace('_', ' ').toLowerCase()
                                + (rs.getString("reference") == null ? "" : " " + rs.getString("reference"));
                    }
                    return new StatementView.Line(rs.getTimestamp("recorded_at").toInstant(), kind(type), detail, number,
                            raises ? amount : 0, raises ? 0 : amount, rs.getLong("balance"));
                }).list();
        boolean truncated = all.size() > STATEMENT_LIMIT;
        List<StatementView.Line> lines = truncated ? all.subList(all.size() - STATEMENT_LIMIT, all.size()) : all;
        long[] t = jdbc.sql("""
                select coalesce(sum(case entry_type when 'CHARGE' then amount_ugx when 'CHARGE_REVERSAL' then -amount_ugx else 0 end), 0),
                       coalesce(sum(case entry_type when 'PAYMENT' then amount_ugx when 'PAYMENT_REVERSAL' then -amount_ugx when 'REFUND' then -amount_ugx else 0 end), 0)
                  from billing_entries where patient_id = :id
                """).param("id", patientId).query((rs, n) -> new long[] {rs.getLong(1), rs.getLong(2)}).single();
        events.publishEvent(new BillingEvent.DocumentViewed(actorId, "STATEMENT", patientId, patientId));
        return new StatementView(new ClinicInfo(clinicName, clinicAddress, clinicPhone),
                new AccountView.PatientRef(p.id(), p.patientNumber(), p.fullName(), p.archived()), Instant.now(),
                t[0], t[1], t[0] - t[1], lines, truncated);
    }

    private static String kind(String type) {
        return switch (type) {
            case "CHARGE" -> "Charge";
            case "PAYMENT" -> "Payment";
            case "CHARGE_REVERSAL" -> "Charge cancelled";
            case "REFUND" -> "Refund";
            default -> "Payment cancelled";
        };
    }
}
