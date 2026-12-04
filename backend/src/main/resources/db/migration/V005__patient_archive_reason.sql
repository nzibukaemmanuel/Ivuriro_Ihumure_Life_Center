-- V005: why a patient record was archived (for example "Duplicate of IIL-000012"). Shown to administrators,
-- never copied into the audit log because free text could contain personal details.
ALTER TABLE patients ADD COLUMN archive_reason VARCHAR(300);
