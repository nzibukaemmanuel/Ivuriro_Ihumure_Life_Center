# Runbook

For whoever looks after the system. Commands assume the repository root.

## Backups
A scheduled job (`ops/backup.sh`, run by the backup service) writes `cms-<UTC time>.dump.enc`: a full database dump,
compressed and encrypted with AES-256 (PBKDF2, 600 000 rounds) using `BACKUP_PASSPHRASE`, with a `.sha256` checksum beside it.
It copies both to the bucket and removes copies older than `BACKUP_KEEP_DAYS` (default 35).

**Keep the passphrase in two places** (Railway and the clinic's password manager). A backup without it cannot be opened, by anyone.

A backup smaller than 1 KB is treated as a failure (the job exits with an error and Railway shows the run as failed): look at the logs the next morning.

## Restore drill (do this quarterly, and after any change to the backup scripts)
The drill restores a backup into a throwaway database, compares the row count of every table with the source,
reports the migration level, then deletes the throwaway database.

```
BACKUP_PASSPHRASE=... ops/restore-drill.sh <backup file> <admin URL> <source URL>
```
`admin URL` is the database server's `postgres` database with a user that can create databases;
`source URL` is the live database. Expected last line: `DRILL PASSED: N tables, M rows identical to the source; schema at migration K; restore took Ts.`
Counts match exactly only if nothing was written between the backup and the drill; on a live system compare against a backup taken just before, or accept small differences in `audit_log`, `notifications` and `refresh_tokens`, and treat any difference elsewhere as a failure to investigate.

**Drill record** (add a line each time):

| Date | Backup | Result |
|---|---|---|
| 2026-12-06 | local database, 164 KB dump | PASSED: 33 tables, 894 rows identical; migration 16; restore 3 s. Wrong passphrase refused; restore over a non-empty database refused. |

## Restoring after a loss
1. **Stop the api service** so nothing writes while you restore.
2. Create an **empty** new database on the Postgres server (never restore over the damaged one).
3. Download the newest good backup and its `.sha256` from the bucket.
4. `BACKUP_PASSPHRASE=... ops/restore.sh <file> <URL of the new database>`. It checks the checksum and refuses a database that already has tables.
5. Run `ops/least-privilege.sql` against the new database, point `DB_URL` at it, start the api, sign in, and check recent patients, visits and today's receipts.
6. Write down what was lost: everything after the backup's time. The audit log in the restored copy ends at the same moment.

## Routine tasks
- **Rotate the signing secret** (`CMS_JWT_SECRET`): change the variable and redeploy. Everyone is signed out once.
- **Rotate the database password**: change it in Postgres and in the variable at the same time; redeploy.
- **Add a migration**: the `Vnnn__name.sql` file is applied by the owner user at start-up; the runtime user receives rights on new tables automatically (default privileges set by `ops/least-privilege.sql`).
- **A staff member leaves**: deactivate (never delete) the account in Staff; their sessions end immediately and their history stays.
- **Locked-out administrator**: another administrator resets the password in Staff. If there is none, set `CMS_BOOTSTRAP_ADMIN_*` only works on an empty users table, so use the database owner to run `update users set status = 'ACTIVE', failed_login_attempts = 0, locked_until = null where email = '...'` and reset the password through another administrator.

## If something looks wrong
- **Nobody can sign in, "server is not responding"**: check the api service is running and `/actuator/health` answers; check the web service's `BACKEND_URL`.
- **Everyone gets 429 on sign-in**: the rate limiter is counting one address for many people. Check that the web server is forwarding the real client address and that the api sees nginx as a trusted proxy (private address).
- **Suspected misuse of an account**: deactivate it, then read its entries in the audit log (`audit_log` by `actor_id`). Audit rows hold ids and kinds, never clinical text.
- **Suspected data breach**: preserve logs and the audit log, deactivate affected accounts, and follow the notification duties in the Data Protection and Privacy Act (see SECURITY.md, "Open items").
