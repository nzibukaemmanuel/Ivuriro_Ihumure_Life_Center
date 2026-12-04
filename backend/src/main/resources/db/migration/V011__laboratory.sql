-- V011: laboratory. A doctor orders tests for a visit; the specimen is collected, a result is entered, and a lab
-- technician verifies it. Verified and cancelled orders can never change (the database refuses), and no order is
-- ever deleted. Billing is not automatic: the accountant adds charges by hand, as for consultations.

CREATE TABLE lab_tests (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code        VARCHAR(20)  NOT NULL UNIQUE,
    name        VARCHAR(100) NOT NULL,
    specimen    VARCHAR(40)  NOT NULL,
    result_type VARCHAR(8)   NOT NULL,
    unit        VARCHAR(20),
    ref_low     NUMERIC(10, 2),
    ref_high    NUMERIC(10, 2),
    ref_text    VARCHAR(100),
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT chk_lab_test_type CHECK (result_type IN ('NUMERIC', 'TEXT')),
    CONSTRAINT chk_lab_test_range CHECK (ref_low IS NULL OR ref_high IS NULL OR ref_low <= ref_high)
);

INSERT INTO lab_tests (code, name, specimen, result_type, unit, ref_low, ref_high, ref_text) VALUES
    ('MRDT',   'Malaria rapid test',               'Blood',   'TEXT',    NULL,    NULL, NULL, 'Negative'),
    ('MPS',    'Malaria blood smear',              'Blood',   'TEXT',    NULL,    NULL, NULL, 'No parasites seen'),
    ('HB',     'Haemoglobin',                      'Blood',   'NUMERIC', 'g/dL',  12.0, 17.5, NULL),
    ('RBS',    'Random blood glucose',             'Blood',   'NUMERIC', 'mmol/L', 3.9, 7.8,  NULL),
    ('FBS',    'Fasting blood glucose',            'Blood',   'NUMERIC', 'mmol/L', 3.9, 5.6,  NULL),
    ('WBC',    'White blood cell count',           'Blood',   'NUMERIC', '10^9/L', 4.0, 11.0, NULL),
    ('PLT',    'Platelet count',                   'Blood',   'NUMERIC', '10^9/L', 150, 450,  NULL),
    ('CREAT',  'Creatinine',                       'Blood',   'NUMERIC', 'umol/L', 44,  106,  NULL),
    ('ALT',    'Alanine aminotransferase (ALT)',   'Blood',   'NUMERIC', 'U/L',    7,   56,   NULL),
    ('HIV',    'HIV rapid test',                   'Blood',   'TEXT',    NULL,    NULL, NULL, 'Non-reactive'),
    ('HBSAG',  'Hepatitis B surface antigen',      'Blood',   'TEXT',    NULL,    NULL, NULL, 'Negative'),
    ('RPR',    'Syphilis (RPR)',                   'Blood',   'TEXT',    NULL,    NULL, NULL, 'Non-reactive'),
    ('WIDAL',  'Widal test (typhoid)',             'Blood',   'TEXT',    NULL,    NULL, NULL, 'Not significant'),
    ('UPT',    'Urine pregnancy test',             'Urine',   'TEXT',    NULL,    NULL, NULL, 'Negative'),
    ('UA',     'Urinalysis',                       'Urine',   'TEXT',    NULL,    NULL, NULL, 'Normal'),
    ('STOOL',  'Stool microscopy',                 'Stool',   'TEXT',    NULL,    NULL, NULL, 'No ova or parasites seen'),
    ('SPUTUM', 'Sputum AFB smear',                 'Sputum',  'TEXT',    NULL,    NULL, NULL, 'No AFB seen');

CREATE TABLE lab_orders (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    visit_id       UUID          NOT NULL REFERENCES visits (id),
    patient_id     UUID          NOT NULL REFERENCES patients (id),
    test_id        UUID          NOT NULL REFERENCES lab_tests (id),
    priority       VARCHAR(10)   NOT NULL DEFAULT 'ROUTINE',
    clinical_note  VARCHAR(300),
    status         VARCHAR(10)   NOT NULL DEFAULT 'ORDERED',
    ordered_by     UUID          NOT NULL REFERENCES users (id),
    ordered_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    collected_at   TIMESTAMPTZ,
    collected_by   UUID REFERENCES users (id),
    result_value   VARCHAR(200),
    result_flag    VARCHAR(10),
    result_comment VARCHAR(500),
    resulted_at    TIMESTAMPTZ,
    resulted_by    UUID REFERENCES users (id),
    verified_at    TIMESTAMPTZ,
    verified_by    UUID REFERENCES users (id),
    cancel_reason  VARCHAR(300),
    cancelled_at   TIMESTAMPTZ,
    cancelled_by   UUID REFERENCES users (id),
    updated_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version        BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT chk_lab_order_status CHECK (status IN ('ORDERED', 'COLLECTED', 'RESULTED', 'VERIFIED', 'CANCELLED')),
    CONSTRAINT chk_lab_order_priority CHECK (priority IN ('ROUTINE', 'URGENT')),
    CONSTRAINT chk_lab_order_flag CHECK (result_flag IS NULL OR result_flag IN ('NORMAL', 'LOW', 'HIGH', 'ABNORMAL')),
    CONSTRAINT chk_lab_order_result CHECK ((status IN ('RESULTED', 'VERIFIED')) = (result_value IS NOT NULL)),
    CONSTRAINT chk_lab_order_verified CHECK ((status = 'VERIFIED') = (verified_at IS NOT NULL)),
    CONSTRAINT chk_lab_order_cancelled CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL))
);
CREATE INDEX idx_lab_orders_visit ON lab_orders (visit_id, ordered_at);
CREATE INDEX idx_lab_orders_patient ON lab_orders (patient_id, ordered_at DESC);
CREATE INDEX idx_lab_orders_status ON lab_orders (status, ordered_at);

-- Verified and cancelled orders are frozen, and nothing is ever deleted.
CREATE FUNCTION lab_orders_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'lab orders are never deleted; cancel the order instead';
    END IF;
    IF OLD.status IN ('VERIFIED', 'CANCELLED') THEN
        RAISE EXCEPTION 'a % lab order cannot be changed', lower(OLD.status);
    END IF;
    RETURN NEW;
END; $$ LANGUAGE plpgsql;

CREATE TRIGGER trg_lab_orders_guard
    BEFORE UPDATE OR DELETE ON lab_orders
    FOR EACH ROW EXECUTE FUNCTION lab_orders_guard();

INSERT INTO roles (code, name, description) VALUES
    ('LAB_TECHNICIAN', 'Lab technician', 'Collects specimens, enters results and verifies them');

INSERT INTO permissions (code, description) VALUES
    ('LAB_READ',    'See lab orders and results'),
    ('LAB_ORDER',   'Order lab tests for a visit and cancel own orders'),
    ('LAB_COLLECT', 'Record that a specimen was collected'),
    ('LAB_RESULT',  'Enter lab results'),
    ('LAB_VERIFY',  'Verify lab results so they become final');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON
       (r.code = 'DOCTOR'         AND p.code IN ('LAB_READ', 'LAB_ORDER'))
    OR (r.code = 'NURSE'          AND p.code IN ('LAB_READ', 'LAB_COLLECT'))
    OR (r.code = 'LAB_TECHNICIAN' AND p.code IN ('LAB_READ', 'LAB_COLLECT', 'LAB_RESULT', 'LAB_VERIFY'));
