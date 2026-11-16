# Mini-SIEM Database Setup and Reference

**Setting up the whole Mini-SIEM on a new laptop?** See [First-Time Setup](first-time-setup.md) for Java, React/Vite, local Admin creation and HTTPS. This page is the database reference only.

**Which guide should I read?** Start with [Database Quickstart](database-quickstart.md). It has everything needed to start PostgreSQL, run Spring Boot, test the database, and shut down safely. **You can stop reading after the quickstart** if you're only trying to run the project.

Use this page when you want to understand the database files, connect backend code, restore a backup, or solve a setup problem.

The project uses **PostgreSQL 17**, **Docker Compose**, and **Flyway**. Its schema follows the written table definitions and concurrency rules in [`system-design.md`](system-design.md), especially Sections 4-7.

## 1. How the database starts

- Docker Desktop runs PostgreSQL in a container. The data stays in a Docker **volume**, so it remains available after the container stops.
- Starting Spring Boot with `bash scripts/run-backend.sh` runs **Flyway**. Flyway applies the SQL files `V1` through `V4` in order when a new database starts. It records completed migrations in the `flyway_schema_history` table and checks them on later startups.
- The quickstart also explains how to run the SQL smoke test and Maven tests. Run those after database changes.

### Keep your saved data

When you run `docker compose up -d db` for the first time, Docker normally creates a fresh, empty database volume. The project expects Flyway to create the tables in that database.

If you already have a database built manually from an old SQL file, **make a backup and ask the team before using it with these migrations**. The startup process expects the tables and Flyway's migration history to match. The easiest starting point for a teammate who has no data to preserve is a new, empty volume.

Use `docker compose down` to stop the database while keeping its saved data. **Do not add `-v`** to that command during normal work: it deletes the saved database volume.

## 2. Local settings and connections

Your personal settings live in `.env`, created by copying `.env.example`. The quickstart shows how to create and edit it.

| Setting | What it means | Default |
| --- | --- | --- |
| `DB_HOST` | Address Spring Boot uses from your computer | `localhost` |
| `DB_PORT` | Port on your computer | `5432` |
| `DB_NAME` | Database name | `mini_siem` |
| `DB_USER` | Everyday database account for Spring Boot and Flyway | `siem_app` |
| `DB_PASSWORD` | Password for that everyday account | Set in `.env` |
| `DB_ADMIN_USER` | PostgreSQL administrator account used to set up the database | `siem_admin` |
| `DB_ADMIN_PASSWORD` | Administrator account's password | Set in `.env` |

Docker also calls the database container `db`. Other containers on the same Compose network can reach it using that name. Tools running on your computer, such as DBeaver, use `localhost` and your configured port.

### Why are there two passwords?

PostgreSQL starts with an **administrator account** (`DB_ADMIN_USER`). During the first setup, it also creates the **everyday application account** (`DB_USER`). Spring Boot connects using the application account, which has fewer permissions. Use a different password for each one.

PostgreSQL saves these passwords when it first creates the database. If you edit the passwords in `.env` days later, PostgreSQL will still remember the old ones, and connections may fail. **Choose your local passwords once and leave them alone.** If you need to change one later, update the account's password inside PostgreSQL too; ask a teammate before making changes to an existing database.

For private local development with fictional data, memorable throwaway passwords are acceptable. Protect any shared, remotely accessible, or real-data database with strong passwords. Keep `.env` on your machine and out of Git.

### Certificates and encrypted connections

The one-time command `bash scripts/generate-db-certs.sh` creates files in `local-certs/`. They let Spring Boot verify that it is connecting to our local PostgreSQL server over an encrypted TLS connection.

- The server certificate works with the names `db`, `localhost`, and `127.0.0.1`.
- Spring Boot uses `sslmode=verify-full` and the public certificate `local-certs/ca.crt` to check the connection.
- The private file `local-certs/ca.key` must stay on your computer. Keep the entire `local-certs/` folder out of Git.

Leave generated certificates in place once the database is working. Replacing them later requires restarting PostgreSQL and updating the certificate used by the backend.

