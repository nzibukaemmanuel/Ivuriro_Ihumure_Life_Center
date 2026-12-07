# Security

## Decisions (defaults; confirm before production)
- Auth: 15-minute JWT access token plus rotating refresh token (HttpOnly cookie, stored hashed). Phase 2.
- Passwords: Argon2id, length-based policy, lockout, forced change on first login.
- Authorisation: granular permissions on roles, enforced server-side with `@PreAuthorize`.
- Audit: reads and writes of patient data go to the append-only `audit_log`; no PHI in `details`.
- No PHI in logs, URLs (opaque UUIDs) or SMS/email bodies.
- Secrets only via environment variables; `.env` is git-ignored.
- Rate limiting on login and sensitive endpoints (Phase 2).
- Nightly encrypted backups with periodic restore drills (Phase 11: done, see RUNBOOK.md).

## Implemented (Phase 2, steps 1-4)
- Argon2id hashing; length-based password policy; first-login forced password change.
- Lockout: 5 consecutive failures lock the account for 15 minutes. Every login failure returns one
  generic 401, and unknown emails cost the same hashing time as real ones (no user enumeration).
- Access JWT (HS256, 15 min) carries only user id and permission codes. The signing secret must be
  32+ characters or the application will not start.
- Refresh tokens: 256-bit random, stored only as SHA-256 hash, rotated on each use. Presenting an
  already-used token revokes the whole session family (theft response). Deactivated users cannot refresh.
- Cookie hardening: HttpOnly, Secure, SameSite=Strict, path-scoped. Cookie endpoints also require the
  custom header `X-CMS-Client`, which a cross-site page cannot send without a CORS preflight.
- Rate limiting (Bucket4j, per client IP): login 10/min, refresh 30/min. In-memory per instance;
  use a shared store if several backend instances run. Behind a proxy, make the container see the real
  client address; never trust a raw X-Forwarded-For.
- Permissions in a token can lag a role change by up to 15 minutes (refresh re-reads them).

## Implemented (Phase 2, step 5)
- Every user and role endpoint is permission-checked on the server (`@PreAuthorize`); tests prove
  Nurse, Doctor, Receptionist and a not-yet-activated administrator are refused on every one.
- Accounts are deactivated, never deleted. Deactivation and password reset end all sessions in the same
  database transaction as the change.
- An administrator cannot deactivate, re-role or reset the password of their own account, and the last
  active administrator cannot be deactivated or demoted (row locks make this race-safe).
- List endpoints cap the page size at 100 and only sort by an approved field list.
- Search treats `%` and `_` literally. Responses never contain password material.
- A role change reaches a signed-in user within 15 minutes, at their next token refresh.

## Implemented (Phase 2, step 6)
- Append-only audit log: the database rejects UPDATE, DELETE and TRUNCATE on it (trigger), and the API
  offers read access only. There are no foreign keys, so user records can change without touching history.
- Audit rows are written in the same transaction as the action (fail closed: no audit row, no action).
- Entries hold ids, codes and the caller IP only. Tests assert that emails, passwords and tokens never appear.
- Reading the audit log is itself audited (filter names only, not values).
- Audit SQL uses named parameters; filter values and the sort direction cannot alter the statement.

## Implemented (Phase 2, step 8: browser client)
- The access token is kept in memory only, never in localStorage or sessionStorage; the refresh token is an HttpOnly cookie that scripts cannot read.
- The token is sent only to this application API, never to other origins.
- Simultaneous expired-token calls share one refresh, so rotation never looks like token theft.
- Failed sign-in shows one generic message and does not reveal whether an email exists.
- A user on a temporary password can reach only the change-password page until it is changed.

## Implemented (Phase 3, patient records)
- Opening a patient record and searching the list are audited (who, which patient, when). The audit row is written in the same transaction, so a read that cannot be recorded does not happen. Search words are never stored.
- List rows hide the National ID and email; only opening one record shows everything.
- Duplicate warnings show a masked phone and no National ID.
- Consent is an append-only history enforced by the database (no update, delete or truncate). A parent or guardian must consent for a patient under 18, and must be named. Withdrawal stays possible after archiving.
- Optimistic versioning stops two staff silently overwriting each other.
- Permissions on patient and user write routes are checked twice: by URL rule (so a forbidden caller gets 403 before any body validation) and by `@PreAuthorize`.

## Implemented (Phase 4, appointments)
- A signed access token is honoured only while its account is active. Every request checks the account (one primary-key lookup), so deactivating a member of staff locks them out at once instead of up to 15 minutes later. A test signs in, deactivates the account and replays the same token (401).
- Known limit: a change of someone's roles still takes effect when their current token expires (at most 15 minutes), because permissions travel inside the token. Deactivation is immediate; re-roling is not. If that is too slow, add a role-version claim.
- Listing the day queue and opening an appointment are audited (filters and counts, never names or visit reasons).
- Every appointment endpoint is covered by one role-by-endpoint test, including a new hire who has not yet changed their temporary password (refused everywhere) and anonymous callers (401).
- Booking, moving and walk-ins cannot double-book even under concurrent requests: the database refuses overlaps and the API turns that into a specific message.
- Decision to confirm: administrators can read appointments (patient name and the visit reason shown in the queue) for operational oversight. If administrators should not see visit reasons, hide that field for them.

