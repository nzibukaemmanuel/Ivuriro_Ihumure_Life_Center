-- V004: patients, allergies, alerts, consent records, and the permissions that guard them.
CREATE EXTENSION IF NOT EXISTS pg_trgm;  -- fuzzy name matching for search and duplicate detection

CREATE SEQUENCE patient_number_seq START 1;

CREATE TABLE patients (
    id                       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    clinic_id                UUID REFERENCES clinics (id),
    -- Human-friendly number printed on cards and read out at the desk, e.g. IIL-000042.
    patient_number           VARCHAR(20)  NOT NULL DEFAULT ('IIL-' || lpad(nextval('patient_number_seq')::text, 6, '0')),
    first_name               VARCHAR(80)  NOT NULL,
    last_name                VARCHAR(80)  NOT NULL,
    other_names              VARCHAR(80),
    sex                      VARCHAR(10)  NOT NULL,
    date_of_birth            DATE         NOT NULL,
    dob_estimated            BOOLEAN      NOT NULL DEFAULT FALSE,
    phone                    VARCHAR(20),
    alternative_phone        VARCHAR(20),
    email                    VARCHAR(254),
    -- Uganda National Identification Number (NIN): optional, many patients (children) have none.
    national_id              VARCHAR(20),
    district                 VARCHAR(80),
    address                  VARCHAR(200),
    next_of_kin_name         VARCHAR(150),
    next_of_kin_relationship VARCHAR(60),
    next_of_kin_phone        VARCHAR(20),
    blood_group              VARCHAR(3),
    status                   VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE',
    archived_at              TIMESTAMPTZ,
    archived_by              UUID,
    created_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by               UUID,
    updated_by               UUID,
    version                  BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT chk_patients_sex    CHECK (sex IN ('MALE', 'FEMALE', 'OTHER')),
    CONSTRAINT chk_patients_status CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    CONSTRAINT chk_patients_blood  CHECK (blood_group IS NULL
        OR blood_group IN ('A+', 'A-', 'B+', 'B-', 'AB+', 'AB-', 'O+', 'O-')),
    CONSTRAINT chk_patients_national_id_upper CHECK (national_id IS NULL OR national_id = upper(national_id)),
    CONSTRAINT chk_patients_archive CHECK ((status = 'ARCHIVED') = (archived_at IS NOT NULL))
);
-- Patients are archived, never deleted: clinical and financial rows will reference them.
CREATE UNIQUE INDEX uq_patients_number ON patients (patient_number);
-- Backstop for the friendlier duplicate check in the application: one NIN, one patient.
CREATE UNIQUE INDEX uq_patients_national_id ON patients (national_id) WHERE national_id IS NOT NULL;
CREATE INDEX idx_patients_phone ON patients (phone);
CREATE INDEX idx_patients_dob ON patients (date_of_birth);
CREATE INDEX idx_patients_name_trgm ON patients
    USING gin ((lower(first_name || ' ' || last_name)) gin_trgm_ops);

CREATE TABLE patient_allergies (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    patient_id  UUID         NOT NULL REFERENCES patients (id),
    substance   VARCHAR(120) NOT NULL,
    reaction    VARCHAR(200),
    severity    VARCHAR(20)  NOT NULL,
    status      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    noted_on    DATE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by  UUID,
    updated_by  UUID,
    version     BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT chk_allergy_severity CHECK (severity IN ('MILD', 'MODERATE', 'SEVERE', 'LIFE_THREATENING')),
    -- Allergies are never deleted: a wrong entry is marked ENTERED_IN_ERROR, a gone one RESOLVED.
    CONSTRAINT chk_allergy_status   CHECK (status IN ('ACTIVE', 'RESOLVED', 'ENTERED_IN_ERROR'))
);
CREATE INDEX idx_allergies_patient ON patient_allergies (patient_id);

CREATE TABLE patient_alerts (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    patient_id  UUID         NOT NULL REFERENCES patients (id),
    category    VARCHAR(20)  NOT NULL,
    message     VARCHAR(300) NOT NULL,
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by  UUID,
    updated_by  UUID,
    version     BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT chk_alert_category CHECK (category IN ('CLINICAL', 'ADMINISTRATIVE', 'SAFETY'))
);
CREATE INDEX idx_alerts_patient ON patient_alerts (patient_id);

-- Consent is a history, not a flag: each change is a new row and the latest row per type wins.
-- Rows can never be changed or deleted, so "who agreed to what, when" stays provable.
CREATE TABLE patient_consents (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    patient_id    UUID        NOT NULL REFERENCES patients (id),
    consent_type  VARCHAR(30) NOT NULL,
    granted       BOOLEAN     NOT NULL,
    given_by      VARCHAR(20) NOT NULL DEFAULT 'PATIENT',
    note          VARCHAR(300),
    recorded_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    recorded_by   UUID,
    CONSTRAINT chk_consent_type CHECK (consent_type IN ('DATA_PROCESSING', 'CROSS_BORDER_STORAGE')),
    -- A parent, guardian or other representative may consent for a child or an incapacitated adult.
    CONSTRAINT chk_consent_given_by CHECK (given_by IN ('PATIENT', 'GUARDIAN', 'REPRESENTATIVE'))
);
CREATE INDEX idx_consents_patient ON patient_consents (patient_id, consent_type, recorded_at DESC);

CREATE FUNCTION patient_consents_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'patient_consents is append-only';
END; $$ LANGUAGE plpgsql;

CREATE TRIGGER trg_patient_consents_immutable
    BEFORE UPDATE OR DELETE ON patient_consents
    FOR EACH ROW EXECUTE FUNCTION patient_consents_immutable();

CREATE TRIGGER trg_patient_consents_no_truncate
    BEFORE TRUNCATE ON patient_consents
    FOR EACH STATEMENT EXECUTE FUNCTION patient_consents_immutable();

-- Permissions. Least privilege: administrators run the system but only see patient records to correct
-- them; clinical notes such as allergies are written by clinicians; the front desk registers and records consent.
INSERT INTO permissions (code, description) VALUES
    ('PATIENT_READ',    'View patient records, allergies, alerts and consent'),
    ('PATIENT_WRITE',   'Register patients and update their details'),
    ('PATIENT_ARCHIVE', 'Archive and restore patient records'),
    ('ALLERGY_WRITE',   'Record and update allergies and clinical alerts'),
    ('CONSENT_WRITE',   'Record patient consent');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON
       (r.code = 'ADMINISTRATOR' AND p.code IN ('PATIENT_READ', 'PATIENT_ARCHIVE'))
    OR (r.code = 'RECEPTIONIST'  AND p.code IN ('PATIENT_READ', 'PATIENT_WRITE', 'CONSENT_WRITE'))
    OR (r.code = 'NURSE'         AND p.code IN ('PATIENT_READ', 'PATIENT_WRITE', 'ALLERGY_WRITE', 'CONSENT_WRITE'))
    OR (r.code = 'DOCTOR'        AND p.code IN ('PATIENT_READ', 'PATIENT_WRITE', 'ALLERGY_WRITE'));
