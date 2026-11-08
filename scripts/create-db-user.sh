#!/usr/bin/env bash
set -euo pipefail

# Runs ONCE, only for a fresh Docker volume, via postgres' initdb hook.
# Application/Flyway role has no superuser or CREATEDB privileges.
: "${DB_USER:?}"
: "${DB_PASSWORD:?}"
: "${POSTGRES_USER:?}"
: "${POSTGRES_DB:?}"

psql --username="$POSTGRES_USER" --dbname="$POSTGRES_DB" \
  --set=ON_ERROR_STOP=1 \
  --set=app_user="$DB_USER" \
  --set=app_password="$DB_PASSWORD" \
  --set=db_name="$POSTGRES_DB" <<'SQL'
CREATE ROLE :"app_user" LOGIN PASSWORD :'app_password';
GRANT CONNECT ON DATABASE :"db_name" TO :"app_user";
GRANT USAGE, CREATE ON SCHEMA public TO :"app_user";
SQL
