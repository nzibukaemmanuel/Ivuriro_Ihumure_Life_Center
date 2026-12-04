package com.clinic.cms.billing.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** People who owe money, largest debt first, with the clinic's total outstanding across all of them. */
public record DebtorsView(List<Debtor> content, int page, int size, long totalElements, int totalPages, long totalOwedUgx) {

    public record Debtor(UUID patientId, String patientNumber, String fullName, long chargedUgx, long paidUgx,
                         long balanceUgx, Instant oldestChargeAt, Instant lastPaymentAt) { }
}
