#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."

if [[ "${1:-}" != '--yes-disposable' || $# != 1 ]]; then
  echo 'Usage: bash scripts/acceptance/restore-rehearsal.sh --yes-disposable' >&2
  echo 'Creates a SEPARATE temporary Docker Compose database project, then destroys ONLY that project.' >&2
  exit 2
fi
for tool in docker sha256sum; do
  command -v "$tool" >/dev/null || { echo "Missing $tool" >&2; exit 1; }
done
[[ -f .env ]] || { echo 'Missing .env for the disposable DB credentials.' >&2; exit 1; }
[[ -f local-certs/server.key ]] || { echo 'Create the existing database TLS certificates first.' >&2; exit 1; }
[[ -f local-certs/server.crt ]] || { echo 'Missing database TLS certificate.' >&2; exit 1; }
docker info >/dev/null 2>&1 || { echo 'Docker Desktop/daemon is not running.' >&2; exit 1; }

# Never inherit a live project's COMPOSE_PROJECT_NAME! Every container/volume has an unmistakably separate prefix, explicit project scoping protects real demo data!
export COMPOSE_PROJECT_NAME="siem-ac11-$RANDOM-$$"
export DB_PORT="${ACCEPTANCE_DB_PORT:-55433}"
[[ "$DB_PORT" =~ ^[0-9]{4,5}$ ]] || { echo 'Invalid ACCEPTANCE_DB_PORT' >&2; exit 1; }
echo "Scratch project: $COMPOSE_PROJECT_NAME (temporary DB on localhost:$DB_PORT)"

cleanup() {
  if [[ "${KEEP_REHEARSAL_DB:-0}" == 1 ]]; then
    echo "Keeping scratch database project $COMPOSE_PROJECT_NAME for inspection."
    echo "To remove it later: docker compose -p $COMPOSE_PROJECT_NAME -f compose.yaml down -v"
  else
    echo "Stopping and deleting ONLY scratch project $COMPOSE_PROJECT_NAME and its volume."
    docker compose -p "$COMPOSE_PROJECT_NAME" -f compose.yaml down -v || true
  fi
}
trap cleanup EXIT

docker compose -p "$COMPOSE_PROJECT_NAME" -f compose.yaml up -d --wait db

psql_scratch() {
  docker compose -p "$COMPOSE_PROJECT_NAME" -f compose.yaml exec -T db bash -c \
    'exec psql --username="$DB_USER" --dbname="$POSTGRES_DB" --set=ON_ERROR_STOP=1 "$@"' _ "$@"
}

# Create the schema in a new scratch database with the committed SQL files. Flyway itself is verified separately by the backend integration tests
for migration in backend/src/main/resources/db/migration/V{1,2,3,4}__*.sql; do
  echo "Preparing schema from $(basename "$migration")"
  psql_scratch < "$migration" >/dev/null
done
psql_scratch < scripts/acceptance/restore-fixture.sql >/dev/null

before=$(psql_scratch --tuples-only --no-align --command="
  SELECT count(*) || ':' || (SELECT count(*) FROM alert) || ':' ||
         (SELECT count(*) FROM alert_event) || ':' ||
         (SELECT count(*) FROM incident) || ':' ||
         (SELECT count(*) FROM incident_alert) || ':' ||
         (SELECT count(*) FROM incident_note) || ':' ||
         (SELECT count(*) FROM account_context_revision) || ':' ||
         (SELECT count(*) FROM audit_entry) || ':' ||
         (SELECT count(*) FROM user_credential)
  FROM event;")
[[ "$before" == '1:1:1:1:1:1:1:1:1' ]] || { echo "Unexpected initial fixture counts: $before" >&2; exit 1; }

bash scripts/db-integrity-check.sh >/dev/null
backup_output=$(bash scripts/db-backup.sh)
printf '%s\n' "$backup_output"
backup_file=$(printf '%s\n' "$backup_output" | sed -n 's/^Backup: //p' | head -n 1)
[[ -f "$backup_file" && -f "$backup_file.sha256" ]] || { echo 'No backup file/checksum found' >&2; exit 1; }
sha256sum --check --status "$backup_file.sha256" || { echo 'Backup checksum does not match' >&2; exit 1; }

# The changed record must be visibly present before restore, then disappear.
psql_scratch --command="INSERT INTO source(name, category) VALUES ('_ac11_added_AFTER_backup', 'DNS');" >/dev/null
changed=$(psql_scratch --tuples-only --no-align --command="SELECT count(*) FROM source WHERE name = '_ac11_added_AFTER_backup'")
[[ "$changed" == 1 ]] || { echo 'Post-backup change not saved' >&2; exit 1; }

# The existing backup helper includes second-resolution timestamps, ensure its protective pre-restore snapshot doesn't collide with the original filename.
sleep 2
printf 'RESTORE\n' | bash scripts/db-restore.sh "$backup_file"

after=$(psql_scratch --tuples-only --no-align --command="
  SELECT count(*) || ':' || (SELECT count(*) FROM alert) || ':' ||
         (SELECT count(*) FROM alert_event) || ':' ||
         (SELECT count(*) FROM incident) || ':' ||
         (SELECT count(*) FROM incident_alert) || ':' ||
         (SELECT count(*) FROM incident_note) || ':' ||
         (SELECT count(*) FROM account_context_revision) || ':' ||
         (SELECT count(*) FROM audit_entry) || ':' ||
         (SELECT count(*) FROM user_credential)
  FROM event;")
[[ "$after" == "$before" ]] || { echo "Restore count mismatch: before=$before after=$after" >&2; exit 1; }

removed=$(psql_scratch --tuples-only --no-align --command="SELECT count(*) FROM source WHERE name = '_ac11_added_AFTER_backup'")
[[ "$removed" == 0 ]] || { echo 'Post-backup mutation survived restore incorrectly' >&2; exit 1; }

sample=$(psql_scratch --tuples-only --no-align --command="
 SELECT count(*) FROM incident_note n
 JOIN incident i ON i.incident_id=n.incident_id
 JOIN incident_alert ia ON ia.incident_id=i.incident_id
 JOIN alert_event ae ON ae.alert_id=ia.alert_id
 JOIN event e ON e.event_id=ae.event_id
 WHERE i.title='_ac11_case_before_backup' AND n.body LIKE 'This note must survive%';")
[[ "$sample" == 1 ]] || { echo 'Expected note -> incident -> alert -> event relation missing' >&2; exit 1; }

bash scripts/db-integrity-check.sh
printf '\nPASS: scratch backup -> post-backup mutation -> restore -> counts + linked evidence verified.\n'
printf 'Operator restore rehearsal completed using the isolated test database.\n'
printf 'Keep this output for AC-11. Check or delete the local files in ignored backups/ afterwards.\n'
