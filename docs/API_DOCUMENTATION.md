# API Documentation

Base path: `/api/v1`. Interactive docs (OpenAPI): `/swagger-ui.html`, spec at `/v3/api-docs`.
Both are disabled in production.

## Conventions
- JSON request/response DTOs; entities are never exposed.
- Pagination: `page`, `size`, `sort`. Filtering via query parameters.
- Errors use one envelope:

```json
{ "timestamp": "...", "status": 400, "code": "VALIDATION_FAILED",
  "message": "Request validation failed", "path": "/api/v1/...",
  "violations": [{ "field": "name", "message": "must not be blank" }] }
```

| Status | Meaning |
|---|---|
| 400 | Validation failed |
| 401 | Not authenticated |
| 403 | Authenticated but not permitted |
| 404 | Resource not found |
| 409 | Business rule violated (e.g. double booking) |

## Authentication (`/api/v1/auth`)
Access token: JWT, 15 minutes, sent as `Authorization: Bearer <token>`. Refresh token: HttpOnly,
Secure, SameSite=Strict cookie `cms_refresh`, path `/api/v1/auth`, 7 days, rotated on every use.

| Method and path | Auth | Purpose |
|---|---|---|
| POST /login | none | Body `{email, password}`. Returns `{accessToken, tokenType, expiresAt, mustChangePassword}` and sets the refresh cookie. |
| POST /refresh | cookie + header `X-CMS-Client` | Rotates the cookie, returns a new access token with current permissions. |
| POST /logout | cookie + header `X-CMS-Client` | Revokes the session, clears the cookie. Always 204. |
| POST /change-password | bearer | Body `{currentPassword, newPassword}`. Ends all sessions, returns a fresh session. |
| GET /me | bearer | Current user: id, email, fullName, roles, permissions. |

Status codes: 401 `INVALID_CREDENTIALS` (same message for wrong password, unknown email, locked or
disabled account), 401 `INVALID_REFRESH_TOKEN`, 403 missing `X-CMS-Client`, 409 `WEAK_PASSWORD` /
`INVALID_CURRENT_PASSWORD` / `PASSWORD_REUSED`, 429 `RATE_LIMITED` (with `Retry-After`).
A user flagged `mustChangePassword` receives a token with no permissions: only `/change-password`
and `/me` work until the password is changed.

## Users and roles
Permissions: `USER_READ`, `USER_WRITE`, `ROLE_READ` (all held by Administrator only for now).

| Method and path | Permission | Purpose |
|---|---|---|
| GET /users | USER_READ | Paged list. Query: `search` (email or name), `status` (ACTIVE or DISABLED), `role` (code), `createdFrom` and `createdTo` (yyyy-MM-dd, clinic time, both ends included), `page` (from 0), `size` (max 100), `sort` (email, fullName, createdAt, status, lastLoginAt). |
| GET /users/{id} | USER_READ | One user. |
| POST /users | USER_WRITE | Body `{email, fullName, temporaryPassword, roleCodes[]}` plus required `phone`, `nationalId`, `jobTitle`, `department` and optional `professionalLicenseNumber`. 201 with `Location`. The user must change the password at first login. |
| PUT /users/{id} | USER_WRITE | Body `{fullName, roleCodes[]}` plus the same identification fields (the first four required). The licence number is cleared if left out. |
| POST /users/{id}/deactivate | USER_WRITE | Disables the account and ends all its sessions. Idempotent. |
| POST /users/{id}/activate | USER_WRITE | Re-enables the account and clears any lockout. |
| POST /users/{id}/reset-password | USER_WRITE | Body `{temporaryPassword}`. Ends all sessions, forces a change at next login. 204. |
| GET /roles | ROLE_READ | Roles with their permission codes. |

Every user in a response carries `staffNumber` (assigned by the system, for example STF-000007), `phone` (stored as +256XXXXXXXXX), `nationalId` (14 letters and digits, upper-cased), `jobTitle`, `department` and `professionalLicenseNumber`. Search (`search`) also matches the staff number. Bad phone or National ID: 400 `VALIDATION_FAILED` naming the field.

Paged responses: `{content[], page, size, totalElements, totalPages}`.
Rules (409): `STAFF_NATIONAL_ID_TAKEN`, `STAFF_LICENSE_TAKEN`, `SELF_DEACTIVATION`, `SELF_ROLE_CHANGE`, `SELF_PASSWORD_RESET`, `LAST_ADMINISTRATOR`,
`USER_EMAIL_TAKEN`, `UNKNOWN_ROLE`, `ROLE_REQUIRED`, `WEAK_PASSWORD`, `DATA_CONFLICT`.
400: `VALIDATION_FAILED`, `INVALID_SORT`, `INVALID_PARAMETER`, `MALFORMED_REQUEST`.

