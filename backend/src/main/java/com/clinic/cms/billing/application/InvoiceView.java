package com.clinic.cms.billing.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * An invoice for one visit. {@code issuedTotalUgx} is what was invoiced; {@code totalUgx} is what the lines add up
 * to now, which differs only if a charge was reversed after the invoice was issued.
 */
public record InvoiceView(ClinicInfo clinic, String invoiceNumber, Instant issuedAt, String issuedBy,
                          AccountView.PatientRef patient, UUID visitId, Instant visitDate, List<Line> lines,
                          long totalUgx, long issuedTotalUgx) {

    public record Line(String description, long amountUgx, boolean reversed, Instant recordedAt) { }
}
