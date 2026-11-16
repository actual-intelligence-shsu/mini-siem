#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."

if [[ "${1:-}" != '--yes-disposable-db' || $# != 1 ]]; then
  echo 'Usage: bash scripts/acceptance/seed-scale.sh --yes-disposable-db' >&2
  echo 'Loads 100,000 synthetic events, 2,000 alerts, and 100 incidents.' >&2
  exit 2
fi
[[ -f .env ]] || { echo 'Missing .env' >&2; exit 1; }
[[ "${COMPOSE_PROJECT_NAME:-}" == siem-ac-* ]] || {
  echo 'Set COMPOSE_PROJECT_NAME=siem-ac-bench for a separate disposable Compose project.' >&2
  exit 2
}
[[ "${DB_PORT:-}" =~ ^[0-9]{4,5}$ && "${DB_PORT:-}" != '5432' ]] || {
  echo 'Export a nondefault DB_PORT (example: 55434) for the separate test project.' >&2
  exit 2
}
command -v docker >/dev/null || { echo 'Docker is required.' >&2; exit 1; }
docker info >/dev/null 2>&1 || { echo 'Docker Desktop/daemon is not running.' >&2; exit 1; }

# A running backend container should apply Flyway V1-V4 to this scratch DB.
# Stop here if the selected database is not fully migrated!!
version_count=$(docker compose -p "$COMPOSE_PROJECT_NAME" -f compose.yaml exec -T db bash -c \
  'exec psql --set=ON_ERROR_STOP=1 --username="$DB_USER" --dbname="$POSTGRES_DB" --tuples-only --no-align --command="SELECT count(*) FROM flyway_schema_history WHERE version IN ('\''1'\'', '\''2'\'', '\''3'\'', '\''4'\'') AND success"' \
) || { echo 'Flyway schema unavailable. Start the scratch backend and check its logs first.' >&2; exit 1; }
[[ "$version_count" == 4 ]] || { echo "Expected Flyway V1-V4 in the scratch database; found $version_count" >&2; exit 1; }

echo "Seeding the disposable project $COMPOSE_PROJECT_NAME on DB host port $DB_PORT"
docker compose -p "$COMPOSE_PROJECT_NAME" -f compose.yaml exec -T db bash -c \
  'exec psql --set=ON_ERROR_STOP=1 --username="$DB_USER" --dbname="$POSTGRES_DB"' \
  < scripts/acceptance/scale-seed.sql

echo 'Scale fixture created. Check API response times and real JSONL ingestion next.'