## Patients
| Method and path | Permission | Purpose |
|---|---|---|
| POST /patients | PATIENT_WRITE | Register a patient. 201 with `Location`. |
| PUT /patients/{id} | PATIENT_WRITE | Replace the details. Body must carry the `version` last seen. |
| GET /patients | PATIENT_READ | Search and list (paged). Query: `search`, `status` (ACTIVE default, or ARCHIVED), `registeredFrom` and `registeredTo` (yyyy-MM-dd, clinic time, both ends included), `page`, `size` (max 100, default 20), `sort` (lastName, firstName, patientNumber, createdAt, dateOfBirth; default lastName then firstName). Each row includes `registeredAt`. |
| GET /patients/{id} | PATIENT_READ | Full record. Archived patients can be opened. |
| POST /patients/{id}/archive | PATIENT_ARCHIVE | Archive with a required `reason` (up to 300 characters, kept on the record, for example "Duplicate of IIL-000012"). 409 `PATIENT_ALREADY_ARCHIVED`. |
| POST /patients/{id}/restore | PATIENT_ARCHIVE | Bring an archived patient back. 409 `PATIENT_NOT_ARCHIVED`. |

Search: up to 5 words, every word must match somewhere in first, last or other names, patient number, National ID, or phone (any typed form: `0700123`, `+256700123456`, `700123`). Case-insensitive; `%`, `_` and quotes are plain text. List rows are summaries (no National ID or email); the full record has everything. Equal sort keys fall back to id, so paging is stable.

Body fields: `firstName`, `lastName`, `sex` (MALE, FEMALE, OTHER), `dateOfBirth` (required); optional `otherNames`, `dobEstimated`, `phone`, `alternativePhone`, `nextOfKinPhone` (any Ugandan format; stored as +256XXXXXXXXX), `email`, `nationalId` (14 letters and digits, upper-cased), `district`, `address`, `nextOfKinName`, `nextOfKinRelationship`, `bloodGroup`. Response adds `id`, `patientNumber` (IIL-000042), `ageYears`, `status`, `createdAt`, `version`.

Duplicate check on registration: an existing patient with the same phone and a similar name, or the same date of birth and a similar name (spelling variants and swapped name order match; a shared phone alone does not, because families share phones), stops the registration with 409 `POSSIBLE_DUPLICATE` and `details`: up to 5 matches (`id`, `patientNumber`, name, date of birth, district, masked phone, `status`, `reasons`). After the user confirms it is someone else, send the same request with `"confirmNotDuplicate": true`. Archived patients still count as matches.

Archiving is for duplicates and records entered by mistake; nothing is deleted. An archived patient disappears from default lists (use `status=ARCHIVED`), cannot be edited or have allergies or alerts changed until restored, keeps allergies, alerts and consent history, can still have consent withdrawn, and keeps blocking reuse of their National ID. Only administrators archive or restore. Audit: PATIENT_ARCHIVED, PATIENT_RESTORED (the reason text is not copied into the log).

Errors: 400 `VALIDATION_FAILED` (lists each bad field), 404, 409 `DUPLICATE_NATIONAL_ID`, `PATIENT_ARCHIVED`, `CONCURRENT_UPDATE` (someone saved first: reload and retry). Audit: PATIENT_REGISTERED, PATIENT_DUPLICATE_WARNING_OVERRIDDEN (number of matches only), PATIENT_UPDATED, PATIENT_VIEWED (every record opened: who, which patient, when), PATIENT_SEARCHED (filter names and result count, never the search words) (names of changed fields only, never values).

### Allergies and alerts
| Method and path | Permission | Purpose |
|---|---|---|
| GET /patients/{id}/allergies | PATIENT_READ | List: active first, then most severe. |
| POST /patients/{id}/allergies | ALLERGY_WRITE | Add (`substance`, `severity`, optional `reaction`, `notedOn`). |
| PUT /patients/{id}/allergies/{allergyId} | ALLERGY_WRITE | Change `reaction`, `severity`, `status` with the `version` last seen. |
| GET /patients/{id}/alerts | PATIENT_READ | List: active first. |
| POST /patients/{id}/alerts | ALLERGY_WRITE | Add (`category` CLINICAL, ADMINISTRATIVE or SAFETY; `message` up to 300). |
| PUT /patients/{id}/alerts/{alertId} | ALLERGY_WRITE | Change `message` and `active` with the `version` last seen. |

Severity: MILD, MODERATE, SEVERE, LIFE_THREATENING. Allergy status: ACTIVE, RESOLVED (can return to ACTIVE), ENTERED_IN_ERROR (final). Nothing is deleted and the substance cannot be edited: mark the wrong one entered in error and add the right one. Errors: 409 `DUPLICATE_ALLERGY` (same active substance, case-insensitive), `ALLERGY_ENTERED_IN_ERROR`, `PATIENT_ARCHIVED`, `CONCURRENT_UPDATE`. Receptionists and administrators can read but not write. Audit: ALLERGY_ADDED, ALLERGY_UPDATED (new status), ALERT_ADDED, ALERT_UPDATED (active flag): ids and enums only, never the substance or message text.

