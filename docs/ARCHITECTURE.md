# Architecture

## Style
Modular monolith, one deployable. Backend packaged by business domain under `com.clinic.cms`:
`auth, user, patient, appointment, consultation, medicalrecord, laboratory, pharmacy,
inventory, billing, report, notification`, plus `common` (error handling, security, paging, audit).

Each module has four layers:
- `api` - controllers and request/response DTOs (no business logic)
- `application` - services and transaction boundaries; the only layer other modules may call
- `domain` - entities and business rules
- `infrastructure` - repositories, mappers, external clients

`ArchitectureTest` (ArchUnit) enforces: `api` must not depend on `infrastructure`;
`domain` must not depend on `api`. More rules are added as modules gain code.

## Decisions
| Decision | Reason |
|---|---|
| Flyway owns the schema; Hibernate `ddl-auto=validate` | Reviewable, repeatable migrations |
| `open-in-view=false` | No lazy loading from controllers |
| Deny-by-default security | Every endpoint needs authentication unless allow-listed |
| Notification outbox table (only if email or SMS is added) | Reliable retries without a message broker |
| ArchUnit (only addition to the stack) | Stops module boundaries eroding silently |
| Nullable `clinic_id` on core tables (from Phase 2) | Cheap future multi-clinic support |

## Frontend
Angular standalone components, lazy-loaded features: `core/` (auth, interceptors, guards, API),
`shared/` (reusable UI), `layout/` (shell), `features/<module>/`.

## Frontend UI (implemented)
- Design source: the approved dashboard mockup (sidebar, header, stat cards, appointments, chart,
  quick actions, patients, doctor availability, activity, footer).
- `layout/shell` composes `layout/sidebar` and `layout/header` around the routed page; narrow screens
  turn the sidebar into an overlay. Navigation entries live in `layout/nav-items.ts`.
- `features/dashboard` renders the page from typed placeholder data (`dashboard.data.ts`), to be
  replaced by API calls as backend phases ship (it now starts empty, with no sample figures). Sections without a backend yet route to `features/placeholder`.
- `shared/charts` (sparkline, area chart) are hand-drawn SVG, so no charting library is needed.
- Design tokens (colours, font) are CSS variables in `src/styles.scss`. Fonts: Inter and Material Symbols
  load from Google Fonts for now; self-host them before production (health data pages should not call third parties).

## Frontend authentication (implemented)
- Access token is held in memory only; the refresh token is an HttpOnly cookie. On start-up the app tries one refresh to resume the session.
- `authInterceptor` adds the bearer token to `/api/` calls only. On a 401 it refreshes once and retries; simultaneous 401s share a single refresh, because the server rotates refresh tokens and a second parallel use would be treated as theft.
- Guards: `authGuard` (shell), `guestGuard` (login), `sessionGuard` (forced password change).
- `ng serve` proxies `/api` to `localhost:8080` (`frontend/proxy.conf.json`), so the browser sees one origin and no CORS is needed.

## Frontend patients (implemented)
- `features/patients/`: list, register/edit form, detail page with allergy, alert and consent panels. Routes are lazy and each is guarded by the permission it needs; buttons are hidden by permission too, but the server is the real gate.
- Route parameters reach components as signal inputs (`withComponentInputBinding()`).
- `describeError` turns any HTTP failure into a friendly sentence and never shows raw server text for 5xx errors.
- Duplicate warning: a 409 `POSSIBLE_DUPLICATE` lists matches; "register anyway" resends with `confirmNotDuplicate`. Changing any field clears the warning because the matches are then stale.
- Edits send the version they loaded; a stale save shows the server's "changed by someone else" message.

## Frontend appointments (implemented)
- `features/appointments/`: day queue (`/appointments`), booking and reschedule (`/appointments/new`, `/appointments/:id/reschedule`), walk-in, and doctor schedules (`/doctors`).
- All times are shown in clinic time (Africa/Kampala) through `core/clinic-time.ts`, whatever the browser's own time zone; instants are sent to the server as UTC.
- Only free times reported by the server are offered. If someone else takes one first, the server's 409 is explained in words and the free times are reloaded.
- Every change sends the version the screen loaded; after any failed action the queue reloads so staff see what is true now, and the explanation stays on screen.
- Status filter chips work on the loaded day, so counts stay correct. There is no polling: staff press Refresh.
- Buttons follow permissions (check-in/no-show: `APPOINTMENT_CHECKIN`; book/move/cancel: `APPOINTMENT_WRITE`; schedule editing: `SCHEDULE_WRITE`); the server remains the real gate.
- Adding time off that overlaps booked visits does not touch them; the screen warns how many are affected so staff can contact patients.