### Staff identification
- A staff member's National ID is personal data. Only administrators (USER_READ) can see it; it is not shown in the staff list or searchable, and audit records hold ids only, never the number.
- National ID and licence number are unique across accounts, so one person cannot hold two accounts under the same identity.

### Phase 4 role matrix (what each role can do with appointments)
| Capability | Administrator | Receptionist | Nurse | Doctor |
|---|---|---|---|---|
| View day queue and appointments | yes | yes | yes | yes |
| Book, reschedule, cancel | no | yes | no | yes |
| Check in, mark no-show, add walk-in | no | yes | yes | no |
| View doctors' schedules | yes | yes | yes | yes |
| Edit working hours and time off | yes | no | no | no |

Enforced by the server (URL rule plus `@PreAuthorize`) and proved by the role-by-endpoint tests; the Angular screens only hide buttons.

### Billing role matrix (the Accountant is in charge of patient accounts)
| Capability | Administrator | Accountant | Receptionist | Nurse | Doctor |
|---|---|---|---|---|---|
| See who owes and any patient's account | yes | yes | no | no | no |
| Add a charge, record a payment, reverse an entry | no | yes | no | no | no |

Money records cannot be edited or deleted, only reversed with a reason, and the database enforces that. Every charge, payment, reversal and account look-up is audited. The administrator can oversee but cannot change money, so one person cannot both alter accounts and approve them. Enforced by URL rule plus `@PreAuthorize` and proved by the billing role-by-endpoint tests.

### Administrator and patient registration
Decision (Dec 2026): the Administrator holds PATIENT_WRITE so the person running the clinic can register patients and fix details; this was previously read and archive only. Allergies, alerts and consents remain with clinical staff. Registering and editing are audited as before. Revisit if the Administrator role is ever given to someone who should not create medical records.

### Reports and notifications
Reports need REPORT_READ (Administrator and Accountant only) and return counts and totals, never a row about a person. Reading one is audited with its dates. Notifications are private to their owner: marking another person's notification answers 404, so its existence is not revealed. Notification text carries no patient name or result, only a generic title and a link, because the bell is visible on a shared screen. Messages are private to their two people: the inbox and sent lists are filtered by the signed-in user, and marking a message read answers 404 unless you are the recipient. Messages go only to active staff. Sending is audited with ids only (never the subject or text), and the screen tells people to keep patient details in the chart, because messages are not part of the medical record. Open: retention and deletion of old messages, and attachments (not offered). Open: email or SMS delivery (would need the outbox and a provider decision), and retention of read notifications.

### Invoices and receipts
Issuing an invoice needs BILLING_WRITE (Accountant only); viewing receipts and invoices needs BILLING_READ (Accountant and Administrator). The issue endpoint is guarded at URL level as well, so it answers 403 before anything else. Invoices are frozen by database trigger and numbers come from sequences, so a receipt or invoice number cannot be edited or reused. Audit rows hold ids, kind and totals only. Decision: a charge reversed after issue is shown crossed out on the invoice with the original total kept beside it, rather than blocking the reversal. Open: credit notes, and an invoice per patient rather than per visit.

### Pharmacy role matrix
| Capability | Administrator | Receptionist | Nurse | Doctor | Accountant | Lab technician | Pharmacist |
|---|---|---|---|---|---|---|---|
| See medicines, stock and prescriptions | no | no | yes | yes | no | no | yes |
| Write or cancel a prescription | no | no | no | yes, own patients only | no | no | no |
| Dispense | no | no | no | no | no | no | yes |
| Receive stock, adjust a batch | no | no | no | no | no | no | yes |

Stock can only change through single atomic statements that cannot take a batch below zero, serialised per medicine, so two pharmacists dispensing the last stock at the same moment cannot both succeed (tested). The movement log is append-only and every adjustment needs a reason. Audit rows hold ids, drug codes and quantities, never dosing or notes. Decision: a possible allergy is a warning to the doctor, not a block. Open: controlled-drug registers, returns to stock, and partial quantity dispensing.

### Laboratory role matrix
| Capability | Administrator | Receptionist | Nurse | Doctor | Accountant | Lab technician |
|---|---|---|---|---|---|---|
| See orders and results | no | no | yes | yes | no | yes |
| Order a test, cancel own order | no | no | no | yes, own patients only | no | no |
| Record specimen collected | no | no | yes | no | no | yes |
| Enter a result | no | no | no | no | no | yes |
| Verify a result | no | no | no | no | no | yes |

