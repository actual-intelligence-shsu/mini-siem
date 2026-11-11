#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

mkdir -p backups
chmod 700 backups
filename="backups/mini-siem-$(date -u +%Y%m%dT%H%M%SZ).dump"
if [[ -e "$filename" ]]; then
  echo "Backup path already exists: $filename" >&2
  exit 1
fi

# pg_dump custom format includes all Mini-SIEM tables, data and Flyway history!! :D
# Run the command inside the DB container, but store output outside the DB volume
if ! docker compose exec -T db bash -c \
    'exec pg_dump --format=custom --no-owner --no-acl --username="$DB_USER" --dbname="$POSTGRES_DB"' > "$filename"; then
  rm -f "$filename"
  echo 'Database backup FAILED.' >&2
  exit 1
fi
sha256sum "$filename" > "$filename.sha256"
printf 'Backup: %s\nChecksum: %s\n' "$filename" "$filename.sha256"
