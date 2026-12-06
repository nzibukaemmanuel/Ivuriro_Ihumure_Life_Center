package com.clinic.cms.billing.application;

import java.time.Instant;

/** A credit note for one reversed charge, ready to print. It is built from the ledger every time. */
public record CreditNoteView(ClinicInfo clinic, String creditNoteNumber, Instant issuedAt, long amountUgx, String reason,
                             String chargeDescription, Instant chargeRecordedAt, String invoiceNumber,
                             AccountView.PatientRef patient, String issuedBy) { }
