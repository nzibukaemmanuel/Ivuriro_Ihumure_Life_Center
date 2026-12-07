-- Taking a payment (including each instalment of a bill) is its own permission, so the Administrator can do it
-- without being able to add charges, reverse entries or issue invoices. The Accountant already takes payments
-- through BILLING_WRITE and also gets this one so the two stay in step.
INSERT INTO permissions (code, description) VALUES
    ('PAYMENT_WRITE', 'Record a payment, including each instalment of a bill');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON r.code IN ('ACCOUNTANT', 'ADMINISTRATOR') AND p.code = 'PAYMENT_WRITE'
ON CONFLICT DO NOTHING;
