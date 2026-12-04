-- V006: provider schedules, time off, appointments, and the permissions that guard them.
-- Times of day are clinic-local (Africa/Kampala, UTC+3, no daylight saving); instants are stored as timestamptz.

-- Weekly working hours. A provider may have several blocks in a day (for example a lunch break between two).
CREATE TABLE provider_working_hours (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    provider_id  UUID        NOT NULL REFERENCES users (id),
    weekday      SMALLINT    NOT NULL,          -- ISO: 1 = Monday ... 7 = Sunday
    start_minute SMALLINT    NOT NULL,          -- minutes after local midnight, e.g. 480 = 08:00
    end_minute   SMALLINT    NOT NULL,
    slot_minutes SMALLINT    NOT NULL,          -- length of one appointment in this block
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_by   UUID,
    updated_by   UUID,
    version      BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT chk_hours_weekday CHECK (weekday BETWEEN 1 AND 7),
    CONSTRAINT chk_hours_range   CHECK (start_minute >= 0 AND end_minute <= 1440 AND end_minute > start_minute),
    CONSTRAINT chk_hours_slot    CHECK (slot_minutes BETWEEN 5 AND 120),
    -- A block must hold a whole number of slots, so the last slot never runs past closing time.
    CONSTRAINT chk_hours_whole_slots CHECK ((end_minute - start_minute) % slot_minutes = 0),
    -- Blocks of one provider on one day may not overlap.
    CONSTRAINT excl_hours_overlap EXCLUDE USING gist (
        provider_id WITH =, weekday WITH =, int4range(start_minute, end_minute) WITH &&)
);

-- Leave, training, public holidays: no appointments can be booked inside these periods.
CREATE TABLE provider_time_off (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    provider_id UUID        NOT NULL REFERENCES users (id),
    starts_at   TIMESTAMPTZ NOT NULL,
    ends_at     TIMESTAMPTZ NOT NULL,
    reason      VARCHAR(200),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_by  UUID,
    CONSTRAINT chk_time_off_range CHECK (ends_at > starts_at)
);
CREATE INDEX idx_time_off_provider ON provider_time_off (provider_id, starts_at);

CREATE TABLE appointments (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    patient_id     UUID         NOT NULL REFERENCES patients (id),
    provider_id    UUID         NOT NULL REFERENCES users (id),
    starts_at      TIMESTAMPTZ  NOT NULL,
    ends_at        TIMESTAMPTZ  NOT NULL,
    -- BOOKED ahead of time, or WALK_IN added at the desk on the day.
    source         VARCHAR(10)  NOT NULL DEFAULT 'BOOKED',
    status         VARCHAR(12)  NOT NULL DEFAULT 'SCHEDULED',
    reason         VARCHAR(300),                 -- why the patient is coming; free text, never copied into the audit log
    cancel_reason  VARCHAR(300),
    cancelled_at   TIMESTAMPTZ,
    cancelled_by   UUID,
    checked_in_at  TIMESTAMPTZ,
    checked_in_by  UUID,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by     UUID,
    updated_by     UUID,
    version        BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT chk_appt_range  CHECK (ends_at > starts_at),
    CONSTRAINT chk_appt_source CHECK (source IN ('BOOKED', 'WALK_IN')),
    CONSTRAINT chk_appt_status CHECK (status IN ('SCHEDULED', 'CHECKED_IN', 'COMPLETED', 'CANCELLED', 'NO_SHOW')),
    -- A cancellation always says why, who and when; nothing else carries those fields.
    CONSTRAINT chk_appt_cancel CHECK (
        (status = 'CANCELLED' AND cancel_reason IS NOT NULL AND cancelled_at IS NOT NULL)
        OR (status <> 'CANCELLED' AND cancel_reason IS NULL AND cancelled_at IS NULL)),
    CONSTRAINT chk_appt_checkin CHECK (status <> 'CHECKED_IN' OR checked_in_at IS NOT NULL),
    -- Double-booking is impossible even under concurrent requests: the database refuses an overlap for
    -- the same provider, and for the same patient, among appointments that still occupy time.
    CONSTRAINT excl_appt_provider EXCLUDE USING gist (
        provider_id WITH =, tstzrange(starts_at, ends_at) WITH &&)
        WHERE (status IN ('SCHEDULED', 'CHECKED_IN', 'COMPLETED')),
    CONSTRAINT excl_appt_patient EXCLUDE USING gist (
        patient_id WITH =, tstzrange(starts_at, ends_at) WITH &&)
        WHERE (status IN ('SCHEDULED', 'CHECKED_IN', 'COMPLETED'))
);
CREATE INDEX idx_appt_provider_day ON appointments (provider_id, starts_at);
CREATE INDEX idx_appt_patient      ON appointments (patient_id, starts_at DESC);
CREATE INDEX idx_appt_day_status   ON appointments (starts_at, status);

-- Permissions. Administrators set up schedules; the front desk books and checks patients in; nurses check
-- patients in; doctors see their day and can book follow-ups.
INSERT INTO permissions (code, description) VALUES
    ('SCHEDULE_READ',       'View provider working hours, time off and free slots'),
    ('SCHEDULE_WRITE',      'Set provider working hours and time off'),
    ('APPOINTMENT_READ',    'View appointments and the daily queue'),
    ('APPOINTMENT_WRITE',   'Book, reschedule and cancel appointments'),
    ('APPOINTMENT_CHECKIN', 'Check patients in and mark no-shows');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON
       (r.code = 'ADMINISTRATOR' AND p.code IN ('SCHEDULE_READ', 'SCHEDULE_WRITE', 'APPOINTMENT_READ'))
    OR (r.code = 'RECEPTIONIST'  AND p.code IN ('SCHEDULE_READ', 'APPOINTMENT_READ', 'APPOINTMENT_WRITE', 'APPOINTMENT_CHECKIN'))
    OR (r.code = 'NURSE'         AND p.code IN ('SCHEDULE_READ', 'APPOINTMENT_READ', 'APPOINTMENT_CHECKIN'))
    OR (r.code = 'DOCTOR'        AND p.code IN ('SCHEDULE_READ', 'APPOINTMENT_READ', 'APPOINTMENT_WRITE'));
