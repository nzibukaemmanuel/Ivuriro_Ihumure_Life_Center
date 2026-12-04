# Development Roadmap

| Phase | Scope | Status |
|---|---|---|
| 1 | Setup, architecture, CI, baseline migration | In progress |
| 2 | Authentication, RBAC, user management, audit | In progress (steps 1-6 and 8 of 9 done: schema, password hashing, user service, JWT filter, login/refresh/logout, user and role management, audit log) |
| 3 | Patients, duplicate detection, allergies/alerts | Planned |
| 4 | Appointments, schedules, check-in | Planned |
| 5 | Nursing assessment, consultations | Planned |
| 6 | Medical records timeline | Planned |
| 7 | Laboratory | Planned |
| 8 | Pharmacy and inventory | Planned |
| 9 | Billing and payments | Planned |
| 10 | Reports and notifications | Planned |
| 11 | Hardening, deployment, backup drill | Planned |

## Assumptions in force
No patient portal; cash/mobile-money billing (no insurance claims); English only; ICD-10 diagnoses;
completed consultations are immutable (addenda only); FEFO stock deduction; no break-glass access yet.
Country: **undecided**.

## Phase 1 checklist
- [x] Backend skeleton, Flyway baseline, error envelope, deny-by-default security
- [x] Frontend skeleton with Angular Material
- [x] Docker Compose, CI workflow
- [ ] Confirm country, hosting and insurance decisions
