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
- Hosting target: **undecided**.