### Consent
| Method and path | Permission | Purpose |
|---|---|---|
| GET /patients/{id}/consents | PATIENT_READ | `current` (one entry per type: GRANTED, WITHDRAWN, DECLINED or NOT_RECORDED) and `history` (every decision, newest first). |
| POST /patients/{id}/consents | CONSENT_WRITE | Record a decision: `consentType` (DATA_PROCESSING, CROSS_BORDER_STORAGE), `granted` (false = refusal or withdrawal), `givenBy` (PATIENT, GUARDIAN, REPRESENTATIVE), `note`. Returns the updated summary. |

History only: there is no update or delete (PUT and DELETE return 405) and the database refuses to change or remove rows. A change of mind is a new entry. `note` is required when a guardian or representative consents (who and relationship). A patient under 18 cannot consent for themselves (400 on `givenBy`); this follows the Uganda Data Protection and Privacy Act as understood in SECURITY.md and must be confirmed with counsel. Repeating the current decision returns 409 `CONSENT_UNCHANGED`. Withdrawal is allowed on archived patients. Receptionists and nurses record; doctors and administrators read. Audit: CONSENT_RECORDED (type and outcome only, never the note).

General errors: unknown path 404 `NOT_FOUND`, wrong method 405 `METHOD_NOT_ALLOWED`, wrong content type 415 `UNSUPPORTED_MEDIA_TYPE`.

## Providers and schedules
A provider is an active staff member with the Doctor role. Times of day are clinic-local (Africa/Kampala); instants are ISO-8601 UTC.

| Method and path | Permission | Purpose |
|---|---|---|
| GET /providers | SCHEDULE_READ | Active providers `[{id, fullName}]`, in name order. |
| GET /providers/{id}/schedule | SCHEDULE_READ | `{provider, workingHours, timeOff}`. `workingHours` are blocks `{day, start, end, slotMinutes}` (day = MONDAY..SUNDAY, times `HH:mm`); `timeOff` lists only periods that have not ended. 404 if the id is not a provider. |
| GET /providers/{id}/availability?from=&to= | SCHEDULE_READ | Free slots for each clinic-local date from `from` to `to` inclusive (yyyy-MM-dd, at most 31 days): `{provider, days: [{date, slots: [{start, end}]}]}`. Every date in the range is listed; a day off, fully booked or already past has an empty `slots`. A deactivated provider offers nothing. |
| PUT /providers/{id}/working-hours | SCHEDULE_WRITE | Replaces the whole weekly schedule: `{blocks: [{day, start, end, slotMinutes}]}`. An empty list clears it. All-or-nothing: any problem leaves the old schedule untouched. |
| POST /providers/{id}/time-off | SCHEDULE_WRITE | `{startsAt, endsAt, reason?}`. Returns the entry plus `affectedAppointments`, the number of already booked appointments inside the period. Nothing is cancelled automatically; staff decide. |
| DELETE /providers/{id}/time-off/{timeOffId} | SCHEDULE_WRITE | Removes a time-off entry. 204. |

Hours rules (400 `VALIDATION_FAILED`, with fields such as `blocks[2].end`): known day, `HH:mm` times, end after start, `slotMinutes` 5 to 120, the block holds a whole number of slots, blocks on one day must not overlap, at most 28 blocks. Several blocks a day are allowed (for example a lunch break). Time off must end in the future, end after it starts and last at most a year. A deactivated provider cannot be changed (409 `PROVIDER_INACTIVE`).

A slot is free when it lies inside a working block, has not started yet, does not overlap time off, and does not overlap a SCHEDULED, CHECKED_IN or COMPLETED appointment (cancelled and no-show appointments free it). Missing or malformed query parameters answer 400 (`VALIDATION_FAILED` naming the parameter, or `INVALID_PARAMETER`).

Permission failures answer 403 before the body is validated. Receptionists, nurses and doctors read schedules; only administrators change them. Audit: WORKING_HOURS_REPLACED (block count), TIME_OFF_ADDED (affected count), TIME_OFF_REMOVED. Reasons are never copied into the audit log.

