#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
docker compose exec -T db bash -c \
  'exec psql --username="$DB_USER" --dbname="$POSTGRES_DB" --set=ON_ERROR_STOP=1' \
  < scripts/db-smoke-test.sql
