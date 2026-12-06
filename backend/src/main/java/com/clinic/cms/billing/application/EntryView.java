package com.clinic.cms.billing.application;

import java.time.Instant;
import java.util.UUID;

/**
 * One ledger line as shown to staff. {@code reversed} is true when a later entry undoes this one;
 * {@code reversesId} is set on the reversing entry itself.
 */
public record EntryView(UUID id, String type, long amountUgx, String description, String paymentMethod,
                        String reference, UUID reversesId, boolean reversed, Instant recordedAt, String recordedBy,
                        UUID visitId, String receiptNumber, String creditNoteNumber, boolean automatic) { }
