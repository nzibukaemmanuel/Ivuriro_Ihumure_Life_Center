-- V022: the nightly backup job writes one row here after each successful backup, so the system can tell the
-- administrator when backups stop happening (the job cannot report its own failure, but its silence shows).
-- Holds no patient data: when, how big, and whether a copy reached the off-site bucket.
CREATE TABLE backup_runs (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    ran_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    size_bytes BIGINT      NOT NULL CHECK (size_bytes > 0),
    offsite    BOOLEAN     NOT NULL
);
CREATE INDEX idx_backup_runs_ran_at ON backup_runs (ran_at DESC);
