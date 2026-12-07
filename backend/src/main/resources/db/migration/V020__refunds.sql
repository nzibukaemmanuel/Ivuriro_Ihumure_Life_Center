-- Refunds. When a charge is cancelled after it was paid, the patient is left with credit (the balance goes
-- below zero). A REFUND entry records money handed back out of that credit; it raises the balance towards zero.
ALTER TABLE billing_entries DROP CONSTRAINT chk_billing_type;
ALTER TABLE billing_entries ADD CONSTRAINT chk_billing_type
    CHECK (entry_type IN ('CHARGE', 'PAYMENT', 'CHARGE_REVERSAL', 'PAYMENT_REVERSAL', 'REFUND'));
ALTER TABLE billing_entries ADD CONSTRAINT chk_billing_refund CHECK (entry_type <> 'REFUND'
    OR (payment_method IN ('CASH', 'MOBILE_MONEY', 'BANK') AND description IS NOT NULL AND reverses_id IS NULL));
