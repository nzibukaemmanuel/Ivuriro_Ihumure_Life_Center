# Development Roadmap

| Phase | Scope | Status |
|---|---|---|
| 1 | Setup, architecture, CI, baseline migration | Done |
| 2 | Authentication, RBAC, user management, audit | Done (schema, Argon2id passwords, JWT + refresh cookie, user and role management, audit log, Angular sign-in; 9 of 9 steps) |
| 3 | Patients, duplicate detection, allergies/alerts, consent | Done (schema, register and update, duplicate detection, search and view, allergies and alerts, consent, archive and restore, Angular patient pages, role matrix test; 9 of 9 steps) |
| 4 | Appointments, schedules, check-in | Done (9 of 9 steps: schema and constraints, provider schedule API, free-slot availability, booking, reschedule/cancel/no-show, check-in, walk-ins, day queue, authorization matrix, immediate lock-out of deactivated accounts, and the Angular screens: day queue, booking/reschedule, walk-in, doctor schedules, role matrix and docs review). Assumption: each provider (a user with the Doctor role) has their own weekly hours, slot length and time off |
| 5 | Nursing assessment, consultations | Done (9 of 9: visits opened at check-in, nurse vitals and triage, doctor consultation with draft, completion lock and addenda, ICD-10 search, role matrix, Angular queue, vitals and consultation screens). Decisions: no separate in-triage state; the administrator has no access to clinical notes; completing a consultation does not add a charge (the accountant does that by hand until Phase 9 invoices) |
| 6 | Medical records timeline | Done: per-patient visit history (API, audited, role matrix) and a Visit history card on the patient page for people with clinical access. Decision: every doctor and nurse sees all completed notes for continuity of care; drafts stay private. Still open: break-glass access and a lab and prescription feed once Phases 7 and 8 exist |
| 7 | Laboratory | Done: 17-test catalogue, orders from the visit page, specimen collection, result entry with automatic LOW/HIGH flags, verification, cancellation, immutable verified results, Lab technician role, worklist screen, role matrix. Decisions: the entering technician may also verify (one-technician clinics); no automatic charge. Still open: amendments after verification, result feed in the patient history, printed result sheets |
| 8 | Pharmacy and inventory | Done: 20-medicine catalogue, batch stock with expiry and reorder flags, receive and adjust with reasons, prescriptions from the visit page with allergy warnings, FEFO dispensing that skips expired stock, concurrency-safe stock, Pharmacist role, screens, role matrix. Decisions: item-by-item dispensing; allergy is a warning, not a block; no automatic charge. Still open: controlled drugs, returns to stock, printed labels, reorder reports |
| 9 | Billing: charges, recorded payments, balance remaining (no payment gateway) | Partly built early: ledger, Accountant role, debtors and account screens (see ARCHITECTURE). Done: charges tied to visits, numbered receipts for payments (void mark when reversed), one numbered invoice per visit that freezes its charges, print-ready pages, visit picker. Decisions: invoice per visit; reversal after issue allowed and shown struck off. Still open: credit notes, automatic charges from consultations, labs and pharmacy |
| 10 | Reports and notifications | Done: summary report for a date range (activity, appointments, lab, pharmacy, money, stock alerts), in-app notifications for lab orders, verified results and prescriptions with a working bell, REPORT_READ for Administrator and Accountant. Decisions: reports are counts only; in-app first. Still open: email or SMS, scheduled or exported reports, per-doctor figures. Also built: staff Messages (inbox, sent, compose, reply, unread badges), replacing the placeholder |
| 11 | Hardening, deployment, backup drill | Built and tested locally (see below); first Railway deployment and the legal go-live items are open |

## Assumptions in force
No patient portal; manual billing records only: no online payment processing, no insurance claims; English only; ICD-10 diagnoses;
completed consultations are immutable (addenda only); FEFO stock deduction; no break-glass access yet.
Country: **Uganda** (decided). Hosting: **Railway** (decided). Insurance: undecided (assumed out of scope).

## Phase 1 checklist
- [x] Backend skeleton, Flyway baseline, error envelope, deny-by-default security
- [x] Frontend skeleton with Angular Material
- [x] Docker Compose, CI workflow
- [x] Country (Uganda) and hosting (Railway) confirmed; [ ] insurance still to confirm

## Phase 11 (built; deployment open)
- [x] Production profile (no Swagger, health only, no SQL in logs, graceful shutdown, trusted-proxy client address) with tests
- [x] Web image: nginx serves the app, forwards /api, strict CSP and security headers, no inline scripts (CI-checked)
- [x] Least-privilege database user for the running app; migrations as owner
- [x] Encrypted backup, restore script, restore drill with a recorded pass (docs/RUNBOOK.md)
- [x] CI builds the three images; Dependabot; npm audit
- [ ] First Railway deployment and a drill against the hosted database
- [ ] Legal basis for hosting outside Uganda (blocks real patient data)
- [ ] Web application firewall / extra rate limits on public paths

## Phase 12 (completion pass)
- [x] Highlighted table titles everywhere; search, filter and date range above every work list; CSV export of what is on screen
- [x] Header search (patients, doctors, screens); account menu; My account page with password change; Help, Privacy (draft) and Terms (draft) pages
- [x] Self-hosted fonts and a stricter CSP; nightly clean-up of old notifications; optional message retention
- [x] Export to Excel (.xlsx) and PDF as well as CSV; the Administrator can record payments (instalments) alongside the Accountant
- [x] Exports are recorded in the audit log; role changes take effect on the next request; daily cash-up and printable patient statement
- [x] Stronger offline password policy; remove a message from your own list
- [x] Default price list (UGX, editable by the Accountant), automatic charges for consultation, lab and medicine, credit notes for reversed charges; staff message history is kept forever by default. See DEFAULTS.md
- [ ] Clinic to review: the default prices, and the choices recorded in DEFAULTS.md (no insurance, no payment gateway, no email/SMS)
- [ ] Needs the clinic or a lawyer: legal basis for hosting abroad, data-controller registration, retention periods, final Privacy and Terms wording
- [ ] Automated browser end-to-end tests, load test, monitoring and alerts, user guide and staff training
