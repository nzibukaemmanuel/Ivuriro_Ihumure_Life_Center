-- V007: fuller identification of staff accounts. Names and email alone cannot tell two people apart
-- or say who a clinician is, so a staff account now also carries a number, contact and role details.
CREATE SEQUENCE staff_number_seq START 1;

ALTER TABLE users
    ADD COLUMN staff_number VARCHAR(20) NOT NULL DEFAULT ('STF-' || lpad(nextval('staff_number_seq')::text, 6, '0')),
    ADD COLUMN phone                       VARCHAR(20),
    ADD COLUMN national_id                 VARCHAR(20),
    ADD COLUMN job_title                   VARCHAR(100),
    ADD COLUMN department                  VARCHAR(100),
    ADD COLUMN professional_license_number VARCHAR(50);

ALTER TABLE users
    ADD CONSTRAINT chk_users_national_id_upper CHECK (national_id IS NULL OR national_id = upper(national_id)),
    ADD CONSTRAINT chk_users_phone_form CHECK (phone IS NULL OR phone ~ '^\+256[0-9]{9}$');

CREATE UNIQUE INDEX uq_users_staff_number ON users (staff_number);
CREATE UNIQUE INDEX uq_users_national_id ON users (national_id) WHERE national_id IS NOT NULL;
CREATE UNIQUE INDEX uq_users_license ON users (professional_license_number) WHERE professional_license_number IS NOT NULL;
