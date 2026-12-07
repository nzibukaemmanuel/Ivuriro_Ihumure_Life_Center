package com.clinic.cms.billing.domain;

/** What a ledger entry does to a patient's balance. */
public enum EntryType {
    CHARGE,
    PAYMENT,
    CHARGE_REVERSAL,
    PAYMENT_REVERSAL,
    /** Money handed back to the patient out of credit. It cannot be reversed. */
    REFUND;

    public boolean isReversal() {
        return this == CHARGE_REVERSAL || this == PAYMENT_REVERSAL;
    }

    /** The reversing type for an original entry, or null when the entry is itself a reversal. */
    public EntryType reversalType() {
        return switch (this) {
            case CHARGE -> CHARGE_REVERSAL;
            case PAYMENT -> PAYMENT_REVERSAL;
            default -> null;
        };
    }
}
