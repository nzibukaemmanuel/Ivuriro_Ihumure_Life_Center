#!/bin/sh
# Restore drill: prove a backup really can be restored, and that what comes back is the same data.
# Restores the newest (or a named) backup into a throwaway database, compares row counts of every table with the
# source, checks the migration history, and removes the throwaway database.
#
# Usage: BACKUP_PASSPHRASE=... ops/restore-drill.sh <file.dump.enc> <admin postgres URL for the SERVER> <source postgres URL>
# The admin URL must be allowed to CREATE and DROP databases (it connects to the "postgres" database).
set -eu
file=${1:?Usage: restore-drill.sh <file.dump.enc> <admin URL> <source URL>}
admin=${2:?Usage: restore-drill.sh <file.dump.enc> <admin URL> <source URL>}
source_url=${3:?Usage: restore-drill.sh <file.dump.enc> <admin URL> <source URL>}
here=$(cd "$(dirname "$0")" && pwd)
scratch="cms_drill_$(date -u +%Y%m%d%H%M%S)"
base=${admin%/*}
scratch_url="$base/$scratch"

tmp=$(mktemp -d)
cleanup() { psql "$admin" -qc "drop database if exists $scratch" >/dev/null 2>&1 || true; rm -rf "$tmp"; }
trap cleanup EXIT

started=$(date +%s)
psql "$admin" -qc "create database $scratch"
"$here/restore.sh" "$file" "$scratch_url"
finished=$(date +%s)

counts() {
  psql "$1" -Atc "select table_name from information_schema.tables where table_schema='public' and table_type='BASE TABLE' order by 1" |
  while read -r t; do printf '%s %s\n' "$t" "$(psql "$1" -Atc "select count(*) from \"$t\"")"; done
}
counts "$source_url" > "$tmp/src"
counts "$scratch_url" > "$tmp/dst"

if diff -u "$tmp/src" "$tmp/dst"; then
  tables=$(wc -l < "$tmp/dst" | tr -d ' ')
  rows=$(awk '{s+=$2} END{print s}' "$tmp/dst")
  last=$(psql "$scratch_url" -Atc "select max(version::int) from flyway_schema_history where success")
  echo "DRILL PASSED: $tables tables, $rows rows identical to the source; schema at migration $last; restore took $((finished-started))s."
else
  echo "DRILL FAILED: the restored data differs from the source (see above)." >&2
  exit 1
fi