## Appointments
| Method and path | Permission | Purpose |
|---|---|---|
| POST /appointments | APPOINTMENT_WRITE | Book a slot: `{patientId, providerId, startsAt, reason?}`. `startsAt` must be the start of a free slot from the availability endpoint. 201 with `Location`; returns `{id, patient {id, patientNumber, fullName}, provider, startsAt, endsAt, status, source, reason, version}`. |
| GET /appointments?date=&providerId=&status= | APPOINTMENT_READ | One clinic day for the desk (`date` yyyy-MM-dd, default today in Kampala time; `providerId` and `status` optional). `{date, counts, entries, truncated}`: `counts` has every status (zero or more), `entries` are appointments ordered for the desk: patients waiting (CHECKED_IN) by arrival, then expected (SCHEDULED) by appointment time, then COMPLETED, NO_SHOW and CANCELLED. At most 500 rows (`truncated` says so). The read is audited. |
| POST /appointments/walk-in | APPOINTMENT_CHECKIN | A patient with no booking: `{patientId, providerId, reason?}`. Takes the provider's first slot today that is free and has not finished (one in progress counts) and is checked in at once (`source` WALK_IN). |
| POST /appointments/{id}/check-in | APPOINTMENT_CHECKIN | `{version}`. The patient has arrived. Only a SCHEDULED appointment dated today; early or late arrival on the day is fine. Afterwards it can no longer be moved, cancelled or marked no-show. |
| GET /appointments/{id} | APPOINTMENT_READ | One appointment. Recorded in the audit log, because it shows who is visiting. |
| POST /appointments/{id}/reschedule | APPOINTMENT_WRITE | Move to another free slot: `{version, providerId?, startsAt}` (omit `providerId` to keep the provider). Only a SCHEDULED appointment that has not started. |
| POST /appointments/{id}/cancel | APPOINTMENT_WRITE | `{version, reason}`; the reason is required and kept on the record. Only a SCHEDULED appointment. Frees the slot. |
| POST /appointments/{id}/no-show | APPOINTMENT_CHECKIN | `{version}`. Only a SCHEDULED appointment whose time has begun. Frees the slot but keeps the record that the patient did not attend. |

Booking errors (all 409 unless noted): `SLOT_NOT_AVAILABLE` (not a free slot: off the grid, outside hours, in the past, on time off or already taken), `SLOT_TAKEN` (someone else booked it a moment earlier), `PATIENT_ALREADY_BOOKED` (the patient has an appointment at that time with anyone), `PATIENT_ARCHIVED`, `PROVIDER_INACTIVE`. 404 for an unknown patient or provider; 400 names missing fields. Check-in and walk-in errors: `APPOINTMENT_NOT_TODAY`, `PATIENT_HAS_APPOINTMENT_TODAY` (a walk-in for someone who already has a scheduled or waiting appointment today: check that one in instead, so nobody is queued twice), `NO_SLOT_TODAY` (the provider has nothing left today: choose another provider), plus the booking errors above. Changing errors: `CONCURRENT_UPDATE` (the version is stale: someone changed it first, reload), `APPOINTMENT_NOT_SCHEDULED` (already cancelled, checked in, completed or a no-show), `APPOINTMENT_STARTED` (cannot move one whose time has passed), `APPOINTMENT_NOT_STARTED` (too early for a no-show), `NO_CHANGE`. Moving into a slot someone else takes at the same moment answers `SLOT_TAKEN`. Two people booking the same slot at the same moment get exactly one success; the database refuses the other. Receptionists and doctors book; nurses and administrators can only read. Audit: APPOINTMENT_BOOKED (patient, provider and start time ids, never the reason), APPOINTMENT_VIEWED, APPOINTMENT_RESCHEDULED (old and new time), APPOINTMENT_CANCELLED (never the reason) APPOINTMENT_NO_SHOW, APPOINTMENT_CHECKED_IN, WALK_IN_ADDED (patient and provider ids) and APPOINTMENTS_LISTED (which filters were used and how many rows, never names). Moving and cancelling: receptionists and doctors. No-show, check-in and walk-ins: receptionists and nurses, who run the front of the clinic on the day. Everyone who can read appointments can see the day queue.

