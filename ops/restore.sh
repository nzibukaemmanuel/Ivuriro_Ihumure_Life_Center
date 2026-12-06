#!/bin/sh
# Restore an encrypted backup into a database. By default it refuses to touch a database that already has tables,
# so a restore can never overwrite live data by accident: restore into a new, empty database, check it, then switch.
#
# Usage: BACKUP_PASSPHRASE=... ops/restore.sh <file.dump.enc> <target postgres URL>
# Set RESTORE_FORCE=yes only if you really mean to restore over existing tables.
set -eu
file=${1:?Usage: restore.sh <file.dump.enc> <target postgres URL>}
target=${2:?Usage: restore.sh <file.dump.enc> <target postgres URL>}
: "${BACKUP_PASSPHRASE:?Set BACKUP_PASSPHRASE}"

if [ -f "$file.sha256" ]; then
  want=$(cat "$file.sha256"); have=$(sha256sum "$file" | awk '{print $1}')
  [ "$want" = "$have" ] || { echo "Checksum does not match: the backup file is damaged." >&2; exit 1; }
fi

tables=$(psql "$target" -Atc "select count(*) from information_schema.tables where table_schema = 'public'")
if [ "$tables" != "0" ] && [ "${RESTORE_FORCE:-no}" != "yes" ]; then
  echo "Target database already has $tables tables. Restore into an empty database, or set RESTORE_FORCE=yes." >&2
  exit 1
fi

openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -pass env:BACKUP_PASSPHRASE -in "$file" \
  | pg_restore --no-owner --no-privileges --exit-on-error --dbname="$target"
echo "Restore finished."
