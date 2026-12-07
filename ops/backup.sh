#!/bin/sh
# Nightly backup: dump the database, encrypt it, and (when a bucket is configured) copy it off-site.
#
# Needs: DB_URL_HOST DB_PORT DB_NAME DB_USER DB_PASSWORD  (or DATABASE_URL as postgres://user:pass@host:port/db)
#        BACKUP_PASSPHRASE   long random text; without it a backup cannot be opened, so keep a copy in the
#                            clinic's password manager, not only in Railway.
# Optional, for the off-site copy (any S3-compatible store, such as Cloudflare R2):
#        BACKUP_BUCKET  BACKUP_ENDPOINT  AWS_ACCESS_KEY_ID  AWS_SECRET_ACCESS_KEY
#        BACKUP_KEEP_DAYS   how long to keep copies in the bucket (default 35)
# Output: $BACKUP_DIR/cms-YYYYmmdd-HHMMSSZ.dump.enc  (BACKUP_DIR defaults to ./backups)
set -eu

: "${BACKUP_PASSPHRASE:?Set BACKUP_PASSPHRASE}"
BACKUP_DIR=${BACKUP_DIR:-./backups}
mkdir -p "$BACKUP_DIR"
stamp=$(date -u +%Y%m%d-%H%M%SZ)
out="$BACKUP_DIR/cms-$stamp.dump.enc"

if [ -n "${DATABASE_URL:-}" ]; then
  target="$DATABASE_URL"
else
  : "${DB_HOST:?Set DB_HOST or DATABASE_URL}"
  export PGPASSWORD="${DB_PASSWORD:?Set DB_PASSWORD}"
  target="postgresql://${DB_USER:-cms_app}@${DB_HOST}:${DB_PORT:-5432}/${DB_NAME:-cms}"
fi

# Custom format is compressed and lets a restore pick parts; --no-owner so it restores under any user.
# The passphrase goes in through the environment, never on the command line where other programs could see it.
pg_dump --format=custom --no-owner --no-privileges "$target" \
  | openssl enc -aes-256-cbc -pbkdf2 -iter 600000 -salt -pass env:BACKUP_PASSPHRASE -out "$out"

size=$(wc -c < "$out" | tr -d ' ')
[ "$size" -gt 1024 ] || { echo "Backup is suspiciously small ($size bytes); keeping the file for inspection" >&2; exit 1; }
sha256sum "$out" | awk '{print $1}' > "$out.sha256"
echo "Wrote $out ($size bytes)"

if [ -n "${BACKUP_BUCKET:-}" ]; then
  ep=""; [ -n "${BACKUP_ENDPOINT:-}" ] && ep="--endpoint-url $BACKUP_ENDPOINT"
  # shellcheck disable=SC2086
  aws $ep s3 cp "$out" "s3://$BACKUP_BUCKET/cms/$(basename "$out")" --only-show-errors
  # shellcheck disable=SC2086
  aws $ep s3 cp "$out.sha256" "s3://$BACKUP_BUCKET/cms/$(basename "$out").sha256" --only-show-errors
  echo "Copied off-site to s3://$BACKUP_BUCKET/cms/"
  keep=${BACKUP_KEEP_DAYS:-35}
  cutoff=$(date -u -d "-$keep days" +%Y%m%d 2>/dev/null || true)
  if [ -n "$cutoff" ]; then
    # shellcheck disable=SC2086
    aws $ep s3 ls "s3://$BACKUP_BUCKET/cms/" | awk '{print $4}' | grep -E '^cms-[0-9]{8}-' | while read -r f; do
      d=$(echo "$f" | sed -E 's/^cms-([0-9]{8})-.*/\1/')
      if [ "$d" -lt "$cutoff" ]; then aws $ep s3 rm "s3://$BACKUP_BUCKET/cms/$f" --only-show-errors; fi
    done
  fi
fi

# Tell the system a backup succeeded, so the administrator is alerted if backups ever stop. Failing to record it
# never fails the backup itself: the backup is what matters, the alert would simply fire later.
offsite=false; [ -n "${BACKUP_BUCKET:-}" ] && offsite=true
if psql "$target" -v ON_ERROR_STOP=1 -q -c "insert into backup_runs (size_bytes, offsite) values ($size, $offsite)"; then
  echo "Recorded the backup in the system"
else
  echo "Warning: could not record the backup in the system (the backup itself is fine)" >&2
fi
