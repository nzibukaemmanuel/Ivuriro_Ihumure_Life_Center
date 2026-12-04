-- V003: audit log hardening.
-- V001 blocks row UPDATE/DELETE. TRUNCATE bypasses row triggers, so block it explicitly,
-- and add indexes for the filters the audit viewer offers.
CREATE TRIGGER trg_audit_log_no_truncate
    BEFORE TRUNCATE ON audit_log
    FOR EACH STATEMENT EXECUTE FUNCTION audit_log_immutable();

CREATE INDEX idx_audit_occurred ON audit_log (occurred_at DESC);
CREATE INDEX idx_audit_action   ON audit_log (action, occurred_at DESC);
