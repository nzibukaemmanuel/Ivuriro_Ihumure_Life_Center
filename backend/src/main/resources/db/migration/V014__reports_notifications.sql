-- Phase 10: in-app notifications for staff, and the permission to read management reports.

CREATE TABLE notifications (
    id         UUID PRIMARY KEY,
    user_id    UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    kind       VARCHAR(30)  NOT NULL,
    title      VARCHAR(200) NOT NULL,
    link       VARCHAR(200),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    read_at    TIMESTAMPTZ
);

CREATE INDEX idx_notifications_user ON notifications (user_id, created_at DESC);
CREATE INDEX idx_notifications_unread ON notifications (user_id) WHERE read_at IS NULL;

INSERT INTO permissions (code, description) VALUES
    ('REPORT_READ', 'View management reports (counts and money totals, no patient details)');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON
    r.code IN ('ADMINISTRATOR', 'ACCOUNTANT') AND p.code = 'REPORT_READ';
