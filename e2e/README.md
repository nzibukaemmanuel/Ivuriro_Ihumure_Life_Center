# Browser end-to-end tests

A real browser (Chromium) drives the real system: the production images of the web app and the API, and a real
PostgreSQL, all started fresh in Docker with throwaway data. Nothing here touches real patients or the local
development database; the stack uses its own project name (`clinic-e2e`) and port 8088.

## Run them

```
cd e2e
npm install
npx playwright install chromium     # once
npm run all                         # fresh stack, run the tests, remove the stack
```

Or step by step: `npm run stack:up`, `npm test`, `npm run stack:down`. **Start from a fresh stack every run**:
the first test changes the administrator's password, so a second run on the same stack fails by design.
Building the images takes a few minutes the first time and seconds afterwards.

## What they cover (`tests/journeys.spec.ts`, in order, sharing one database)
1. The administrator's first sign-in forces a new password; the old temporary one is then refused.
2. The administrator adds a receptionist and an accountant.
3. The receptionist registers a patient and finds them again; Billing, Reports, Staff and the Audit log are
   hidden from the menu and their addresses send the receptionist back to the dashboard.
4. The accountant charges the patient, takes a part payment and sees the balance still owed.
5. The administrator adds a nurse, a doctor and a lab technician and gives the doctor working hours (through the
   API, all day every day, so a walk-in never depends on the time the tests run).
6. The receptionist adds the patient as a walk-in; the nurse takes vitals (and cannot start a consultation).
7. The doctor writes the consultation, picks a diagnosis, orders a malaria test, prescribes paracetamol and completes the note, typing his own fee (UGX 45,000) for this patient.
8. The lab technician records that the specimen was collected, enters the result and verifies it.
9. The pharmacist receives stock and dispenses the prescription (and cannot see Billing).
10. The accountant issues the visit invoice from the patient's account.
11. The receptionist books a follow-up for a later day; the queue opens on that day with the patient on it.
12. The receptionist moves the follow-up to another time, then cancels it with a reason.
13. The accountant sees the doctor's fee on the account (not a price-list amount), takes another instalment and reverses a wrong one.
14. The administrator opens Reports and sees the collected money and the cancelled appointment.
15. The administrator opens System status; a receptionist is not offered it and cannot open it.
16. The administrator finds every one of those actions in the Audit log, each by the right person.

Not covered yet: refunds of credit (an overpaid account), and the smaller screens of each role.

## Notes
- Account passwords must not contain any part of the email name (a security rule), so the test passwords do not.
- Reloading the page twice in quick succession signs you out (refresh-token reuse detection), so tests do not do that.
- On a failure, a screenshot and trace are saved under `test-results/` (`npx playwright show-trace <file>`).
