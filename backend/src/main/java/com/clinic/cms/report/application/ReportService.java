package com.clinic.cms.report.application;

import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.FieldValidationException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only management figures. This is the one place that reads across the other modules' tables, and only to
 * count and add up: it never returns a row about a person, and it changes nothing.
 */
@Service
@RequiredArgsConstructor
public class ReportService {

    private static final ZoneId CLINIC_ZONE = ZoneId.of("Africa/Kampala");
    private static final int MAX_DAYS = 366;

    private final JdbcClient jdbc;
    private final ApplicationEventPublisher events;

    @Transactional
    public ReportView summary(UUID actorId, LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new FieldValidationException(List.of(new FieldViolation(from == null ? "from" : "to", "This is required")));
        }
        if (to.isBefore(from)) {
            throw new FieldValidationException(List.of(new FieldViolation("to", "The end date cannot be before the start date")));
        }
        if (from.plusDays(MAX_DAYS).isBefore(to)) {
            throw new FieldValidationException(List.of(new FieldViolation("to", "A report can cover at most one year")));
        }
        Timestamp start = Timestamp.from(from.atStartOfDay(CLINIC_ZONE).toInstant());
        Timestamp end = Timestamp.from(to.plusDays(1).atStartOfDay(CLINIC_ZONE).toInstant());

        ReportView.Activity activity = new ReportView.Activity(
                number("select count(*) from patients where created_at >= :s and created_at < :e", start, end),
                number("select count(*) from visits where arrived_at >= :s and arrived_at < :e", start, end));

        ReportView.Appointments appointments = new ReportView.Appointments(
                number("select count(*) from appointments where starts_at >= :s and starts_at < :e", start, end),
                appointmentsWith("SCHEDULED", start, end), appointmentsWith("CHECKED_IN", start, end),
                appointmentsWith("COMPLETED", start, end), appointmentsWith("CANCELLED", start, end),
                appointmentsWith("NO_SHOW", start, end));

        ReportView.Lab lab = new ReportView.Lab(
                number("select count(*) from lab_orders where ordered_at >= :s and ordered_at < :e", start, end),
                number("select count(*) from lab_orders where verified_at >= :s and verified_at < :e", start, end),
                number("select count(*) from lab_orders where status = 'CANCELLED' and ordered_at >= :s and ordered_at < :e", start, end));

        ReportView.Pharmacy pharmacy = new ReportView.Pharmacy(
                number("select count(*) from prescriptions where created_at >= :s and created_at < :e", start, end),
                number("select count(*) from prescription_items where dispensed_at >= :s and dispensed_at < :e", start, end));

        long charged = number("""
                select coalesce(sum(case entry_type when 'CHARGE' then amount_ugx when 'CHARGE_REVERSAL' then -amount_ugx else 0 end), 0)
                  from billing_entries where recorded_at >= :s and recorded_at < :e""", start, end);
        long paid = number("""
                select coalesce(sum(case entry_type when 'PAYMENT' then amount_ugx when 'PAYMENT_REVERSAL' then -amount_ugx when 'REFUND' then -amount_ugx else 0 end), 0)
                  from billing_entries where recorded_at >= :s and recorded_at < :e""", start, end);
        ReportView.Money money = new ReportView.Money(charged, paid, paidBy("CASH", start, end),
                paidBy("MOBILE_MONEY", start, end), paidBy("BANK", start, end), outstanding());

        ReportView.Stock stock = new ReportView.Stock(lowStock(),
                batches("expiry_date >= current_date and expiry_date <= current_date + 30"), batches("expiry_date < current_date"));

        events.publishEvent(new ReportEvent.SummaryViewed(actorId, from, to));
        return new ReportView(from, to, activity, appointments, lab, pharmacy, money, stock, doctors(start, end));
    }

    /** Per clinician: visits they were the provider for, consultations they completed, tests ordered, prescriptions written. */
    private List<ReportView.Doctor> doctors(Timestamp s, Timestamp e) {
        return jdbc.sql("""
                select * from (
                  select u.id, u.full_name,
                    (select count(*) from visits v where v.provider_id = u.id and v.arrived_at >= :s and v.arrived_at < :e) as seen,
                    (select count(*) from consultations c where c.doctor_id = u.id and c.completed_at >= :s and c.completed_at < :e) as done,
                    (select count(*) from lab_orders l where l.ordered_by = u.id and l.ordered_at >= :s and l.ordered_at < :e) as labs,
                    (select count(*) from prescriptions p where p.prescribed_by = u.id and p.created_at >= :s and p.created_at < :e) as rx
                    from users u) t
                 where seen + done + labs + rx > 0
                 order by seen desc, done desc, full_name
                """).param("s", s).param("e", e)
                .query((rs, n) -> new ReportView.Doctor(rs.getObject("id", UUID.class), rs.getString("full_name"),
                        rs.getLong("seen"), rs.getLong("done"), rs.getLong("labs"), rs.getLong("rx")))
                .list();
    }

    private long number(String sql, Timestamp s, Timestamp e) {
        return jdbc.sql(sql).param("s", s).param("e", e).query(Long.class).single();
    }

    private long appointmentsWith(String status, Timestamp s, Timestamp e) {
        return jdbc.sql("select count(*) from appointments where status = :st and starts_at >= :s and starts_at < :e")
                .param("st", status).param("s", s).param("e", e).query(Long.class).single();
    }

    /** Payments by method in the range, leaving out any that were later reversed. */
    private long paidBy(String method, Timestamp s, Timestamp e) {
        return jdbc.sql("""
                select coalesce(sum(p.amount_ugx), 0) from billing_entries p
                 where p.entry_type = 'PAYMENT' and p.payment_method = :m and p.recorded_at >= :s and p.recorded_at < :e
                   and not exists (select 1 from billing_entries r where r.reverses_id = p.id)
                """).param("m", method).param("s", s).param("e", e).query(Long.class).single();
    }

    private long outstanding() {
        return jdbc.sql("""
                select coalesce(sum(case entry_type when 'CHARGE' then amount_ugx when 'CHARGE_REVERSAL' then -amount_ugx
                                                    when 'PAYMENT' then -amount_ugx when 'PAYMENT_REVERSAL' then amount_ugx when 'REFUND' then amount_ugx end), 0)
                  from billing_entries""").query(Long.class).single();
    }

    private long lowStock() {
        return jdbc.sql("""
                select count(*) from drugs d
                 where coalesce((select sum(b.quantity_on_hand) from stock_batches b
                                  where b.drug_id = d.id and b.expiry_date >= current_date), 0) <= d.reorder_level
                """).query(Long.class).single();
    }

    private long batches(String condition) {
        return jdbc.sql("select count(*) from stock_batches where quantity_on_hand > 0 and " + condition)
                .query(Long.class).single();
    }
}
