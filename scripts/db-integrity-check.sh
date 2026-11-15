#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
# Does NOT edit the database. Can be run before/after a real restore.
docker compose exec -T db bash -c \
  'exec psql --set=ON_ERROR_STOP=1 --username="$DB_USER" --dbname="$POSTGRES_DB"' \
  < scripts/db-integrity-check.sql
