-- V008: billing by manual record-keeping (no payment gateway, no insurance claims), and the Accountant role.
-- One append-only ledger per clinic. A patient's balance is never stored: it is always worked out from the
-- entries, so it cannot drift from them. A mistake is corrected with a reversing entry, never by editing history.
CREATE TABLE billing_entries (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    patient_id     UUID         NOT NULL REFERENCES patients (id),
    entry_type     VARCHAR(20)  NOT NULL,
    amount_ugx     BIGINT       NOT NULL,
    description    VARCHAR(200),               -- what a charge is for; why an entry is reversed
    payment_method VARCHAR(20),
    reference      VARCHAR(60),                -- mobile money transaction id, bank slip number, receipt number
    reverses_id    UUID REFERENCES billing_entries (id),
    recorded_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    recorded_by    UUID,
    CONSTRAINT chk_billing_type   CHECK (entry_type IN ('CHARGE', 'PAYMENT', 'CHARGE_REVERSAL', 'PAYMENT_REVERSAL')),
    CONSTRAINT chk_billing_amount CHECK (amount_ugx > 0),
    CONSTRAINT chk_billing_charge CHECK (entry_type <> 'CHARGE'
        OR (description IS NOT NULL AND payment_method IS NULL AND reverses_id IS NULL)),
    CONSTRAINT chk_billing_payment CHECK (entry_type <> 'PAYMENT'
        OR (payment_method IN ('CASH', 'MOBILE_MONEY', 'BANK') AND reverses_id IS NULL)),
    CONSTRAINT chk_billing_reversal CHECK (entry_type NOT IN ('CHARGE_REVERSAL', 'PAYMENT_REVERSAL')
        OR (reverses_id IS NOT NULL AND description IS NOT NULL))
);
CREATE INDEX idx_billing_patient ON billing_entries (patient_id, recorded_at DESC);
-- An entry can be reversed once, even if two accountants try at the same moment.
CREATE UNIQUE INDEX uq_billing_one_reversal ON billing_entries (reverses_id) WHERE reverses_id IS NOT NULL;

CREATE FUNCTION billing_entries_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'billing_entries is append-only';
END; $$ LANGUAGE plpgsql;

CREATE TRIGGER trg_billing_entries_immutable
    BEFORE UPDATE OR DELETE ON billing_entries
    FOR EACH ROW EXECUTE FUNCTION billing_entries_immutable();

CREATE TRIGGER trg_billing_entries_no_truncate
    BEFORE TRUNCATE ON billing_entries
    FOR EACH STATEMENT EXECUTE FUNCTION billing_entries_immutable();

-- The accountant is in charge of money: only that role records charges, payments and reversals.
-- Administrators can see accounts and the debtors list for oversight but cannot change them.
INSERT INTO roles (code, name, description) VALUES
    ('ACCOUNTANT', 'Accountant', 'Records charges and payments and manages what patients owe');

INSERT INTO permissions (code, description) VALUES
    ('BILLING_READ',  'View patient accounts and the list of people who owe money'),
    ('BILLING_WRITE', 'Record charges and payments, and reverse a wrong entry');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON
       (r.code = 'ACCOUNTANT'    AND p.code IN ('BILLING_READ', 'BILLING_WRITE', 'PATIENT_READ'))
    OR (r.code = 'ADMINISTRATOR' AND p.code IN ('BILLING_READ'));
