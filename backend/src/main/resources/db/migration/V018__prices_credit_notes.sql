-- Default price list, automatic charges and credit notes. Every price below is a starting default in UGX:
-- the Accountant edits them on the Price list screen.

CREATE TABLE service_prices (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    kind       VARCHAR(20)  NOT NULL CHECK (kind IN ('CONSULTATION', 'LAB', 'MEDICINE')),
    ref_code   VARCHAR(20)  NOT NULL,
    label      VARCHAR(150) NOT NULL,
    unit_label VARCHAR(30),
    price_ugx  BIGINT       NOT NULL CHECK (price_ugx >= 0 AND price_ugx <= 100000000),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by UUID REFERENCES users (id),
    UNIQUE (kind, ref_code)
);

INSERT INTO service_prices (kind, ref_code, label, unit_label, price_ugx) VALUES
    ('CONSULTATION', 'GENERAL', 'Consultation', 'visit', 15000);

INSERT INTO service_prices (kind, ref_code, label, price_ugx)
SELECT 'LAB', t.code, t.name,
       CASE t.code WHEN 'MRDT' THEN 10000 WHEN 'MPS' THEN 8000 WHEN 'HB' THEN 8000 WHEN 'RBS' THEN 5000
                   WHEN 'FBS' THEN 5000 WHEN 'WBC' THEN 10000 WHEN 'PLT' THEN 10000 WHEN 'CREAT' THEN 15000
                   WHEN 'ALT' THEN 15000 WHEN 'HIV' THEN 5000 WHEN 'HBSAG' THEN 10000 WHEN 'RPR' THEN 8000
                   WHEN 'WIDAL' THEN 10000 WHEN 'UPT' THEN 5000 WHEN 'UA' THEN 5000 WHEN 'STOOL' THEN 5000
                   WHEN 'SPUTUM' THEN 10000 ELSE 10000 END
  FROM lab_tests t;

INSERT INTO service_prices (kind, ref_code, label, unit_label, price_ugx)
SELECT 'MEDICINE', d.code, d.name || coalesce(' ' || d.strength, '') || ' ' || d.form, d.unit,
       CASE d.code WHEN 'PARA500' THEN 100 WHEN 'IBU400' THEN 150 WHEN 'DICLO50' THEN 200 WHEN 'AMOX500' THEN 400
                   WHEN 'AMOXSUS' THEN 6000 WHEN 'ALU20120' THEN 1000 WHEN 'METRO400' THEN 200 WHEN 'CIPRO500' THEN 500
                   WHEN 'COTRI480' THEN 200 WHEN 'DOXY100' THEN 300 WHEN 'ALBEN400' THEN 1500 WHEN 'ORS' THEN 500
                   WHEN 'ZINC20' THEN 300 WHEN 'FOLIC5' THEN 100 WHEN 'FESO4' THEN 100 WHEN 'AMLO5' THEN 300
                   WHEN 'METF500' THEN 200 WHEN 'OMEP20' THEN 500 WHEN 'CETI10' THEN 200 WHEN 'SALB' THEN 15000
                   ELSE 500 END
  FROM drugs d;

INSERT INTO permissions (code, description) VALUES
    ('PRICE_READ',  'View the price list'),
    ('PRICE_WRITE', 'Change prices on the price list');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON
       (r.code = 'ACCOUNTANT'    AND p.code IN ('PRICE_READ', 'PRICE_WRITE'))
    OR (r.code = 'ADMINISTRATOR' AND p.code IN ('PRICE_READ'))
ON CONFLICT DO NOTHING;

-- A charge the system raised by itself says what raised it; the same thing can never be charged twice.
ALTER TABLE billing_entries ADD COLUMN source_ref VARCHAR(80);
ALTER TABLE billing_entries ADD CONSTRAINT ck_billing_source_only_charge
    CHECK (source_ref IS NULL OR entry_type = 'CHARGE');
CREATE UNIQUE INDEX uq_billing_source_ref ON billing_entries (source_ref) WHERE source_ref IS NOT NULL;

-- Reversing a charge gives a numbered credit note, the way a payment gives a receipt.
ALTER TABLE billing_entries ADD COLUMN credit_note_number VARCHAR(20);
CREATE SEQUENCE credit_note_number_seq START 1;

CREATE FUNCTION billing_credit_note_number() RETURNS trigger AS $$
BEGIN
    IF NEW.entry_type = 'CHARGE_REVERSAL' THEN
        NEW.credit_note_number := 'CN-' || lpad(nextval('credit_note_number_seq')::text, 6, '0');
    END IF;
    RETURN NEW;
END; $$ LANGUAGE plpgsql;

CREATE TRIGGER trg_billing_credit_note_number
    BEFORE INSERT ON billing_entries
    FOR EACH ROW EXECUTE FUNCTION billing_credit_note_number();

-- Reversals that already exist get their numbers in the order they were made. The ledger is append-only,
-- so the guard is lifted for this one backfill inside the migration.
ALTER TABLE billing_entries DISABLE TRIGGER trg_billing_entries_immutable;
UPDATE billing_entries b SET credit_note_number = 'CN-' || lpad(n.rn::text, 6, '0')
  FROM (SELECT id, nextval('credit_note_number_seq') AS rn
          FROM (SELECT id FROM billing_entries WHERE entry_type = 'CHARGE_REVERSAL' ORDER BY recorded_at, id) o) n
 WHERE b.id = n.id;
ALTER TABLE billing_entries ENABLE TRIGGER trg_billing_entries_immutable;

CREATE UNIQUE INDEX uq_billing_credit_note_number ON billing_entries (credit_note_number) WHERE credit_note_number IS NOT NULL;
ALTER TABLE billing_entries ADD CONSTRAINT ck_billing_credit_note_only_reversal
    CHECK (credit_note_number IS NULL OR entry_type = 'CHARGE_REVERSAL');