## Billing (`/api/v1/billing`)
Manual record-keeping in whole Uganda shillings (UGX). No payment gateway and no insurance claims: the accountant records what was charged and what was received.
| Method and path | Permission | Purpose |
|---|---|---|
| GET /billing/debtors?page=&size= | BILLING_READ | Patients who owe, largest debt first: `{content: [{patientId, patientNumber, fullName, chargedUgx, paidUgx, balanceUgx, oldestChargeAt, lastPaymentAt}], page, size, totalElements, totalPages, totalOwedUgx}`. Patients who owe nothing are not listed. Audited (count only). |
| GET /billing/patients/{patientId} | BILLING_READ | One account: `{patient, chargedUgx, paidUgx, balanceUgx, entries, truncated}`. `entries` are newest first (at most 200); each has `{id, type, amountUgx, description, paymentMethod, reference, reversesId, reversed, recordedAt, recordedBy, visitId, receiptNumber, creditNoteNumber, automatic}`. Audited. |
| POST /billing/patients/{patientId}/charges | BILLING_WRITE | `{description, amountUgx}`. 201 with the entry. |
| POST /billing/patients/{patientId}/payments | BILLING_WRITE or PAYMENT_WRITE | `{amountUgx, method, reference?}` with `method` CASH, MOBILE_MONEY or BANK. 201 with the entry. A bill can be paid in instalments: each payment is separate, gets its own receipt, and lowers the balance, which is the limit for the next one. |
| GET /billing/patients/{patientId}/visits | BILLING_READ | The patient's visits, newest first: `[{id, arrivedAt, completed, invoiceNumber}]`. `invoiceNumber` is set once the visit has been invoiced. |
| GET /billing/entries/{entryId}/credit-note | BILLING_READ | Credit note for a reversed charge: `{clinic, creditNoteNumber, issuedAt, amountUgx, reason, chargeDescription, chargeRecordedAt, invoiceNumber, patient, issuedBy}`. 409 `NOT_A_CREDIT_NOTE` for anything but a charge reversal. Audited as BILLING_DOCUMENT_VIEWED. |
| GET /billing/cash-up?date=YYYY-MM-DD | BILLING_READ | End-of-day cash-up for one clinic day: `{date, cashUgx, mobileMoneyUgx, bankUgx, totalUgx, paymentCount, reversedUgx, refundedUgx, takers:[{id, name, cashUgx, mobileMoneyUgx, bankUgx, totalUgx, paymentCount}], payments:[{receiptNumber, paidAt, patientNumber, patientName, method, reference, amountUgx, receivedBy, reversed}]}`. Totals leave out payments that were later reversed (their sum is `reversedUgx`). 400 without `date`. Audited as CASH_UP_VIEWED (date and count). |
| GET /billing/patients/{patientId}/statement | BILLING_READ | Statement: `{clinic, patient, generatedAt, chargedUgx, paidUgx, balanceUgx, lines:[{at, kind, description, number, chargeUgx, creditUgx, balanceUgx}], truncated}`. Lines are in date order with the balance after each (the latest 1000 if there are more). Audited as BILLING_DOCUMENT_VIEWED. |
| POST /billing/patients/{patientId}/refunds | BILLING_WRITE | `{amountUgx, method, reference?, reason}`: hands back money out of the patient's credit (balance below zero). 201 with the entry (type `REFUND`). 409 `NO_CREDIT` or `REFUND_EXCEEDS_CREDIT`; a mobile money or bank refund needs `reference` (400). A refund cannot be reversed. Audited as REFUND_RECORDED; it comes off that day's cash-up. |
| GET /billing/prices/{priceId}/history | PRICE_READ | Past changes to one price, newest first (up to 100): `[{oldUgx, newUgx, changedAt, changedBy}]`. |
| GET /billing/prices | PRICE_READ | The price list: `[{id, kind (CONSULTATION, LAB, MEDICINE), refCode, label, unitLabel, priceUgx, updatedAt, updatedBy}]`. |
| PUT /billing/prices/{priceId} | PRICE_WRITE | `{priceUgx}` (whole UGX, 0 to 100,000,000; 0 stops the automatic charge for that item). Audited as PRICE_CHANGED (old and new amount). |
| GET /billing/entries/{entryId}/receipt | BILLING_READ | Receipt for a payment: `{clinic, receiptNumber, paidAt, amountUgx, method, reference, patient, receivedBy, balanceAfterUgx, voided}`. Built from the ledger each time, so reprinting gives the same figures; `voided` is true if the payment was reversed. 409 `NOT_A_PAYMENT` for a charge. Audited as BILLING_DOCUMENT_VIEWED. |
| POST /billing/visits/{visitId}/invoice | BILLING_WRITE | Issues the visit's invoice (`INV-000001` style number) from its charges and freezes the visit's charges. Issuing again returns the same invoice. 409 `NOTHING_TO_INVOICE` when the visit has no live charges. Audited as INVOICE_ISSUED (ids and total). |
| GET /billing/visits/{visitId}/invoice | BILLING_READ | `{clinic, invoiceNumber, issuedAt, issuedBy, patient, visitId, visitDate, lines:[{description, amountUgx, reversed, recordedAt}], totalUgx, issuedTotalUgx}`. `totalUgx` is what the live lines add up to; `issuedTotalUgx` is what was invoiced. They differ only if a charge was reversed afterwards. 404 if none issued. |
| POST /billing/entries/{entryId}/reverse | BILLING_WRITE | `{reason}`. Undoes a charge or a payment in full by adding a reversing entry; nothing is edited or deleted. 201 with the reversing entry (`type` CHARGE_REVERSAL or PAYMENT_REVERSAL). |

