# Record retention: decisions the clinic must make

The system never deletes medical records, the billing ledger or the audit log. That is the safe default, but keeping
personal health data forever is itself a risk. Uganda's Data Protection and Privacy Act, 2019 (section 18, "Retention of
records of personal data") and the 2021 Regulations expect personal data to be kept no longer than needed and then
destroyed or de-identified. **No Ugandan rule giving a number of years for clinical records could be confirmed** while
preparing this page, so the periods below are left blank on purpose. Ask the Ministry of Health records office, the
clinic's lawyer or the Personal Data Protection Office, and write the answer in the last column.

This page is a decision sheet, not legal advice. Do not treat any period seen elsewhere (other countries use 5 to 10 years
or more, and longer for children) as binding in Uganda.

| Record | Where it lives | What the system does today | Period decided (years) | Decided by / date |
|---|---|---|---|---|
| Patient registration and demographics | patients | Kept forever | | |
| Visits, vitals, consultation notes | visits, clinical notes | Kept forever | | |
| Children's and maternity records | same tables | Kept forever (many rules keep these longer, until adulthood) | | |
| Lab orders and results | lab tables | Kept forever | | |
| Prescriptions and dispensing | pharmacy tables | Kept forever | | |
| Invoices, receipts, credit notes, ledger | billing_entries | Kept forever; append-only. Tax and accounting law may set its own period | | |
| Audit log | audit_log | Kept forever; append-only | | |
| Staff messages | messages | Kept forever unless `CMS_RETENTION_MESSAGES_DAYS` is set | | |
| Notifications | notifications | Removed after 90 days read, 180 days unopened (`CMS_RETENTION_NOTIFICATIONS_DAYS`) | | |
| Backups | encrypted nightly dumps | Kept per the backup schedule in RUNBOOK.md | | |

## Things to settle with the answer

1. Whether the period runs from the last visit, the date of the record, or (for children) the 18th birthday.
2. Destroy or anonymise. Billing figures may be kept without names for reports, so anonymising is often enough.
3. Who approves a destruction run, and where the approval is recorded.
4. How backups are treated: a deleted record also sits in older backups until they expire.
5. A patient's own request to erase data, and when the law lets the clinic refuse because it must keep the record.

## What gets built once the periods are known

A retention job that is off until switched on, that first lists what is past its period for an administrator to approve, and
only then anonymises or removes it, writing each run to the audit log. Nothing is automated before the figures above are
filled in, because deleted medical records cannot be restored.
