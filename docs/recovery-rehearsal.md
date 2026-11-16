# Backup and restore rehearsal!!!

The existing `db-backup.sh`, `db-restore.sh`, and `db-integrity-check.sh` scripts let us practice recovery. This guide uses a separate TEMPORARY database with fictional linked records, so we can verify restoration safely isntead of nuking the real one<3

## 1. Prepare the test environment

Start Docker and complete [Database Quickstart](database-quickstart.md), including `.env` and database TLS certificates. In Git Bash or a regular Bash terminal, from the repository root run:

```bash
bash scripts/acceptance/restore-rehearsal.sh --yes-disposable
```

The rehearsal uses its own uniquely named Docker Compose project and a temporary database volume. It applies the committed SQL schema, loads a disabled sample user, account context, event, alert, incident, investigation note, and audit record, then creates a backup. It then adds a new record and restores the backup.

The final checks confirm that the added record disappeared, the original relationships survived, and the user credential and audit record counts match. When everything works, the script prints `PASS`.

You can change the temporary host port if needed:

```bash
ACCEPTANCE_DB_PORT=55434 bash scripts/acceptance/restore-rehearsal.sh --yes-disposable
```

## 2. Understand the cleanup

The script cleans up its temporary Compose project and database volume when it finishes. It leaves the `.dump` and `.sha256` files in ignored `backups/` so you can inspect or securely delete the test copies

For troubleshooting, set `KEEP_REHEARSAL_DB=1` before the command if you need to inspect the disposable database afterward. The script prints the exact Compose cleanup command for that scratch project!

The rehearsal is designed for the temporary project. Keep the regular demo database out of this exercise and never change the script to point to your live project pretty plz

## 3. Recovery work for the application

The backend currently has `POST /api/v1/admin/backup` and records its result in `backup_job` and the audit trail. The implementation launches the host-side `scripts/db-backup.sh` from Java. The HTTPS backend container has no host repository scripts or Docker CLI, so its backup endpoint needs a supported execution approach before the team demonstrates browser-triggered backups. Do not mount the Docker socket into the web-facing backend as a quick workaround.

The current API has no list-backup-jobs endpoint or restore endpoint. Restoration uses the operator-maintained script with the backend and other writers stopped. Review the remaining administrator workflow with the System Design before signing off REC-01 through REC-03. If the team chooses a narrower operator-managed workflow, record the approved design decision.

For a live restore, stop the Spring Boot application and other database writers first. Run the operator script, confirm the selected backup checksum, verify database relationships, and restart the application after checking its health.

## 4. Retention policy check

The current retention code removes selected old events and affected alerts. It keeps incident cases, notes, and audit history, and adds incident notes about removed links. The URS DATA-03 wording also covers controlled removal of old incident and audit records

When you perform the rehearsal, save the console result if u dont mind, the backup/restore steps, database version, and record counts for AC-11. No passwords or dump contents in any screenshots or stuff u save plz!! :3
