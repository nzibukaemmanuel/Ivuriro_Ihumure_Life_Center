# Testing Strategy

## Backend
JUnit 5 with Testcontainers (real PostgreSQL 17). Unit, service, repository, controller and
authorization tests; ArchUnit for module boundaries. Run: `cd backend && ./mvnw verify`.

## Frontend
Component, service, form-validation and route-guard tests. Run: `cd frontend && npm test`.

## End to end
Registration, booking, check-in, assessment, consultation, lab request and verification,
prescription and dispensing, invoice and partial payment.

## Priority risk areas
Concurrent appointments, duplicate patients, concurrent stock deduction, unauthorized access,
payment calculation errors.

CI (`.github/workflows/ci.yml`) runs backend and frontend builds and tests on every push and PR.
