-- V012: pharmacy and inventory. Drugs are reference data. Stock is held in batches with an expiry date and is only
-- ever changed through the append-only stock_movements log; a batch can never go below zero (the database refuses).
-- Doctors write prescriptions, the pharmacist dispenses item by item, oldest expiry first (FEFO), and expired stock
-- is never dispensed. A dispensed item can never change. Billing is not automatic.

CREATE TABLE drugs (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code          VARCHAR(20)  NOT NULL UNIQUE,
    name          VARCHAR(100) NOT NULL,
    form          VARCHAR(30)  NOT NULL,
    strength      VARCHAR(40),
    unit          VARCHAR(20)  NOT NULL,
    reorder_level INTEGER      NOT NULL DEFAULT 0,
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT chk_drug_reorder CHECK (reorder_level >= 0)
);

INSERT INTO drugs (code, name, form, strength, unit, reorder_level) VALUES
    ('PARA500',  'Paracetamol',                    'Tablet',     '500 mg',        'tablet',  200),
    ('IBU400',   'Ibuprofen',                      'Tablet',     '400 mg',        'tablet',  100),
    ('DICLO50',  'Diclofenac',                     'Tablet',     '50 mg',         'tablet',  100),
    ('AMOX500',  'Amoxicillin',                    'Capsule',    '500 mg',        'capsule', 200),
    ('AMOXSUS',  'Amoxicillin',                    'Suspension', '125 mg/5 ml',   'bottle',  20),
    ('ALU20120', 'Artemether-lumefantrine',        'Tablet',     '20/120 mg',     'tablet',  300),
    ('METRO400', 'Metronidazole',                  'Tablet',     '400 mg',        'tablet',  150),
    ('CIPRO500', 'Ciprofloxacin',                  'Tablet',     '500 mg',        'tablet',  100),
    ('COTRI480', 'Co-trimoxazole',                 'Tablet',     '480 mg',        'tablet',  200),
    ('DOXY100',  'Doxycycline',                    'Capsule',    '100 mg',        'capsule', 100),
    ('ALBEN400', 'Albendazole',                    'Tablet',     '400 mg',        'tablet',  60),
    ('ORS',      'Oral rehydration salts',         'Sachet',     NULL,            'sachet',  100),
    ('ZINC20',   'Zinc sulphate',                  'Tablet',     '20 mg',         'tablet',  200),
    ('FOLIC5',   'Folic acid',                     'Tablet',     '5 mg',          'tablet',  200),
    ('FESO4',    'Ferrous sulphate',               'Tablet',     '200 mg',        'tablet',  200),
    ('AMLO5',    'Amlodipine',                     'Tablet',     '5 mg',          'tablet',  100),
    ('METF500',  'Metformin',                      'Tablet',     '500 mg',        'tablet',  200),
    ('OMEP20',   'Omeprazole',                     'Capsule',    '20 mg',         'capsule', 100),
    ('CETI10',   'Cetirizine',                     'Tablet',     '10 mg',         'tablet',  100),
    ('SALB',     'Salbutamol inhaler',             'Inhaler',    '100 mcg/dose',  'inhaler', 10);

CREATE TABLE stock_batches (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    drug_id           UUID         NOT NULL REFERENCES drugs (id),
    batch_number      VARCHAR(40)  NOT NULL,
    expiry_date       DATE         NOT NULL,
    quantity_received INTEGER      NOT NULL,
    quantity_on_hand  INTEGER      NOT NULL,
    supplier          VARCHAR(100),
    received_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    received_by       UUID         NOT NULL REFERENCES users (id),
    CONSTRAINT uq_batch UNIQUE (drug_id, batch_number),
    CONSTRAINT chk_batch_received CHECK (quantity_received > 0),
    CONSTRAINT chk_batch_on_hand CHECK (quantity_on_hand >= 0)
);
CREATE INDEX idx_batches_fefo ON stock_batches (drug_id, expiry_date, id) WHERE quantity_on_hand > 0;

CREATE TABLE prescriptions (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    visit_id      UUID         NOT NULL REFERENCES visits (id),
    patient_id    UUID         NOT NULL REFERENCES patients (id),
    prescribed_by UUID         NOT NULL REFERENCES users (id),
    notes         VARCHAR(300),
    status        VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE',
    cancel_reason VARCHAR(300),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_rx_status CHECK (status IN ('ACTIVE', 'CANCELLED')),
    CONSTRAINT chk_rx_cancel CHECK ((status = 'CANCELLED') = (cancel_reason IS NOT NULL))
);
CREATE INDEX idx_rx_visit ON prescriptions (visit_id, created_at);
CREATE INDEX idx_rx_status ON prescriptions (status, created_at);

