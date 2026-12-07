# Testing Strategy

## Backend
JUnit 5 with Testcontainers (real PostgreSQL 17). Unit, service, repository, controller and
authorization tests; ArchUnit for module boundaries. Run: `cd backend && ./mvnw verify`.

## Frontend
Component, service, form-validation and route-guard tests. Run: `cd frontend && npm test` (245 tests). Time-dependent screens (queue, booking) fix the clock with `vi.useFakeTimers({ toFake: ["Date"] })` so results do not depend on the day the tests run.

Billing tests (`billing/`): ledger rules (balance, overpayment, reference required, amount limits, single reversal, reversal of a reversal, reversal that would leave a credit), the debtors list and totals, the database refusing edits and deletes, six simultaneous payments against one debt (exactly one succeeds), audit rows without free text, and a role-by-endpoint matrix. Ledger cleanup in tests switches the append-only trigger off just long enough to delete.

Clinical tests (`clinical/`): a check-in (booked or walk-in) opens a visit; vitals validation with the field named; corrections keep the old reading; queue ordering by urgency; the database refusing edits to readings, completed notes, their diagnoses and addenda; only the visit's own doctor writing the note; stale versions refused; completion needs history, plan and a diagnosis and also completes the appointment; diagnosis search; audit rows without clinical text; and a role-by-endpoint matrix for all nine endpoints. Tests that check patients in must call `ClinicalTestSupport.clearVisits` before deleting appointments, patients or users.

Laboratory tests (`laboratory/`): the full order, collect, result, verify path with numeric results flagged against the range and written results flagged by the technician; no result before collection and numbers only for numeric tests; correction allowed until verification and the database then refusing changes and deletes; only the visit's own doctor ordering and only the ordering doctor cancelling, never after a result; stale versions refused; the worklist order (urgent first); audit rows without result values; and a role-by-endpoint matrix for all eight endpoints (the clinical matrix also checks the Lab technician cannot see clinical notes).

Pharmacy tests (`pharmacy/`): receiving with validation and duplicate batches; FEFO across batches with the batches used recorded; expired stock never dispensed and shown separately; insufficient stock changing nothing; two simultaneous dispenses of the last stock (exactly one succeeds, stock never negative); only the visit's own doctor prescribing and checks on the request; allergy warning without blocking; cancellation rules; the worklist; adjustments needing a reason; the database refusing negative stock, edits to the movement log and changes to dispensed items; audit rows without dosing text; and a role-by-endpoint matrix for all nine endpoints (the clinical and laboratory matrices also check the Pharmacist is excluded).

Invoice and receipt tests (`billing/InvoiceReceiptTests`): receipt numbers in order; a receipt showing the balance at that moment and printing identically after later entries; void receipts; charges refused for receipts; issue idempotence and role split; nothing to invoice; charges refused after issue; visit must belong to the patient; reversed lines struck off with the original total kept; visit list with invoice numbers; frozen invoices and audit rows without descriptions; database checks tying receipts to payments and visits to charges. The billing role matrix covers the four new endpoints.

Report and notification tests (`report/`, `notification/`): who may read reports; date validation; figures for a day and an empty past range; reversed payments leaving the totals; stock alerts; audit of report reads. Notifications: lab order to technicians only, verified result to the ordering doctor with no patient name, prescription to pharmacists, privacy between users, mark one and mark all read, sign-in required.

## End to end
Registration, booking, check-in, assessment, consultation, lab request and verification,
prescription and dispensing, invoice and partial payment.

**Built so far** (`e2e/`, Playwright with Chromium against a throwaway Docker copy of production, see `e2e/README.md`): nineteen journeys across eight roles, from first sign-in to the audit trail: staff, registration, walk-in, booking ahead, rescheduling and cancelling, vitals, consultation with the doctor's own fee, lab, prescribing, stock and dispensing, charges, instalments, reversing a payment, invoice, reports, and the role boundaries. **Still to add:** refunding credit on an overpaid account.

## Priority risk areas
Concurrent appointments, duplicate patients, concurrent stock deduction, unauthorized access,
payment calculation errors.

CI (`.github/workflows/ci.yml`) runs backend and frontend builds and tests on every push and PR.

## Authorization safety net
An architecture test fails the build if any REST endpoint (other than AuthController) lacks `@PreAuthorize`, so a new endpoint can never ship open to every signed-in user by accident. Per-role behaviour (administrator allowed; doctor, receptionist, nurse and a must-change-password administrator forbidden; anonymous 401) is covered for users, roles and audit endpoints.

A matrix test (`PatientAuthorizationMatrixTests`) lists every patient endpoint with the roles allowed to call it, and checks all four roles against all of them plus anonymous (401). Routes that take a body also have a URL-level permission rule in `SecurityConfig`, because `@PreAuthorize` runs after the body is validated; without it a forbidden caller would get a 400 listing what is wrong with the request instead of a 403. If you add a patient endpoint, add it to the matrix.

`AppointmentAuthorizationMatrixTests` does the same for the provider, schedule and appointment endpoints, and also checks that a new hire who has not changed their temporary password is refused everywhere and that a deactivated account loses access immediately with the token it already holds. Race tests (booking, moving and cancelling at the same moment) live in the booking and changes test classes.
