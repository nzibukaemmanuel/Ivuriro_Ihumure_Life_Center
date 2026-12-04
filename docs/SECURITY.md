# Security

## Decisions (defaults; confirm before production)
- Auth: 15-minute JWT access token plus rotating refresh token (HttpOnly cookie, stored hashed). Phase 2.
- Passwords: Argon2id, length-based policy, lockout, forced change on first login.
- Authorisation: granular permissions on roles, enforced server-side with `@PreAuthorize`.
- Audit: reads and writes of patient data go to the append-only `audit_log`; no PHI in `details`.
- No PHI in logs, URLs (opaque UUIDs) or SMS/email bodies.
- Secrets only via environment variables; `.env` is git-ignored.
- Rate limiting on login and sensitive endpoints (Phase 2).
- Nightly encrypted backups with periodic restore drills (Phase 11).

## Open items
- Country and applicable health-data law (consent, retention, residency): **undecided**.
- Disable Swagger UI and `/v3/api-docs` in production.
- Legal/compliance review required before go-live.
