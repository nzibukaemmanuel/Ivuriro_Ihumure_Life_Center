-- Phase 9: charges can belong to a visit, payments get a receipt number, and a visit's charges can be issued as a numbered invoice.

ALTER TABLE billing_entries ADD COLUMN visit_id UUID REFERENCES visits (id);
ALTER TABLE billing_entries ADD COLUMN receipt_number VARCHAR(20);

-- Only charges may point at a visit.
ALTER TABLE billing_entries ADD CONSTRAINT ck_billing_visit_only_charge
    CHECK (visit_id IS NULL OR entry_type = 'CHARGE');

CREATE INDEX idx_billing_visit ON billing_entries (visit_id) WHERE visit_id IS NOT NULL;

-- Receipt numbers count up and are never reused; a gap can only come from a rolled-back payment.
CREATE SEQUENCE receipt_number_seq START 1;

CREATE FUNCTION billing_receipt_number() RETURNS trigger AS $$
BEGIN
    IF NEW.entry_type = 'PAYMENT' THEN
        NEW.receipt_number := 'RCT-' || lpad(nextval('receipt_number_seq')::text, 6, '0');
    END IF;
    RETURN NEW;
END; $$ LANGUAGE plpgsql;

CREATE TRIGGER trg_billing_receipt_number
    BEFORE INSERT ON billing_entries
    FOR EACH ROW EXECUTE FUNCTION billing_receipt_number();

-- Payments that already exist get their numbers in the order they were taken. The ledger is append-only,
-- so the guard is lifted for this one backfill inside the migration.
ALTER TABLE billing_entries DISABLE TRIGGER trg_billing_entries_immutable;
UPDATE billing_entries b SET receipt_number = 'RCT-' || lpad(n.rn::text, 6, '0')
  FROM (SELECT id, nextval('receipt_number_seq') AS rn
          FROM (SELECT id FROM billing_entries WHERE entry_type = 'PAYMENT' ORDER BY recorded_at, id) o) n
 WHERE b.id = n.id;
ALTER TABLE billing_entries ENABLE TRIGGER trg_billing_entries_immutable;

CREATE UNIQUE INDEX uq_billing_receipt_number ON billing_entries (receipt_number) WHERE receipt_number IS NOT NULL;

ALTER TABLE billing_entries ADD CONSTRAINT ck_billing_receipt_only_payment
    CHECK (receipt_number IS NULL OR entry_type = 'PAYMENT');

-- One invoice per visit. Once issued it is frozen, and no more charges can be added to that visit.
CREATE SEQUENCE invoice_number_seq START 1;

CREATE TABLE invoices (
    id             UUID PRIMARY KEY,
    invoice_number VARCHAR(20) NOT NULL UNIQUE,
    patient_id     UUID NOT NULL REFERENCES patients (id),
    visit_id       UUID NOT NULL UNIQUE REFERENCES visits (id),
    total_ugx      BIGINT NOT NULL CHECK (total_ugx > 0),
    issued_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    issued_by      UUID REFERENCES users (id)
);

CREATE INDEX idx_invoices_patient ON invoices (patient_id);

CREATE FUNCTION invoices_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'invoices are frozen once issued';
END; $$ LANGUAGE plpgsql;

CREATE TRIGGER trg_invoices_immutable
    BEFORE UPDATE OR DELETE ON invoices
    FOR EACH ROW EXECUTE FUNCTION invoices_immutable();

CREATE TRIGGER trg_invoices_no_truncate
    BEFORE TRUNCATE ON invoices
    FOR EACH STATEMENT EXECUTE FUNCTION invoices_immutable();