## Clinical (Phase 5)
- Backend `clinical` module: `Visit`, `NursingAssessment`, `Consultation` (with diagnoses) and `ConsultationAddendum`. A visit opens inside the check-in transaction: the appointment module publishes `PatientArrived` (which carries the visit reason, kept out of the audited `AppointmentEvent`) and the clinical module listens, so appointments never depend on clinical. Completing a note asks the appointment module to mark the appointment completed through its application API.
- Rules live in the database as well as the code: a completed note and its diagnoses are frozen by trigger, assessments and addenda are append-only, and an appointment can have only one visit.
- Frontend `features/clinical/`: `/visits` (queue; nurse "Take vitals", doctor "See patient") and `/visits/:id` (the patient's allergies and alerts, vitals panel, consultation panel). The page needs `CLINICAL_READ`; the forms appear only for `TRIAGE_WRITE` (vitals) and for the visit's own doctor with `CONSULT_WRITE` (note). Completing asks for confirmation, saves what is on screen, then locks the note.

## Theme
- Light and dark appearance, switched from the header button and remembered per device (first visit follows the computer setting). Components use only the colour tokens in styles.scss; the dark theme is a second set of values under data-theme=dark on the page. Receipts, invoices and printouts always stay on white.

## Dashboard
- The home screen loads real data and shows each block only to people who hold the permission for it (appointments, patients, doctors, clinic queue, month-to-date report, notifications as recent activity). Headline cards and shortcuts follow the same rule, so a nurse never sees money and an accountant never sees the clinic queue. It calls the existing endpoints; there is no dashboard-specific API.

## Reports and notifications (Phase 10)
- `report` module: `ReportService` is the one place allowed to read across other modules' tables, and only to count and add up (a decision, to avoid a reporting API in every module). One endpoint, `/reports/summary`.
- `notification` module: `NotificationListener` turns lab and pharmacy events into rows in `notifications`, in the publisher's transaction, so a notification exists exactly when the action did. The header bell polls once a minute and opens a panel; choosing one marks it read and goes to its link.
- `message` module: staff-to-staff messages (inbox, sent, compose, reply). Plain JDBC service scoped to the signed-in user. The header mail icon and the sidebar entry both show the unread count, refreshed every minute with the notification bell. Sending publishes `MessageEvent.Sent` for the audit module.
- The earlier idea of an outbox table is not needed for in-app notifications. It stays as the plan if email or SMS is added.

## Invoices and receipts (Phase 9)
- Billing stays an append-only ledger. A charge can point at a visit (checked through `VisitLookup`, never by reading clinical tables); a payment gets a receipt number from the database. `BillingService` builds `ReceiptView` and `InvoiceView` from the ledger on request, so nothing printed is stored twice; only the issued invoice record (number, visit, total) is kept, frozen.
- Frontend: `/billing/receipts/:id` and `/billing/invoices/:visitId` are print-ready pages; a global `@media print` rule hides the sidebar, header and footer. The account page adds a visit picker to the charge form and kebab items "Print receipt", "Issue invoice" and "View invoice".

## Pharmacy (Phase 8)
- Backend `pharmacy` module: prescriptions, batch stock and dispensing. All SQL lives in `PharmacyStore` (JdbcClient) so stock changes are single atomic statements; `PharmacyService` holds the rules (own-visit doctor, FEFO allocation, expiry, allergy warnings). It reaches visits through `VisitLookup`, patients, allergies and staff through their application APIs. Billing is not automatic.
- Frontend `features/pharmacy/`: `/pharmacy` (medicines waiting to be dispensed, kebab menu with Dispense), `/pharmacy/stock` (levels, batches with expiry, receive and adjust) and a "Prescriptions" card on the visit page where the visit's doctor builds and sends a prescription. Not built yet: printed labels, returns, controlled-drug register, reorder reports.

## Laboratory (Phase 7)
- Backend `laboratory` module: `LabTest` (catalogue), `LabOrder` (one per test per visit, carrying collection, result and verification). It reaches visits only through `clinical.application.VisitLookup` and patients and staff through their application APIs. Billing is not automatic: the accountant adds a charge by hand.
- Frontend `features/laboratory/`: `/laboratory` (the lab's worklist with a kebab menu per order: specimen collected, enter or correct result, verify) and a "Lab tests" card on the visit page where the visit's doctor orders and cancels tests. Not built yet: printed result sheets, a result feed in the patient history, amendments after verification.

## Billing (implemented early, ahead of Phase 9)
- Backend `billing` module: an append-only ledger (`billing_entries`) with the balance derived on read. It reaches patient names only through the patient module's `PatientLookup` and staff names through `StaffDirectory`; it never reads their tables. Changes to one patient's account take a per-patient advisory lock inside the transaction.
- Frontend `features/billing/`: `/billing` (total owed, who owes, find any patient) and `/billing/patients/:id` (charged, paid, owed; add a charge; record a payment; history with reversal). Routes use `permissionGuard('BILLING_READ')`, the sidebar item and the "Billing" button on a patient's page show only to holders of `BILLING_READ`, and the forms and Reverse buttons appear only for `BILLING_WRITE`.
- Not built yet: invoices tied to visits, printable receipts, aging buckets, exports.

## Frontend staff accounts (implemented)
- `features/users/`: staff list (`/users`), add (`/users/new`) and edit (`/users/:id/edit`). Routes use `permissionGuard('USER_READ' | 'USER_WRITE')` and the sidebar shows "Staff" only to holders of `USER_READ`. Only the Administrator holds these permissions; the server enforces this regardless of what the screens show.
- Creating an account suggests a random temporary password (shown once after creation, to hand over in person). The new person must change it at first sign-in.
- An administrator cannot deactivate or reset their own account (the server refuses too), and the last active administrator cannot be removed.

## Table row actions
Every table ends with an "Action" column holding a kebab menu (`shared/ui/row-menu.ts`). Each screen builds the menu items from the signed-in user's permissions (`menu(row)`), and a row with no permitted action shows no button. The menu is a convenience only: the backend still enforces every permission.