Verified results and cancelled orders are frozen by the database, and orders are never deleted. Decision: the person who entered a result may also verify it, because a small clinic may have one technician; both people are recorded on the order. Results and notes never appear in the audit log, only ids, the test code and the flag. Open: a formal amendment trail for correcting a verified result, and two-person verification for larger clinics.

### Clinical role matrix (visits, vitals, consultations)
| Capability | Administrator | Receptionist | Nurse | Doctor | Accountant |
|---|---|---|---|---|---|
| See the clinic queue, vitals and notes | no | no | yes | yes | no |
| Record vitals and triage | no | no | yes | no | no |
| Write, complete and add addenda to a note | no | no | no | yes, only for their own patients | no |

Clinical notes are the most sensitive data in the system, so access is limited to the treating team: administrators are deliberately excluded. A completed note cannot be changed by anyone, including the database owner's application account (triggers refuse it); corrections are signed, dated addenda. Vitals are append-only for the same reason. Every read and write is audited with ids only, never clinical text. Opening a visit's note is itself recorded. Open: break-glass access for emergencies, and who may read a note written by another doctor (decided for now: any doctor or nurse may read completed notes through the patient history, each read audited; drafts are never shown to others).

### What a person may do is read from their roles on every request
The access token says who the person is; the permissions used to allow or refuse a request are read from their roles as they are at that moment. Taking a role away, or giving one, works on the very next request instead of when the token expires or at the next sign-in. The cost is one extra lookup per request.

### Exports, retention and search (Phase 12)
Export of a list (Excel, PDF or CSV, chosen from one Export menu) saves exactly the rows on screen, made in the browser from data the person was already allowed to see; the file itself is never sent to the server, but the app tells the server each time (screen, format and row count, never contents) and that is kept in the audit log as DATA_EXPORTED. CSV cells that could run as spreadsheet formulas are neutralised, and the Excel writer stores every cell as plain text or a number, never a formula. The PDF library loads only when a PDF is requested. Fonts are served from the clinic's own address, so no browser contacts another site. The header search finds only what the person may open: patients need PATIENT_READ, doctors need APPOINTMENT_READ, screens follow the menu rules. Notifications are cleaned up nightly (read after 90 days, never-opened after 180); messages are kept unless `cms.retention.messages-days` is set, which is the clinic's decision. Each person can remove a message from their own list; removing it for both deletes it. Staff can change their own password from My account (other sessions are signed out); there is no emailed reset because there is no email provider, so a forgotten password is reset by an administrator.

### Production hardening (Phase 11)
The live system runs the `prod` profile: no API documentation, health only, no SQL or bound values in logs, graceful shutdown, and the client address believed only from the front web server on a private address (so the login rate limit cannot be dodged with a fake header). The browser talks to one origin: nginx serves the app and forwards `/api`, and sends a Content-Security-Policy that allows only its own scripts (no inline scripts), HSTS, nosniff, frame denial and no referrer; CI fails if an inline script appears in the built page. The running application uses a database user that can read and write rows but cannot change or delete the audit log or consent history and cannot alter the schema; migrations run as a separate owner. Backups are AES-256 encrypted with a passphrase held outside the host, copied off-site, and restore-tested (RUNBOOK.md). Dependabot and `npm audit` run weekly and on every push. Still open: a web application firewall in front of the web service, and the legal basis for hosting outside Uganda.

### Phase 4 decisions still open
1. Should administrators see the visit reason in the queue? (Currently yes.)
2. Should a check-in be undoable? (Currently no.)
3. Should doctors edit their own schedule? (Currently administrators only.)
4. Role changes apply when the token expires (up to 15 minutes); add a role-version claim if that is too slow.
5. The Angular screens have only been tested with simulated HTTP; a live browser run-through is still to do.

## Open items
- Rate limiting is per instance (in memory). The client address now comes from the front web server (see Production hardening); if more than one backend instance ever runs, move the counters to a shared store.
- Password policy is offline (length 12 to 128, a short common list, passwords made only of easy words, keyboard and alphabet runs, the email name). A breached-password service lookup would send data out and is not used.
- Country: **Uganda**. The Data Protection and Privacy Act, 2019 applies. Points to confirm with a Ugandan lawyer before go-live (this is a working summary, not legal advice):
  - Registration of the clinic as a data controller with the Personal Data Protection Office.
  - Lawful basis and explicit consent for health data (special personal data), and patient rights to access and correct their data.
  - **Cross-border transfer:** Railway hosts outside Uganda. The Act limits processing or storing personal data abroad unless the destination has adequate protection or the person consents. Options: record consent at registration, choose the closest suitable Railway region, or host in-country later.
  - Retention periods for medical records, and breach notification duties.
  - Ministry of Health record-keeping requirements.
- Legal/compliance review required before go-live.
