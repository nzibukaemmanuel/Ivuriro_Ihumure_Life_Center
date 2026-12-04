# Database Design

PostgreSQL 17. Migrations live in `backend/src/main/resources/db/migration` (`V###__name.sql`).
Never edit an applied migration; add a new one.

## Conventions
- UUID primary keys (`gen_random_uuid()`); `TIMESTAMPTZ` stored in UTC.
- `created_at`, `updated_at` (plus `created_by`, `updated_by`, `version` on mutable tables).
- Money is `NUMERIC(12,2)`. Balance remaining = invoice total minus recorded payments, computed, never stored. No payment gateway tables: payments are manual records.
- Clinical and financial rows are never hard-deleted (`archived_at` soft delete). Payment
  mistakes are corrected by compensating entries.
- Appointment double-booking is prevented by an exclusion constraint (`btree_gist`), Phase 4.

## Implemented
- **V001**: extensions, `clinics`, `audit_log` (append-only, enforced by a trigger).

- **V002**: `permissions`, `roles`, `role_permissions`, `users` (lower-case unique email, status,
  lockout counters, optimistic-lock `version`), `user_roles`, `refresh_tokens` (hash only, family id). Seeds the
  4 roles and the Phase 2 permissions; Administrator holds all of them.
- **V003**: blocks TRUNCATE on `audit_log`; indexes for time and action lookups.

## Planned
Security, patient, appointment, clinical, laboratory, pharmacy/inventory, billing and
notification tables are designed phase by phase (see DEVELOPMENT_ROADMAP.md).
