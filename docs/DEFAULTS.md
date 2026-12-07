# Defaults chosen for the clinic

These are starting choices, so the system works end to end on day one. Each can be changed later; this page says where.

| Area | Default | How to change it |
|---|---|---|
| Currency | Uganda shillings (UGX), whole numbers only | Fixed in the system |
| Prices | Consultation 15,000; lab tests 5,000 to 15,000; medicines priced per unit (tablet, bottle...) | Billing > Price list (Accountant). Changes are audited. Prices nobody has set yet are flagged "starting default" with a count at the top; Save a real price, or Confirm to accept the default as it stands |
| Doctor's own fee | When completing a note the doctor may type the fee for that patient (UGX). It replaces the price-list consultation price for that visit; empty uses the price list, 0 means no charge. The Accountant then records what is actually paid, in instalments if needed | Fee box in the "Complete note" step |
| Automatic charges | On: finishing a consultation, verifying a lab result and dispensing a medicine each add a charge to the visit | Set an item's price to 0 to stop charging for it, or set `CMS_AUTO_CHARGES=false` to switch all of it off |
| Invoiced visits | Once a visit has an invoice nothing more is charged to it automatically | Fixed (invoices are frozen) |
| Wrong charge | Reversed by the Accountant with a reason; this produces a numbered credit note (CN-000001) | Billing > patient account > Reverse entry, then Print credit note |
| Payment | Recorded by hand by the Accountant or the Administrator: cash, mobile money or bank, with a receipt (RCT-000001) each time, so a bill can be paid in instalments. The balance and the Reports page (collected, outstanding) update straight away. No payment gateway | A gateway is a separate piece of work once the clinic picks a provider |
| Insurance | Not supported: every patient is self-pay | Separate piece of work once insurers and their rules are known |
| Email and SMS | Not used. Staff are told in the app (notifications and messages). Forgotten passwords are reset by the Administrator | Needs a provider chosen, and its keys, before it can be built |
| Notification retention | Read after 90 days, never-opened after 180 days are removed | `CMS_RETENTION_NOTIFICATIONS_DAYS` |
| Staff message history | Kept forever (a person removing a message only hides it from their own list) | `CMS_RETENTION_MESSAGES_DAYS` (a number of days removes older messages) |
| Medical records, billing ledger, audit log | Kept; never deleted by the system | Retention periods are a legal decision for the clinic: fill in [RETENTION.md](RETENTION.md) |
| Hosting and backups | Railway, encrypted nightly backups, restore drill documented in RUNBOOK.md | DEPLOYMENT.md |

Still for the clinic or a lawyer, not decided here: the real prices, how long medical and billing records must be kept, the legal basis for hosting data abroad, registration as a data controller, and the final Privacy and Terms wording (current pages are drafts).
