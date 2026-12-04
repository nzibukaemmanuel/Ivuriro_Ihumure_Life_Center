-- V009: visits (one per arrival at the clinic) and nursing assessments (vitals and triage).
-- A visit opens when a patient is checked in. Assessments are append-only: a correction is a new reading, the old
-- one stays. The latest assessment of a visit is the current one.

CREATE TABLE visits (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    patient_id      UUID         NOT NULL REFERENCES patients (id),
    provider_id     UUID         NOT NULL REFERENCES users (id),
    appointment_id  UUID         NOT NULL UNIQUE REFERENCES appointments (id),
    status          VARCHAR(20)  NOT NULL DEFAULT 'WAITING',
    priority        VARCHAR(10)  NOT NULL DEFAULT 'ROUTINE',
    chief_complaint VARCHAR(300),                 -- clinical free text: never copied into the audit log
    arrived_at      TIMESTAMPTZ  NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT chk_visit_status   CHECK (status IN ('WAITING', 'READY_FOR_DOCTOR', 'IN_CONSULTATION', 'COMPLETED')),
    CONSTRAINT chk_visit_priority CHECK (priority IN ('ROUTINE', 'URGENT', 'EMERGENCY'))
);
CREATE INDEX idx_visits_arrived ON visits (arrived_at);
CREATE INDEX idx_visits_patient ON visits (patient_id, arrived_at DESC);

CREATE TABLE nursing_assessments (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    visit_id        UUID          NOT NULL REFERENCES visits (id),
    temperature_c   NUMERIC(3, 1),
    pulse_bpm       INTEGER,
    systolic_mmhg   INTEGER,
    diastolic_mmhg  INTEGER,
    respiratory_rate INTEGER,
    oxygen_percent  INTEGER,
    weight_kg       NUMERIC(4, 1),
    height_cm       NUMERIC(4, 1),
    pain_score      INTEGER,
    chief_complaint VARCHAR(300)  NOT NULL,
    priority        VARCHAR(10)   NOT NULL,
    note            VARCHAR(500),
    recorded_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    recorded_by     UUID          NOT NULL REFERENCES users (id),
    -- Plausible human ranges: they catch a slipped decimal point, not a sick patient.
    CONSTRAINT chk_na_temp     CHECK (temperature_c   IS NULL OR temperature_c   BETWEEN 30.0 AND 45.0),
    CONSTRAINT chk_na_pulse    CHECK (pulse_bpm       IS NULL OR pulse_bpm       BETWEEN 20 AND 250),
    CONSTRAINT chk_na_sys      CHECK (systolic_mmhg   IS NULL OR systolic_mmhg   BETWEEN 50 AND 300),
    CONSTRAINT chk_na_dia      CHECK (diastolic_mmhg  IS NULL OR diastolic_mmhg  BETWEEN 20 AND 200),
    CONSTRAINT chk_na_resp     CHECK (respiratory_rate IS NULL OR respiratory_rate BETWEEN 4 AND 80),
    CONSTRAINT chk_na_oxygen   CHECK (oxygen_percent  IS NULL OR oxygen_percent  BETWEEN 50 AND 100),
    CONSTRAINT chk_na_weight   CHECK (weight_kg       IS NULL OR weight_kg       BETWEEN 0.3 AND 400),
    CONSTRAINT chk_na_height   CHECK (height_cm       IS NULL OR height_cm       BETWEEN 20 AND 250),
    CONSTRAINT chk_na_pain     CHECK (pain_score      IS NULL OR pain_score      BETWEEN 0 AND 10),
    CONSTRAINT chk_na_bp_pair  CHECK ((systolic_mmhg IS NULL) = (diastolic_mmhg IS NULL)),
    CONSTRAINT chk_na_bp_order CHECK (systolic_mmhg IS NULL OR systolic_mmhg > diastolic_mmhg),
    CONSTRAINT chk_na_priority CHECK (priority IN ('ROUTINE', 'URGENT', 'EMERGENCY'))
);
CREATE INDEX idx_na_visit ON nursing_assessments (visit_id, recorded_at DESC);

CREATE FUNCTION nursing_assessments_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'nursing_assessments is append-only';
END; $$ LANGUAGE plpgsql;

CREATE TRIGGER trg_nursing_assessments_immutable
    BEFORE UPDATE OR DELETE ON nursing_assessments
    FOR EACH ROW EXECUTE FUNCTION nursing_assessments_immutable();

CREATE TRIGGER trg_nursing_assessments_no_truncate
    BEFORE TRUNCATE ON nursing_assessments
    FOR EACH STATEMENT EXECUTE FUNCTION nursing_assessments_immutable();

-- Clinical information is limited to the people who treat the patient. Administrators, receptionists and
-- accountants have no access to it.
INSERT INTO permissions (code, description) VALUES
    ('CLINICAL_READ', 'View visits, vitals and clinical notes'),
    ('TRIAGE_WRITE',  'Record nursing assessments: vitals, complaint and triage priority');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON
       (r.code = 'NURSE'  AND p.code IN ('CLINICAL_READ', 'TRIAGE_WRITE'))
    OR (r.code = 'DOCTOR' AND p.code IN ('CLINICAL_READ'));