Invoices and receipts. A charge may carry an optional `visitId` (must be one of that patient's visits, else 400 on `visitId`). Once a visit is invoiced no more charges can be added to it (409 `INVOICE_ISSUED`). Every payment gets a receipt number (`RCT-000001` style) from a database sequence; numbers are never reused. Automatic charges: when a consultation is completed, a lab result is verified or a medicine is dispensed, the system adds a charge to that visit from the price list (medicines: unit price x quantity). Each carries a `source_ref` so it can only happen once, it is skipped when there is no price or the visit already has an invoice, and it never blocks the clinical action. Turn it off with `cms.billing.auto-charges=false` (`CMS_AUTO_CHARGES`). A wrong automatic charge is reversed like any other, which produces a credit note (`CN-000001` style number from a sequence, never reused). The clinic name, address and phone on documents come from `clinic.name`, `clinic.address`, `clinic.phone`.

Rules. The balance is never stored: it is charged minus paid, worked out from the ledger, with reversals taken off. An amount is a whole number from 1 to 100,000,000 (400, field `amountUgx`). Mobile money and bank payments need a `reference` (400, field `reference`). Conflicts (409): `PAYMENT_EXCEEDS_BALANCE` (a payment may not be more than is owed, so credit only arises when a paid charge is cancelled), `ALREADY_REVERSED`, `CANNOT_REVERSE_A_REVERSAL` (record a new charge or payment instead), `CANNOT_REVERSE_A_REFUND`. Reversing a charge that was already paid is allowed: the balance goes below zero, which means the patient is **in credit**, and the credit can be refunded. 404 for an unknown patient or entry. Everything that changes one patient's account is serialised, so two payments at the same moment cannot both pass the balance check. Roles: the Accountant reads and writes; the Administrator can read and record payments (PAYMENT_WRITE, including each instalment) but cannot add charges, reverse entries or issue invoices; receptionists, nurses and doctors have no access. Audit: CHARGE_ADDED, PAYMENT_RECORDED (method and amount), BILLING_ENTRY_REVERSED, BILLING_ACCOUNT_VIEWED and DEBTORS_LISTED record ids, amounts and methods only, never descriptions, reasons or names.

## Clinical: visits, vitals and consultations
Only people who treat patients see clinical data: nurses and doctors read (`CLINICAL_READ`); nurses record vitals (`TRIAGE_WRITE`); doctors write notes (`CONSULT_WRITE`). Administrators, receptionists and accountants get 403 on every endpoint below.
| Method and path | Permission | Purpose |
|---|---|---|
| GET /visits?date= | CLINICAL_READ | One clinic day (default today, Kampala time): `[{id, patient, provider, appointmentId, status, priority, chiefComplaint, arrivedAt, latest, version}]`. Patients still to be seen come first, most urgent first (EMERGENCY, URGENT, ROUTINE), then by arrival; finished visits last. At most 500. Audited (count only). |
| GET /visits/{id} | CLINICAL_READ | One visit with `history`, every nursing assessment newest first (`latest` is the current one). Audited. |
| POST /visits/{id}/assessments | TRIAGE_WRITE | Vitals and triage: `{temperatureC?, pulseBpm?, systolicMmhg?, diastolicMmhg?, respiratoryRate?, oxygenPercent?, weightKg?, heightCm?, painScore?, chiefComplaint, priority, note?}`. 201 with the visit. At least one measurement; blood pressure needs both numbers with top above bottom; ranges (temperature 30 to 45, pulse 20 to 250, and so on) only catch impossible values. BMI is worked out. The first assessment moves the visit to READY_FOR_DOCTOR. A correction is a new assessment; none is ever edited. |
| GET /visits/{id}/consultation | CLINICAL_READ | The doctor's note: `{status DRAFT or COMPLETED, history, examination, plan, diagnoses [{icd10Code, description, primary}], addenda [{body, addedAt, addedBy}], version, ...}`. 404 until started. Audited. |
| POST /visits/{id}/consultation/start | CONSULT_WRITE | Opens the draft and puts the visit IN_CONSULTATION. Only the doctor the visit belongs to (403 otherwise). 409 `NOT_TRIAGED` if the nurse has not recorded vitals, `VISIT_COMPLETED`. Starting twice returns the same note. |
| PUT /visits/{id}/consultation | CONSULT_WRITE | Save the draft: `{version, history?, examination?, plan?, diagnoses?}`; at most 10 diagnoses; a code, when given, looks like B50.9; one may be main (the first is main when none is marked). 409 `CONCURRENT_UPDATE` if `version` is stale, `CONSULTATION_COMPLETED` once completed. |
| POST /visits/{id}/consultation/complete | CONSULT_WRITE | `{version, feeUgx?}`. Needs history, plan and at least one diagnosis (400 names what is missing). Freezes the note, finishes the visit and marks the appointment completed. `feeUgx` (0 to 100,000,000) is the doctor's own fee for this patient: it replaces the price-list consultation charge; omit it to use the price list, 0 for no charge. |
| POST /visits/{id}/consultation/addenda | CONSULT_WRITE | `{text}`. Only on a completed note (409 `CONSULTATION_NOT_COMPLETE` otherwise), only by the visit's doctor. Dated, signed, permanent. |
| GET /diagnosis-codes?search= | CLINICAL_READ | Common outpatient ICD-10 diagnoses by code or name (at least 2 characters). Any other code or text can still be typed. |
| GET /patients/{id}/timeline | CLINICAL_READ | The patient's visits, newest first (cap 200): doctor, status, priority, complaint, headline vitals, note status, and diagnoses and addendum count once the note is completed. Another doctor's draft is shown only as "in progress". Each look is audited (ids and counts). |

Audit: VISIT_OPENED (patient and provider ids), VISITS_LISTED (count), VISIT_VIEWED, ASSESSMENT_RECORDED (priority), CONSULTATION_STARTED, CONSULTATION_SAVED, CONSULTATION_COMPLETED (number of diagnoses), CONSULTATION_VIEWED, ADDENDUM_ADDED. Complaints, readings, notes and diagnoses are never copied into the audit log.

## Laboratory
A test goes ORDERED, COLLECTED, RESULTED, VERIFIED (or ends CANCELLED). Every change sends the order's `version`; a stale one gets 409 CONCURRENT_UPDATE.

| Endpoint | Permission | Notes |
|---|---|---|
| GET /lab/tests | LAB_READ | The test catalogue: name, specimen, unit and normal range. |
| GET /lab/orders?status= | LAB_READ | The lab's work: open orders (default), urgent first then oldest first, or `status=VERIFIED` for the last 100 verified. |
| GET /visits/{id}/lab-orders | LAB_READ | Orders and results for one visit. |
| POST /visits/{id}/lab-orders | LAB_ORDER | `{testId, priority?, note?}`. Only the visit's own doctor, and only while the visit is open. |
| POST /lab/orders/{id}/collect | LAB_COLLECT | `{version}`. Nurse or technician records that the specimen was taken. |
| POST /lab/orders/{id}/result | LAB_RESULT | `{version, value, abnormal?, comment?}`. Needs the specimen collected first. A number is checked and flagged LOW, HIGH or NORMAL against the test's range; a written result is flagged ABNORMAL or NORMAL by the technician. Can be corrected until verified. |
| POST /lab/orders/{id}/verify | LAB_VERIFY | `{version}`. Makes the result final. |
| POST /lab/orders/{id}/cancel | LAB_ORDER | `{version, reason}`. Only the ordering doctor, and only before a result exists. |

## Pharmacy and stock
Stock is held in batches with an expiry date. Dispensing takes from the batch that expires first (FEFO) and never from expired stock. A prescription is PENDING, PARTIAL, DISPENSED or CANCELLED, and each medicine on it is dispensed on its own.

| Endpoint | Permission | Notes |
|---|---|---|
| GET /pharmacy/drugs | PHARMACY_READ | Every medicine with `onHand` (not expired), `expired`, `nextExpiry` and a `low` flag (on hand at or below the reorder level). |
| GET /pharmacy/drugs/{id}/batches | PHARMACY_READ | Batches with expiry, quantity received and on hand. |
| POST /pharmacy/stock/receive | PHARMACY_STOCK | `{drugId, batchNumber, expiryDate, quantity, supplier?}`. Expiry must be in the future; the same batch number cannot be received twice (409 BATCH_EXISTS). |
| POST /pharmacy/stock/batches/{id}/adjust | PHARMACY_STOCK | `{delta, reason}`. Reason required; cannot go below zero (409 STOCK_BELOW_ZERO). |
| GET /pharmacy/prescriptions?finished= | PHARMACY_READ | Prescriptions still to dispense (default, oldest first) or recently finished. |
| GET /visits/{id}/prescriptions | PHARMACY_READ | Prescriptions for one visit. |
| POST /visits/{id}/prescriptions | RX_WRITE | `{notes?, items:[{drugId, dose, frequency, durationDays, quantity, instructions?}]}`, 1 to 10 medicines. Only the visit's own doctor, while the visit is open. The response lists `allergyWarnings` when a medicine matches an active allergy; it warns but does not block. |
| POST /pharmacy/prescriptions/{id}/cancel | RX_WRITE | `{reason}`. Only the writing doctor, and only while nothing has been dispensed. |
| POST /pharmacy/prescription-items/{id}/dispense | PHARMACY_DISPENSE | Takes the whole quantity or nothing (409 INSUFFICIENT_STOCK). The response shows which batches were used. |

## Reports (`/api/v1/reports`)
| Endpoint | Permission | Notes |
|---|---|---|
| GET /reports/summary?from=&to= | REPORT_READ | Dates as `YYYY-MM-DD` in clinic time, both ends included, at most 366 days (400 on `from` or `to` otherwise). Returns `{from, to, activity:{newPatients, visits}, appointments:{total, scheduled, checkedIn, completed, cancelled, noShow}, lab:{ordered, verified, cancelled}, pharmacy:{prescriptions, itemsDispensed}, money:{chargedUgx, paidUgx, cashUgx, mobileMoneyUgx, bankUgx, outstandingUgx}, stock:{lowStock, expiringWithin30Days, expired}, doctors:[{id, name, patientsSeen, consultationsCompleted, labTestsOrdered, prescriptionsWritten}]}`. Counts and totals only, never a row about a patient; `doctors` lists clinicians with any activity in the range, busiest first. `paidUgx` is net of reversals; the by-method figures leave out reversed payments. `outstandingUgx` and `stock` are the position right now, not for the range. Audited as REPORT_VIEWED (dates only). |

## Notifications (`/api/v1/notifications`)
Every signed-in staff member has their own; no extra permission is needed, and everything is scoped to the caller.

| Endpoint | Notes |
|---|---|
| GET /notifications | `{items:[{id, kind, title, link, createdAt, read}], unread}`: the newest 50, newest first. |
| POST /notifications/{id}/read | 204. 404 if it is not yours (the same answer as for one that does not exist). |
| POST /notifications/read-all | 204. |

## Messages (`/api/v1/messages`)

Short staff-to-staff messages. Every signed-in person has them; no extra permission. Everything is scoped to the caller.

| Call | Result |
|---|---|
| GET /messages/inbox | Up to 100 received messages, newest first: `[{id, otherId, otherName (sender), subject, body, createdAt, read}]`. |
| GET /messages/sent | The same shape for messages you sent (`otherName` is the recipient; `read` is always true). |
| GET /messages/unread-count | `{unread}`: drives the header and sidebar badges. |
| GET /messages/people | Active colleagues you can write to: `[{id, name, role}]`, not including you. |
| POST /messages | `{recipientId, subject (max 150), body (max 2000)}` gives 201 and the message. 400 lists every problem (missing, too long, to yourself, to someone who is disabled or unknown). |
| POST /messages/{id}/read | 204. 404 unless you are the recipient. |
| DELETE /messages/{id} | 204. Removes the message from *your* inbox or Sent list; the other person keeps theirs, and the row is deleted once both have removed it. 404 for anyone else. |

Created automatically: a new lab order tells the active lab technicians; a verified result tells the doctor who ordered it ("abnormal" is added when the flag is not NORMAL); a new prescription tells the active pharmacists. The person who did the action is not told. Text is generic (test code, item count) and never names a patient; the link opens the visit, laboratory or pharmacy page.

## Export record (`/api/v1/audit-exports`)
| POST /audit-exports | any signed-in user | `{screen, format (csv, xlsx, pdf), rows}`; 204. Exports are made in the browser, so this only records that one happened: audited as DATA_EXPORTED with the screen, format and row count, never the contents. 400 for an unknown format or a screen name that is not lowercase letters, digits and hyphens. |

## Audit log
| Method and path | Permission | Purpose |
|---|---|---|
| GET /audit-logs | AUDIT_READ | Paged, read-only. Each entry carries `actorName` (the staff member's current name; null for system actions or removed accounts). Query: `actorId`, `action`, `entityType`, `entityId`, `from` (inclusive) and `to` (exclusive) as ISO-8601 instants, `page`, `size` (max 100, default 50), `sort=occurredAt,asc|desc` (default newest first). |
| GET /audit-logs/filters | AUDIT_READ | The actions, record types and staff (`id`, `name`) that appear in the log, for the screen's filter lists. |
| GET /system/status | AUDIT_READ | Health for the people who run the system: `schemaVersion`, `lastBackup` (`at`, `ageHours`, `sizeBytes`, `offsite`, or null), `last24Hours` counts (failed sign-ins, accounts locked, reused tokens, data exports), `activeStaff`, and `alerts` (`level` CRITICAL or WARN, `code`, `message`). Counts and times only. |

Entry: `{id, occurredAt, actorId, action, entityType, entityId, ipAddress, details}`; `details` is a JSON object
of ids and codes only. There is no endpoint to create, change or delete entries. 400: `INVALID_RANGE`, `INVALID_SORT`.

Recorded actions: LOGIN_SUCCEEDED, LOGIN_FAILED (details.reason), ACCOUNT_LOCKED, REFRESH_REUSE_DETECTED,
LOGOUT, PASSWORD_CHANGED, USER_CREATED, USER_UPDATED, USER_DEACTIVATED, USER_ACTIVATED, USER_PASSWORD_RESET,
AUDIT_LOG_VIEWED. Token refreshes are not recorded (too frequent to be useful). Later phases add clinical,
laboratory, pharmacy and financial actions through the same `AuditService`.

Further endpoints are documented here as each phase ships.