CREATE TABLE prescription_items (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    prescription_id UUID         NOT NULL REFERENCES prescriptions (id),
    drug_id         UUID         NOT NULL REFERENCES drugs (id),
    dose            VARCHAR(60)  NOT NULL,
    frequency       VARCHAR(60)  NOT NULL,
    duration_days   INTEGER      NOT NULL,
    quantity        INTEGER      NOT NULL,
    instructions    VARCHAR(200),
    status          VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    dispensed_at    TIMESTAMPTZ,
    dispensed_by    UUID REFERENCES users (id),
    CONSTRAINT chk_item_status CHECK (status IN ('PENDING', 'DISPENSED', 'CANCELLED')),
    CONSTRAINT chk_item_quantity CHECK (quantity BETWEEN 1 AND 10000),
    CONSTRAINT chk_item_duration CHECK (duration_days BETWEEN 1 AND 365),
    CONSTRAINT chk_item_dispensed CHECK ((status = 'DISPENSED') = (dispensed_at IS NOT NULL))
);
CREATE INDEX idx_rx_items_rx ON prescription_items (prescription_id);

CREATE TABLE stock_movements (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    batch_id             UUID         NOT NULL REFERENCES stock_batches (id),
    drug_id              UUID         NOT NULL REFERENCES drugs (id),
    movement_type        VARCHAR(12)  NOT NULL,
    quantity             INTEGER      NOT NULL,
    reason               VARCHAR(200),
    prescription_item_id UUID REFERENCES prescription_items (id),
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by           UUID         NOT NULL REFERENCES users (id),
    CONSTRAINT chk_movement_type CHECK (movement_type IN ('RECEIPT', 'DISPENSE', 'ADJUSTMENT')),
    CONSTRAINT chk_movement_quantity CHECK (quantity <> 0),
    CONSTRAINT chk_movement_adjust_reason CHECK (movement_type <> 'ADJUSTMENT' OR reason IS NOT NULL)
);
CREATE INDEX idx_movements_batch ON stock_movements (batch_id, created_at);

-- The movement log is append-only.
CREATE FUNCTION stock_movements_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'stock_movements is append-only';
END; $$ LANGUAGE plpgsql;

CREATE TRIGGER trg_stock_movements_immutable
    BEFORE UPDATE OR DELETE ON stock_movements
    FOR EACH ROW EXECUTE FUNCTION stock_movements_immutable();

CREATE TRIGGER trg_stock_movements_no_truncate
    BEFORE TRUNCATE ON stock_movements
    FOR EACH STATEMENT EXECUTE FUNCTION stock_movements_immutable();

-- A dispensed or cancelled item is final, and prescriptions and their items are never deleted.
CREATE FUNCTION prescription_items_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'prescription items are never deleted';
    END IF;
    IF OLD.status IN ('DISPENSED', 'CANCELLED') THEN
        RAISE EXCEPTION 'a % prescription item cannot be changed', lower(OLD.status);
    END IF;
    RETURN NEW;
END; $$ LANGUAGE plpgsql;

CREATE TRIGGER trg_prescription_items_guard
    BEFORE UPDATE OR DELETE ON prescription_items
    FOR EACH ROW EXECUTE FUNCTION prescription_items_guard();

CREATE FUNCTION prescriptions_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'prescriptions are never deleted';
    END IF;
    IF OLD.status = 'CANCELLED' THEN
        RAISE EXCEPTION 'a cancelled prescription cannot be changed';
    END IF;
    RETURN NEW;
END; $$ LANGUAGE plpgsql;

CREATE TRIGGER trg_prescriptions_guard
    BEFORE UPDATE OR DELETE ON prescriptions
    FOR EACH ROW EXECUTE FUNCTION prescriptions_guard();

INSERT INTO roles (code, name, description) VALUES
    ('PHARMACIST', 'Pharmacist', 'Dispenses prescriptions and manages medicine stock');

INSERT INTO permissions (code, description) VALUES
    ('PHARMACY_READ',     'See medicines, stock levels and prescriptions'),
    ('RX_WRITE',          'Write and cancel prescriptions'),
    ('PHARMACY_DISPENSE', 'Dispense prescribed medicines'),
    ('PHARMACY_STOCK',    'Receive stock and adjust or write off batches');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON
       (r.code = 'DOCTOR'     AND p.code IN ('PHARMACY_READ', 'RX_WRITE'))
    OR (r.code = 'NURSE'      AND p.code IN ('PHARMACY_READ'))
    OR (r.code = 'PHARMACIST' AND p.code IN ('PHARMACY_READ', 'PHARMACY_DISPENSE', 'PHARMACY_STOCK'));
