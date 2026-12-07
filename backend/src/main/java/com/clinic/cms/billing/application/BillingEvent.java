package com.clinic.cms.billing.application;

import com.clinic.cms.billing.domain.EntryType;
import com.clinic.cms.billing.domain.PaymentMethod;
import java.util.UUID;

/** Money events published for the audit module. Ids, amounts and codes only; never descriptions, references or names. */
public sealed interface BillingEvent {

    record ChargeAdded(UUID actorId, UUID entryId, UUID patientId, long amountUgx) implements BillingEvent { }

    record PaymentRecorded(UUID actorId, UUID entryId, UUID patientId, long amountUgx, PaymentMethod method)
            implements BillingEvent { }

    record RefundRecorded(UUID actorId, UUID entryId, UUID patientId, long amountUgx, PaymentMethod method)
            implements BillingEvent { }

    record Reversed(UUID actorId, UUID entryId, UUID originalId, UUID patientId, EntryType type, long amountUgx)
            implements BillingEvent { }

    /** A numbered invoice was issued for a visit. */
    record InvoiceIssued(UUID actorId, UUID invoiceId, UUID patientId, UUID visitId, long totalUgx) implements BillingEvent { }

    /** Someone opened a receipt or an invoice (they show a name and money, so the read is recorded). */
    record DocumentViewed(UUID actorId, String kind, UUID documentId, UUID patientId) implements BillingEvent { }

    /** Someone opened one patient's account (it shows a name and what they owe, so the read is recorded). */
    record AccountViewed(UUID actorId, UUID patientId) implements BillingEvent { }

    /** Someone opened the end-of-day cash-up for a date. How many payments, never who or how much. */
    record CashUpViewed(UUID actorId, String date, int paymentCount) implements BillingEvent { }

    /** A price on the price list was changed. */
    record PriceChanged(UUID actorId, UUID priceId, String kind, String refCode, long oldUgx, long newUgx) implements BillingEvent { }

    /** Someone listed who owes money. How many rows, never who. */
    record DebtorsListed(UUID actorId, int resultCount) implements BillingEvent { }
}
