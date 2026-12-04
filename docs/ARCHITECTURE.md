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
| Notification outbox table (Phase 10) | Reliable retries without a message broker |
| ArchUnit (only addition to the stack) | Stops module boundaries eroding silently |
| Nullable `clinic_id` on core tables (from Phase 2) | Cheap future multi-clinic support |

## Frontend
Angular standalone components, lazy-loaded features: `core/` (auth, interceptors, guards, API),
`shared/` (reusable UI), `layout/` (shell), `features/<module>/`.