### Why use the backend startup script?

Docker Compose automatically reads `.env` when starting PostgreSQL. Java needs those same settings to log in. The command `bash scripts/run-backend.sh` loads them and then starts Spring Boot from the correct `backend/` folder, where its certificate path works.

If you start Spring Boot directly from IntelliJ or another IDE, add the `.env` values to the IDE's run configuration and set its working directory to `backend/`. Using the script is easiest when you're getting started.

### Common Windows problems

- **`dockerDesktopLinuxEngine` / cannot connect to Docker:** Open Docker Desktop from the Start menu. It usually starts the engine automatically. Try `docker version` and then `docker compose up -d db` again. Docker Desktop may ask you to set up WSL 2 on first use.
- **`openssl: command not found`:** Install [Git for Windows](https://gitforwindows.org/) and use Git Bash. The usual Git for Windows installation includes OpenSSL. Check with `openssl version`.
- **`No such file or directory`:** Check that the terminal is in the project folder containing `compose.yaml`, `.env.example`, and `scripts/`. Run `pwd` and `ls -a` in Git Bash.
- **Backend terminal stays busy:** That's normal while Spring Boot runs. Open a second terminal in the project folder to run tests.

## 3. Database files and tables

| File or folder | Purpose |
| --- | --- |
| `backend/src/main/resources/db/migration/V1__create_core_tables.sql` | Creates the 17 tables and their relationships, rules, and version fields. |
| `V2__seed_detection_rules.sql` | Adds the eight rule definitions, `DET-01` through `DET-08`, with default settings. Its example approved-port list should be reviewed for the demo data. |
| `V3__add_query_indexes.sql` | Adds indexes to make common lookups and searches faster. |
| `V4__prevent_history_updates.sql` | Protects historical records from accidental changes. |
| `compose.yaml` and `.env.example` | Describe the local database service and its settings. |
| `scripts/create-db-user.sh` | Creates the everyday application account when a new database is initialized. |
| `scripts/generate-db-certs.sh` and `scripts/start-db.sh` | Set up encrypted local PostgreSQL connections. |
| `scripts/db-smoke-test.sh` and `.sql` | Check database behavior using temporary rows. |
| `scripts/db-backup.sh` and `scripts/db-restore.sh` | Save and restore local database copies. |

The 17 tables are:

`app_user`, `user_credential`, `source`, `account`, `account_context_revision`, `import_batch`, `rejected_record`, `event`, `rule`, `rule_setting`, `alert`, `alert_event`, `incident`, `incident_alert`, `incident_note`, `audit_entry`, and `backup_job`.

The database starts with the eight detection-rule definitions. It has **no default application logins**. When the login feature is added, store securely hashed passwords (for example, BCrypt through Spring Security). The setup contains no real users or real security logs.

## 4. Connecting backend features to the tables

These rules help teammates build the ingestion, detection, investigation, and administration features. Keep the [System Design](system-design.md) open when implementing those features.

**Use the exact values the database expects.** Some columns only accept a short list of uppercase words. For example, `incident.status` accepts `OPEN`, `INVESTIGATING`, `CONTAINED_MONITORED`, and `CLOSED`. Send those exact values from Java, or convert Java enum values to them before saving. The database will reject unexpected values.

### Importing events

- Use parameterized SQL (`JdbcTemplate` or JPA parameters) when saving values from a user or uploaded file. This protects queries from accidental syntax errors and SQL injection.
- Use UTC for timestamps and keep original JSON content in `event.raw_json`.
- Give each source record a consistent **fingerprint** based on its source ID and canonical record content. `UNIQUE(source_id, fingerprint)` prevents an identical record from being imported twice from the same source. For example, an insert can use `ON CONFLICT (source_id, fingerprint) DO NOTHING RETURNING event_id` to skip duplicates.
- Create an `import_batch` for each import. Save bad input rows and explanations in `rejected_record`. The event's `source_id` must match the source assigned to its batch.
- If an event matches a known account, save the account's context revision used at import time (`context_revision_id`). For an unknown account, preserve its original `event.account_key` so it can still be investigated.

### Keeping account and rule history

- When an administrator edits account context, **add a new** `account_context_revision`. Leave older revisions as they were so previous events retain their original context. Use the latest `revision_no` to show an account's current context.
- Use `account.row_version` to prevent two administrators from overwriting each other's changes. Make the version check and the new revision part of one transaction.
- When a detection rule's setting changes, add a new `rule_setting` revision. The newest revision for each `(rule_id, setting_name)` is the active setting. When creating an alert, save the settings used in `alert.settings_snapshot` so the alert remains understandable later.
- The detection service evaluates the eight rules using application code and then saves its results to these tables.

### Alerts, incidents, and simultaneous edits

- Save an `alert` and its `alert_event` evidence links together in a **transaction**. An alert's `match_key` helps prevent duplicate alerts for the same match. Store a readable explanation in `reason` and supporting information in `metrics_json`.
- A `DISMISSED` alert needs a `disposition_reason`. A `CLOSED` incident needs a `resolution` explaining what happened.
- For records with a `row_version` column, check the version the user last saw before updating. Increase the version whenever the update succeeds. Here is an incident example:

  ```sql
  UPDATE incident
  SET status = 'INVESTIGATING',
      updated_at = CURRENT_TIMESTAMP,
      row_version = row_version + 1
  WHERE incident_id = :incident_id
    AND row_version = :expected_version
  RETURNING incident_id, row_version;
  ```

  If the update finds no matching row, check whether the record was deleted (HTTP `404`) or was changed by someone else (HTTP `409`). Fetch the latest version instead of overwriting their changes.
- If one operation needs to update both incidents and alerts, lock incident rows first, then alert rows, each in increasing ID order. Keep transactions short. For PostgreSQL deadlocks (`40P01`), retry an operation at most twice **only when repeating it is safe**.

### Audit records and removing old data

- Write an `audit_entry` for actions that the requirements say must be logged. Include the authenticated user and the outcome. Keep investigation notes, evidence, and audit history protected from edits.
- Check permissions in the backend before allowing admin actions or viewing protected audit data.
- Deleting old records requires care because related tables reference one another. Use an administrator-controlled transaction, remove dependent records in the correct order, and record what was deleted. Report success only after the transaction commits.

### Changing the schema later

Once a migration has run on a teammate's database, **leave that file unchanged**. Create the next version, such as `V5__add_example_column.sql`, and test it. That way, Flyway can upgrade existing databases without losing migration history.

## 5. Backups and restores

To create a local backup, run this from the project folder while Docker is running:

```bash
bash scripts/db-backup.sh
```

The script saves a `.dump` and a matching `.dump.sha256` checksum file in `backups/`. Keep both together. Make another copy outside your laptop if you need recovery after a computer failure.

**Restoring replaces the current database contents.** Practice on a disposable database first. Before restoring, stop the backend and any other programs writing to the database. Pick your actual backup filename and run:

```bash
bash scripts/db-restore.sh backups/mini-siem-YYYYMMDDTHHMMSSZ.dump
```

The restore script checks the checksum, asks you to type `RESTORE`, creates a protective backup of the current database, and restores the selected file. Restart Spring Boot and run the smoke test afterwards.

This branch adds a read-only integrity check (`bash scripts/db-integrity-check.sh`) and an Admin-only retention preview/confirm API. Backups and restores are still scripts. See [Retention and Recovery Development](retention-recovery-development.md) for the safe before/after verification steps.

## 6. What to verify after database changes

From the project folder, with PostgreSQL running, use the two checks in the [quickstart](database-quickstart.md#test-it):

- `bash scripts/db-smoke-test.sh` checks tables, rules, relationships, constraints, historical records, and versioned updates. Its test data is rolled back automatically.
- `(cd backend && ./mvnw test)` runs the Java tests after you load `.env` as shown in the quickstart.

As the remaining backend features are implemented, their teams should add tests for event imports, rule evaluations, user access, incident workflows, and the acceptance criteria in the User Requirements Specification and System Design.

Never add `.env`, local certificates, private keys, Docker database files, or generated backups to Git.
