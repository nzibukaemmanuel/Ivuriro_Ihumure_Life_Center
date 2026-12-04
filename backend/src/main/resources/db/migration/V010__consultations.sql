-- V010: doctor's consultation notes. A note is a DRAFT until the doctor completes it; a COMPLETED note can never be
-- changed (the database refuses), only added to with dated addenda. Diagnoses use ICD-10; a small list of common
-- outpatient diagnoses is provided for searching, and any other code or text may still be typed.

CREATE TABLE icd10_codes (
    code        VARCHAR(10) PRIMARY KEY,
    description VARCHAR(200) NOT NULL
);

INSERT INTO icd10_codes (code, description) VALUES
    ('B50.9', 'Malaria due to Plasmodium falciparum, unspecified'),
    ('B54', 'Unspecified malaria'),
    ('J06.9', 'Acute upper respiratory infection, unspecified'),
    ('J02.9', 'Acute pharyngitis, unspecified'),
    ('J03.9', 'Acute tonsillitis, unspecified'),
    ('J18.9', 'Pneumonia, unspecified'),
    ('J20.9', 'Acute bronchitis, unspecified'),
    ('J45.9', 'Asthma, unspecified'),
    ('A09', 'Diarrhoea and gastroenteritis of presumed infectious origin'),
    ('A01.0', 'Typhoid fever'),
    ('A03.9', 'Shigellosis, unspecified'),
    ('A06.0', 'Acute amoebic dysentery'),
    ('A15.9', 'Respiratory tuberculosis, unspecified'),
    ('A64', 'Unspecified sexually transmitted disease'),
    ('B20', 'HIV disease'),
    ('B37.9', 'Candidiasis, unspecified'),
    ('B76.9', 'Hookworm disease, unspecified'),
    ('B82.9', 'Intestinal parasitism, unspecified'),
    ('B86', 'Scabies'),
    ('N39.0', 'Urinary tract infection, site not specified'),
    ('N76.0', 'Acute vaginitis'),
    ('I10', 'Essential (primary) hypertension'),
    ('E11.9', 'Type 2 diabetes mellitus without complications'),
    ('E44.0', 'Moderate protein-energy malnutrition'),
    ('E46', 'Unspecified protein-energy malnutrition'),
    ('D64.9', 'Anaemia, unspecified'),
    ('K29.7', 'Gastritis, unspecified'),
    ('K30', 'Functional dyspepsia'),
    ('K59.0', 'Constipation'),
    ('L08.9', 'Local infection of skin and subcutaneous tissue, unspecified'),
    ('H10.9', 'Conjunctivitis, unspecified'),
    ('H66.9', 'Otitis media, unspecified'),
    ('G40.9', 'Epilepsy, unspecified'),
    ('F32.9', 'Depressive episode, unspecified'),
    ('M54.5', 'Low back pain'),
    ('R05', 'Cough'),
    ('R10.4', 'Abdominal pain, unspecified'),
    ('R50.9', 'Fever, unspecified'),
    ('R51', 'Headache'),
    ('T14.1', 'Open wound of unspecified body region'),
    ('Z00.0', 'General medical examination'),
    ('Z34.9', 'Supervision of normal pregnancy, unspecified');
CREATE INDEX idx_icd10_description ON icd10_codes (lower(description));

CREATE TABLE consultations (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    visit_id     UUID         NOT NULL UNIQUE REFERENCES visits (id),
    doctor_id    UUID         NOT NULL REFERENCES users (id),
    status       VARCHAR(10)  NOT NULL DEFAULT 'DRAFT',
    history      TEXT,
    examination  TEXT,
    plan         TEXT,
    started_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    completed_at TIMESTAMPTZ,
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version      BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT chk_consultation_status CHECK (status IN ('DRAFT', 'COMPLETED')),
    CONSTRAINT chk_consultation_completed CHECK ((status = 'COMPLETED') = (completed_at IS NOT NULL))
);

CREATE TABLE consultation_diagnoses (
    consultation_id UUID         NOT NULL REFERENCES consultations (id),
    position        INTEGER      NOT NULL,
    icd10_code      VARCHAR(10),
    description     VARCHAR(200) NOT NULL,
    is_primary      BOOLEAN      NOT NULL DEFAULT FALSE,
    PRIMARY KEY (consultation_id, position)
);

CREATE TABLE consultation_addenda (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    consultation_id UUID          NOT NULL REFERENCES consultations (id),
    body            VARCHAR(2000) NOT NULL,
    added_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    added_by        UUID          NOT NULL REFERENCES users (id)
);
CREATE INDEX idx_addenda_consultation ON consultation_addenda (consultation_id, added_at);

-- A completed note is frozen: no edit, no delete, and its diagnoses cannot change either.
CREATE FUNCTION consultations_frozen() RETURNS trigger AS $$
BEGIN
    IF OLD.status = 'COMPLETED' THEN
        RAISE EXCEPTION 'a completed consultation cannot be changed; add an addendum instead';
    END IF;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END; $$ LANGUAGE plpgsql;

CREATE TRIGGER trg_consultations_frozen
    BEFORE UPDATE OR DELETE ON consultations
    FOR EACH ROW EXECUTE FUNCTION consultations_frozen();

CREATE FUNCTION consultation_diagnoses_frozen() RETURNS trigger AS $$
DECLARE
    parent UUID;
    current_status VARCHAR(10);
BEGIN
    parent := CASE WHEN TG_OP = 'DELETE' THEN OLD.consultation_id ELSE NEW.consultation_id END;
    SELECT status INTO current_status FROM consultations WHERE id = parent;
    IF current_status = 'COMPLETED' THEN
        RAISE EXCEPTION 'a completed consultation cannot be changed; add an addendum instead';
    END IF;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END; $$ LANGUAGE plpgsql;

CREATE TRIGGER trg_consultation_diagnoses_frozen
    BEFORE INSERT OR UPDATE OR DELETE ON consultation_diagnoses
    FOR EACH ROW EXECUTE FUNCTION consultation_diagnoses_frozen();

CREATE FUNCTION consultation_addenda_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'consultation_addenda is append-only';
END; $$ LANGUAGE plpgsql;

CREATE TRIGGER trg_consultation_addenda_immutable
    BEFORE UPDATE OR DELETE ON consultation_addenda
    FOR EACH ROW EXECUTE FUNCTION consultation_addenda_immutable();

CREATE TRIGGER trg_consultation_addenda_no_truncate
    BEFORE TRUNCATE ON consultation_addenda
    FOR EACH STATEMENT EXECUTE FUNCTION consultation_addenda_immutable();

-- Only doctors write consultations; nurses and doctors already read clinical data (V009).
INSERT INTO permissions (code, description) VALUES
    ('CONSULT_WRITE', 'Write, complete and add addenda to consultation notes');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON r.code = 'DOCTOR' AND p.code = 'CONSULT_WRITE';
