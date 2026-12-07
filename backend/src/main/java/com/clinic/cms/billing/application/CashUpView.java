package com.clinic.cms.billing.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Money taken on one clinic day. The totals leave out payments that were later reversed (shown separately as
 * {@code reversedUgx}), and have refunds taken off ({@code refundedUgx} shows how much), so they match the cash actually in hand.
 */
public record CashUpView(LocalDate date, long cashUgx, long mobileMoneyUgx, long bankUgx, long totalUgx, int paymentCount,
                         long reversedUgx, long refundedUgx, List<Taker> takers, List<Payment> payments) {

    /** What one person took that day. {@code name} is null for a payment with no recorded taker. */
    public record Taker(UUID id, String name, long cashUgx, long mobileMoneyUgx, long bankUgx, long totalUgx, int paymentCount) { }

    public record Payment(String receiptNumber, Instant paidAt, String patientNumber, String patientName, String method,
                          String reference, long amountUgx, String receivedBy, boolean reversed) { }
}
