# Deployment

## Local
`docker compose up -d db` starts PostgreSQL. Copy `.env.example` to `.env` and set `DB_PASSWORD`.
`docker compose up --build` also runs the backend container (non-root user).

For day-to-day development see `dev-local/README.md` (kept out of git because it holds passwords).

## What runs in production
Four pieces on Railway, one project:

| Piece | Built from | Needs |
|---|---|---|
| **web** (the public address) | `frontend/Dockerfile`: the built Angular app served by nginx, which also forwards `/api` to the backend | `BACKEND_URL` |
| **api** (private) | `backend/Dockerfile`: Spring Boot, profile `prod` | database and secret variables below |
| **PostgreSQL** | Railway's managed Postgres | nothing |
| **backup** (scheduled) | `ops/Dockerfile`: runs one backup and exits | `BACKUP_*` variables, and a cron schedule |

Only **web** gets a public domain. The api is reached over Railway's private network, so the browser talks to one
address, there is no cross-site traffic, and the refresh cookie stays on a single origin.

## First deployment, step by step
1. **Create the project** and add the PostgreSQL service. Note its private host, port, database name, user and password.
2. **Create the two database users, after the first start.** The lock-down script protects tables that only exist once the
   migrations have run, so it cannot be the very first step:
   1. Deploy the **api** (step 3) once with `DB_USER`/`DB_PASSWORD` set to the database **owner**. It runs the migrations and starts.
   2. Connect as the owner and run `psql "<owner URL>" -v runtime_password='<long random>' -f ops/least-privilege.sql`.
   3. Change the api's variables: `DB_USER=cms_runtime` and its password, and add `DB_MIGRATION_USER`/`DB_MIGRATION_PASSWORD` = the owner. Redeploy.

   The running application then uses `cms_runtime`, which can read and write rows, add to the audit log, the payments ledger and
   the price history but never change or delete them, and cannot alter the schema. The owner is used only to run migrations.
   A migration that adds an add-only table needs its line added to the script, which is safe to run again.
3. **api service** (root directory `backend`). Variables:

   | Variable | Value |
   |---|---|
   | `DB_URL` | `jdbc:postgresql://<private host>:<port>/<database>` |
   | `DB_USER` / `DB_PASSWORD` | `cms_runtime` and its password (the owner for the very first start only, see step 2) |
   | `DB_MIGRATION_USER` / `DB_MIGRATION_PASSWORD` | the owner and its password |
   | `CMS_JWT_SECRET` | `openssl rand -base64 48` (32+ characters; changing it signs everyone out) |
   | `CMS_BOOTSTRAP_ADMIN_EMAIL` / `_PASSWORD` / `_NAME` | first administrator; used only while there are no users, and the password must be changed at first sign-in. Remove these variables after the first run. |
   | `clinic.name`, `clinic.address`, `clinic.phone` | printed on receipts and invoices (as `CLINIC_NAME`, `CLINIC_ADDRESS`, `CLINIC_PHONE`) |

   Optional: `CMS_RETENTION_NOTIFICATIONS_DAYS` (default 90) and `CMS_RETENTION_MESSAGES_DAYS` (default 0 = keep message history forever; a number removes older messages) and `CMS_AUTO_CHARGES` (default true; false stops charging visits automatically from the price list).

   The image already sets `SPRING_PROFILES_ACTIVE=prod`. Do not give this service a public domain. Health check path: `/actuator/health`.
4. **web service** (root directory `frontend`). Variable `BACKEND_URL=http://<api private name>.railway.internal:8080`.
   Give it the public domain. Health check path: `/healthz`. Railway supplies `PORT`.
5. **backup service** (root directory `ops`). Variables: `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD` (use the owner so the dump can read every table),
   `BACKUP_PASSPHRASE`, and for the off-site copy `BACKUP_BUCKET`, `BACKUP_ENDPOINT`, `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`. Set the cron schedule to `0 1 * * *` (01:00 UTC, which is 04:00 in Uganda).
   Run it once by hand and confirm a file appears in the bucket **before** relying on it.
6. **Sign in** as the bootstrap administrator, change the password, create the staff accounts, then delete the bootstrap variables.
7. **Run the restore drill** (docs/RUNBOOK.md) within the first week, and then every quarter.

## What the production profile changes
Defined in `backend/src/main/resources/application-prod.yml` and covered by `ProductionProfileTests`:
- Swagger UI and API documentation are off; only `/actuator/health` is exposed (no details).
- SQL and bound values are never logged, because they would contain patient data.
- Requests already running finish before a deploy stops the app (graceful shutdown).
- The client address comes from the web server, believed only when it arrives from a private address, so the login
  rate limiter cannot be dodged with a fake `X-Forwarded-For`. nginx overwrites that header from the real connection.
- Migrations can run as a different, more privileged user than the running application.

The web server (`frontend/docker/`) sends a strict Content-Security-Policy (own scripts only, no inline scripts),
HSTS, `nosniff`, `X-Frame-Options: DENY`, no referrer, and a locked-down Permissions-Policy. The theme script is a
file (`theme-init.js`) for that reason; CI fails if an inline script appears in the built page.

## Before real patient data goes in (go-live checklist)
- [ ] Cross-border transfer: Railway regions are outside Uganda. Decide and record the legal basis under the Data Protection and Privacy Act (SECURITY.md, "Open items"). **This blocks go-live.**
- [ ] A custom domain on the web service, HTTPS working, and `https://<domain>` loads with no console errors.
- [ ] Bootstrap variables removed; the first administrator's password changed.
- [ ] `cms_runtime` is in use (`select current_user` through a console, or the app fails to start if the grants are missing).
- [ ] One backup has run on schedule, been downloaded, **and restored** with the drill. The passphrase is stored somewhere other than Railway.
- [ ] The System status page shows the backup from last night as recent and copied off-site, with no alerts.
- [ ] An outside uptime monitor checks `https://<domain>/healthz` every 5 minutes and messages the person on call (see RUNBOOK, Monitoring and alerts).
- [ ] Staff accounts created with the real roles; the seed accounts from local development do not exist in production.
- [ ] Clinic name, address and phone set for receipts.
- [ ] Someone other than the developer knows where the runbook is.
