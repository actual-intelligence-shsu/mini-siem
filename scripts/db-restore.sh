#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ $# -ne 1 ]]; then
  echo 'Usage: scripts/db-restore.sh backups/mini-siem-YYYYMMDDTHHMMSSZ.dump' >&2
  exit 2
fi
backup=$1
if [[ ! -f "$backup" || ! -f "$backup.sha256" ]]; then
  echo 'Backup and its .sha256 file must both exist.' >&2
  exit 1
fi
sha256sum --check "$backup.sha256"

echo 'STOP the backend and all writers before restore.'
echo 'Restore replaces current database contents with the selected backup.'
read -r -p 'Type RESTORE to continue: ' confirmation
[[ "$confirmation" == RESTORE ]] || { echo 'Cancelled.'; exit 1; }

# Protective snapshot. Dont do destructive changes if this fails >:(
echo 'Saving a protective copy of the current database...'
./scripts/db-backup.sh

# --single-transaction makes errors roll back all pg_restore changes!
# Application user owns Flyway-created tables, so restore with that same role!!
if ! docker compose exec -T db bash -c \
    'exec pg_restore --clean --if-exists --no-owner --no-acl --single-transaction --exit-on-error --username="$DB_USER" --dbname="$POSTGRES_DB"' < "$backup"; then
  echo 'Restore FAILED. See PostgreSQL error output; protective backup remains on disk.' >&2
  exit 1
fi

echo 'Restore completed. Restart backend and run scripts/db-smoke-test.sh.'
