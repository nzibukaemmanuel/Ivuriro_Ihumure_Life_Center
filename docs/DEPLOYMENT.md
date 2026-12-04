# Deployment

## Local
`docker compose up -d db` starts PostgreSQL. Copy `.env.example` to `.env` and set `DB_PASSWORD`.
`docker compose up --build` also runs the backend container (non-root user).

## Production (to be completed in Phase 11)
- HTTPS termination at a reverse proxy.
- Secrets from the environment or a secret manager, never from the repository.
- Swagger UI and API docs disabled.
- Database user without UPDATE/DELETE on `audit_log`.
- Nightly encrypted backups, off-site copy, documented restore drill.
- Hosting target: **Railway** (backend service, managed PostgreSQL, frontend as static site or service). Set `DB_PASSWORD`, `CMS_JWT_SECRET`, bootstrap admin variables and cookie settings as Railway variables; Railway terminates HTTPS. Railway regions are outside Uganda: see the cross-border transfer item in SECURITY.md before storing real patient data.
