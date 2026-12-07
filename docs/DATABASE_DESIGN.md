# Database Design

PostgreSQL 17. Migrations live in `backend/src/main/resources/db/migration` (`V###__name.sql`).
Never edit an applied migration; add a new one.

## Conventions
- UUID primary keys (`gen_random_uuid()`); `TIMESTAMPTZ` stored in UTC.
- `created_at`, `updated_at` (plus `created_by`, `updated_by`, `version` on mutable tables).
- Money is `NUMERIC(12,2)`. Balance remaining = invoice total minus recorded payments, computed, never stored. No payment gateway tables: payments are manual records.
- Clinical and financial rows are never hard-deleted (`archived_at` soft delete). Payment
  mistakes are corrected by compensating entries.
- Appointment double-booking is prevented by exclusion constraints (`btree_gist`): one provider cannot hold two overlapping appointments, and one patient cannot be in two places at once. Cancelled and no-show appointments free the slot. Implemented in V006.

## Implemented
- **V001**: extensions, `clinics`, `audit_log` (append-only, enforced by a trigger).

- **V002**: `permissions`, `roles`, `role_permissions`, `users` (lower-case unique email, status,
  lockout counters, optimistic-lock `version`), `user_roles`, `refresh_tokens` (hash only, family id). Seeds the
  4 roles and the Phase 2 permissions; Administrator holds all of them.
- **V003**: blocks TRUNCATE on `audit_log`; indexes for time and action lookups.
- **V004**: `patients` (database-assigned number IIL-000001; sex, date of birth with an estimated flag, +256 phones, optional unique National ID, district, next of kin, blood group, ACTIVE/ARCHIVED with a consistency check; trigram index for fuzzy name search), `patient_allergies` (ACTIVE/RESOLVED/ENTERED_IN_ERROR, never deleted), `patient_alerts`, `patient_consents` (append-only history, latest row per type is current). Adds PATIENT_READ, PATIENT_WRITE, PATIENT_ARCHIVE, ALLERGY_WRITE, CONSENT_WRITE: administrator reads and archives only; receptionist registers and records consent; nurse and doctor write allergies.
- **V005**: `patients.archive_reason`, the administrator-visible reason a record was archived.
- **V006**: `provider_working_hours` (weekly blocks in clinic-local minutes, whole slots only, no overlaps per provider and day), `provider_time_off`, `appointments` (status, BOOKED or WALK_IN source, cancel reason required when cancelled, no overlaps per provider or patient), and permissions SCHEDULE_READ, SCHEDULE_WRITE, APPOINTMENT_READ, APPOINTMENT_WRITE, APPOINTMENT_CHECKIN. Times of day are Africa/Kampala (UTC+3, no daylight saving); instants are stored as timestamptz.
- **V007**: staff identification on `users`: `staff_number` (STF-000001 style, from a sequence, unique), `phone` (+256 form), `national_id` (upper-case, unique when present), `job_title`, `department`, `professional_license_number` (unique when present). Existing accounts receive a staff number automatically. Phone, National ID, job title and department are required when an account is created or edited through the API (enforced in the request, not the table, so older accounts and the bootstrap administrator remain valid); the licence number is optional.
- **V008**: `billing_entries`, one append-only ledger per patient (UPDATE, DELETE and TRUNCATE are refused by triggers). Types CHARGE, PAYMENT, CHARGE_REVERSAL and PAYMENT_REVERSAL; `amount_ugx` is a whole positive number; payments carry a method (CASH, MOBILE_MONEY, BANK) and mobile money or bank payments must carry a reference; a reversal points at the entry it undoes (`reverses_id`, unique, so an entry can be reversed once). The balance is derived, never stored. Adds the ACCOUNTANT role and BILLING_READ and BILLING_WRITE: the accountant holds both plus PATIENT_READ; the administrator holds BILLING_READ only.
- **V009**: `visits` (one per arrival, tied one-to-one to the appointment that was checked in; WAITING, READY_FOR_DOCTOR, IN_CONSULTATION, COMPLETED; triage priority; the visit reason as a chief complaint) and `nursing_assessments` (vitals, pain score, complaint, priority, note; append-only by trigger; range checks catch impossible values and a blood pressure must have both numbers with the top above the bottom). Adds CLINICAL_READ and TRIAGE_WRITE: nurses hold both, doctors hold CLINICAL_READ, nobody else has clinical access.
- **V019**: permission PAYMENT_WRITE (record a payment, including instalments), held by the Accountant and the Administrator.
- **V020**: ledger entry type REFUND (money handed back out of patient credit; needs a method and a reason). A balance below zero is credit.
- **V021**: `price_changes`, one row per price change (old and new amount, when, by whom), add-only.
- **V022**: `backup_runs`, one row per successful backup (time, size, whether copied off-site); written by `ops/backup.sh`, read by the System status page.
- **V018**: `service_prices` (default UGX price per consultation, lab test and medicine, edited by the Accountant), permissions PRICE_READ (Accountant, Administrator) and PRICE_WRITE (Accountant); `billing_entries.source_ref` (unique, only on charges, marks system-raised charges so they happen once) and `credit_note_number` (only on charge reversals, from `credit_note_number_seq` by trigger; existing reversals are numbered in order).
- **V017**: `messages.sender_hidden_at` and `recipient_hidden_at`, so each person can remove a message from their own list.
- **V016**: grants PATIENT_WRITE to the Administrator, so they can register patients and correct details (still no allergies, alerts or consents).
- **V015**: `messages` (sender, recipient, subject, body, `read_at`; deleted with either user; a message to yourself is refused by a check constraint).
- **V014**: `notifications` (per user, kind, short title, link, `read_at`; deleted with the user) and the REPORT_READ permission for the Administrator and Accountant.
- **V013**: `billing_entries` gains `visit_id` (only on charges) and `receipt_number` (only on payments, given by a trigger from `receipt_number_seq`, unique; existing payments are numbered in the order they were taken). New `invoices` table (one per visit, `INV-` number from `invoice_number_seq`, total, issuer), frozen by trigger: no update, delete or truncate.
- **V012**: `drugs` (reference list of 20 common medicines with a reorder level), `stock_batches` (batch number, expiry, quantity on hand; a check refuses a negative quantity), `stock_movements` (append-only log of every receipt, dispense and adjustment), `prescriptions` and `prescription_items` (a dispensed or cancelled item is frozen by trigger; nothing is ever deleted). Adds the Pharmacist role and PHARMACY_READ, RX_WRITE, PHARMACY_DISPENSE and PHARMACY_STOCK.
- **V011**: `lab_tests` (catalogue of 17 common tests with units and normal ranges; reference data) and `lab_orders` (one row per test ordered for a visit, holding the collection, result and verification details). A trigger refuses any change to a verified or cancelled order and any delete; check constraints keep status and result columns consistent. Adds the Lab technician role and LAB_READ, LAB_ORDER, LAB_COLLECT, LAB_RESULT and LAB_VERIFY.
- **V010**: `consultations` (one per visit; DRAFT or COMPLETED; a trigger refuses any update or delete once completed), `consultation_diagnoses` (ICD-10 code optional, name required; frozen with its note), `consultation_addenda` (append-only), and `icd10_codes`, a small reference list of common outpatient diagnoses for searching. Adds CONSULT_WRITE for doctors.

## Planned
Security, patient, appointment, clinical, laboratory, pharmacy/inventory, billing and
notification tables are designed phase by phase (see DEVELOPMENT_ROADMAP.md).
