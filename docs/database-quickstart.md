# Mini-SIEM Database Quickstart

**Start here if you just want the database running.** This is the only database guide most teammates need. The optional [Database Setup and Reference](database-setup.md) explains the tables, backend integration, backup restoration, and troubleshooting in more detail.

**Want the WHOLE project (backend + frontend + HTTPS) from zero?** Use [First-Time Setup: Whole App](first-time-setup.md) instead. This quickstart is only the database/local Java path.

Run the commands below from the **project's main folder** (the one containing `compose.yaml`). On Windows, use **Git Bash**.

## Before you start

Follow the [Software Installation Guide](software-installation-guide.md) to install **Docker Desktop** and **Java JDK 21**. Start Docker Desktop before running Docker commands.

**Windows:** Also install [Git for Windows](https://gitforwindows.org/), which includes **Git Bash** and normally includes **OpenSSL**. GitHub Desktop alone doesn't give you a separate Git Bash terminal. Open Git Bash and check that OpenSSL works:

```bash
openssl version
```

On macOS/Linux, use your usual terminal and install OpenSSL if `openssl version` fails. The project includes a Maven wrapper, so you don't need to install Maven separately.

## First-time setup

1. Open Git Bash (or your terminal) **inside the project folder**. If you use Git Bash from another folder, `cd` into the project first.
2. Create your personal database settings file:

   ```bash
   cp .env.example .env
   notepad.exe .env
   ```

   On macOS/Linux, open `.env` in your preferred text editor instead of Notepad. Change `DB_ADMIN_PASSWORD` and `DB_PASSWORD` to **different values**, then save. For a local student demo using fictional data, simple throwaway passwords such as `class_admin_123` and `class_app_123` are fine. Avoid passwords you use elsewhere, and use stronger passwords if the database will be accessible to other people. **Never add `.env` to Git.**

3. Create the local connection certificates and start PostgreSQL:

   ```bash
   bash scripts/generate-db-certs.sh
   docker compose up -d db
   docker compose ps
   ```

   The `db` container should eventually say **healthy**. Create certificates only the first time you set up the database.

4. Start the Java backend:

   ```bash
   bash scripts/run-backend.sh
   ```

   Leave this terminal open. The backend creates/updates the tables automatically using Flyway.

## Test it

Open a **second terminal** in the same project folder:

```bash
bash scripts/db-smoke-test.sh
set -a
source .env
set +a
(cd backend && ./mvnw test)
```

Look for `PASS: Smoke test rolled back all sample records` and Maven's `BUILD SUCCESS` with zero failures. The smoke test rolls back temporary test rows on purpose.

## Starting and stopping later

**Start:** Open Docker Desktop, then run these commands from the project folder:

```bash
docker compose up -d db
bash scripts/run-backend.sh
```

**Stop:** Press `Ctrl+C` in the backend terminal, then run `docker compose down`. Closing the backend terminal usually stops Java too, but `Ctrl+C` shuts it down more cleanly. Either way, **Docker's database may still be running** until you stop it:

```bash
docker compose down
```

Your saved database stays in Docker's volume. **Avoid `docker compose down -v`**: `-v` deletes the stored database.

**Optional backup:** `bash scripts/db-backup.sh` saves a backup in `backups/`. `bash scripts/db-integrity-check.sh` prints saved-record counts and checks alert/incident relationships (read-only!). For Admin retention + a safe restore practice checklist, see [Retention and Recovery Development](retention-recovery-development.md).

**Keep out of Git:** `.env`, `local-certs/`, `backups/`, and `backend/target/`.

If Docker commands say they cannot connect to the engine, open Docker Desktop and retry. See [Database Setup and Reference](database-setup.md) if you need more help.
