# Software Requirements Specification

## Scope
Web-based management of one general clinic: patients, appointments, consultations, medical
records, laboratory, pharmacy, inventory, billing, notifications and reporting.

## Roles
Administrator, Doctor, Receptionist, Nurse. Future: Laboratory Technician, Pharmacist, Accountant.
Permissions are granular and attached to roles, so new roles need no code change.

## Modules
Authentication and users, patients, appointments, consultations, medical records, laboratory,
pharmacy, billing records (no online payments), inventory, reports, notifications.

## Non-functional requirements
Security and privacy of health data, auditability of clinical and financial actions, data
integrity (transactional stock and payments), testability, maintainability.

Detailed acceptance criteria are written per feature before implementation.

## Locale (decided)
Country Uganda; English only; currency UGX (no decimals in display, stored as NUMERIC(12,2)); phone numbers in +256 format; optional National ID Number (NIN) on patient records.

## Billing (decided)
The system does not process payments. Staff record what the patient has paid; the system tracks:
- **Total charge** for a visit or invoice (consultation, lab, pharmacy items), which may change until the invoice is finalised.
- **Payments recorded**: amount, date and time, method as a label only (cash, mobile money, bank), optional reference, and who recorded it.
- **Balance remaining** = total charge minus payments recorded; shown as Unpaid, Partly paid or Fully paid. Patients may pay in instalments.
- Mistakes are corrected by a reversing entry, never by editing or deleting a payment. All of it is audited.
- Reports: money received per day, outstanding balances per patient.
