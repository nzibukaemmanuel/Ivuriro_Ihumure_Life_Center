-- The administrator may register patients and correct their details (PATIENT_WRITE). Allergies, alerts and consents
-- stay with clinical staff.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON r.code = 'ADMINISTRATOR' AND p.code = 'PATIENT_WRITE'
ON CONFLICT DO NOTHING;
