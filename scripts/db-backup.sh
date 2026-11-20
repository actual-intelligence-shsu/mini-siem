#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
# Backups contain passwords, security logs, and audit history. Keep them private.
umask 077

# Optional label for the timestamped backup filename
label=${1:-}
if [[ $# -gt 1 || ( -n "$label" && ! "$label" =~ ^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$ ) ]]; then
  echo 'Usage: scripts/db-backup.sh [backup-name]' >&2
  exit 2
fi

mkdir -p backups
chmod 700 backups
filename="backups/mini-siem-$(date -u +%Y%m%dT%H%M%SZ)${label:+-$label}.dump"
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
if ! sha256sum "$filename" > "$filename.sha256"; then
  rm -f "$filename" "$filename.sha256"
  echo 'Could not write backup checksum. Backup FAILED.' >&2
  exit 1
fi
printf 'Backup: %s\nChecksum: %s\n' "$filename" "$filename.sha256"
