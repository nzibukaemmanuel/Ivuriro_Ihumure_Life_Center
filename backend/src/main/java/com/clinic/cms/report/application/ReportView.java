package com.clinic.cms.report.application;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Counts and money totals for a date range (clinic time, both ends included). It holds no patient details:
 * only numbers, so reading it does not expose anyone's record.
 */
public record ReportView(LocalDate from, LocalDate to, Activity activity, Appointments appointments, Lab lab,
                         Pharmacy pharmacy, Money money, Stock stock, List<Doctor> doctors) {

    /** What one clinician did in the range. Only clinicians with some activity are listed, busiest first. */
    public record Doctor(UUID id, String name, long patientsSeen, long consultationsCompleted, long labTestsOrdered,
                         long prescriptionsWritten) { }

    public record Activity(long newPatients, long visits) { }

    public record Appointments(long total, long scheduled, long checkedIn, long completed, long cancelled, long noShow) { }

    public record Lab(long ordered, long verified, long cancelled) { }

    public record Pharmacy(long prescriptions, long itemsDispensed) { }

    /** {@code paidUgx} is net of reversed payments; the by-method figures count only payments that were never reversed. */
    public record Money(long chargedUgx, long paidUgx, long cashUgx, long mobileMoneyUgx, long bankUgx, long outstandingUgx) { }

    /** Stock position right now, not for the range: medicines at or below their reorder level, and batches near or past expiry. */
    public record Stock(long lowStock, long expiringWithin30Days, long expired) { }
}
