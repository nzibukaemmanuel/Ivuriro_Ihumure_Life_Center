package com.clinic.cms.billing.application;

import java.time.Instant;
import java.util.UUID;

/**
 * A receipt for one payment, ready to print. It is built from the ledger every time, so printing it again later gives
 * the same figures. {@code voided} is true when the payment was reversed, and the printout then says so.
 */
public record ReceiptView(ClinicInfo clinic, String receiptNumber, Instant paidAt, long amountUgx, String method,
                          String reference, AccountView.PatientRef patient, String receivedBy, long balanceAfterUgx,
                          boolean voided) {
}
