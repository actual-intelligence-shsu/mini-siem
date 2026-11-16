# Mini-SIEM: from a fresh laptop to a running app :3

Havnt touched Docker, Spring Boot, or gotten the project working yet? Plz start here!! This guide is the **whole-project setup path**. Most commands run from the repository root (the folder containing `compose.yaml`).

**What is in this version of `main`?** PostgreSQL, the Java API, detection/alerts, investigations, reporting, and administration work. The React folder still has a Vite starter page. You can run the whole *current* stack, but you won't see the finished Mini-SIEM screens until the frontend work lands later this week

## 1. Install the tools (one time)

Plz follow [Software Installation Guide](software-installation-guide.md), including:

- GitHub Desktop (clone/pull) and **Git for Windows** (Git Bash and OpenSSL on Windows).
- Docker Desktop, running with Linux containers / WSL 2 on Windows.
- Java **JDK 21**. Maven is provided by `backend/mvnw`.
- Node.js **24 LTS** and npm.
- Python **3** for acceptance scripts and the HTTPS smoke test. `python` works on many Windows machines; on others use `python3` or `py -3` for Python-only commands.

VS Code/IntelliJ and DBeaver are helpful but not required to *run* the app. After installation, open a **new** Git Bash terminal and check:

```bash
java -version
node --version
npm --version
docker compose version
openssl version
python --version
```

If `python` isn't recognized, try `python3 --version` (macOS/Linux) or `py -3 --version` (Windows). Docker commands need Docker Desktop to be fully started first.

## 2. Clone and get into the right folder

Use GitHub Desktop to clone Mini-SIEM, then **Repository > Open in your editor** or open Git Bash in the cloned folder. If you already have the repo, pull the latest `main` before starting.

For a typical GitHub Desktop clone on Windows, this works in Git Bash:

```bash
cd "$HOME/Documents/GitHub/mini-siem"
pwd
ls -a
```

You should see `compose.yaml`, `README.md`, `backend/`, `frontend/`, and `scripts/`. Your folder might be somewhere else; opening Git Bash *in your actual repo folder* is easiest. Plain `C:\Users\...` paths are NOT safe to paste unquoted into Git Bash, because `\` is an escape character. I just use `\\` to solve that issue, though!

Before starting the regular project, plz clear any settings left over from the performance/recovery exercises:

```bash
unset COMPOSE_PROJECT_NAME DB_PORT
```

And do not run two Compose projects that both publish port `8443` at the same time! :')

## 3. Set up your own database settings and TLS (one time)

In Git Bash **from the repo root**:

```bash
cp .env.example .env
notepad.exe .env
```

On macOS/Linux, open `.env` in your normal editor instead of `notepad.exe`. Replace BOTH sample values for `DB_ADMIN_PASSWORD` and `DB_PASSWORD` with **different, private throwaway passwords**. Since the Bash startup script loads `.env`, quote any passwords containing shell-special characters as suggested by `.env.example`. Leave the other values alone for a basic local setup. Save and close. Plz plz plz do not commit `.env` <3

Then make the local database certificates and start PostgreSQL:

```bash
bash scripts/generate-db-certs.sh
docker compose up -d db
docker compose ps
```

Wait for `db` to show **healthy**. The certificate generator is **one-time**: if you already have `local-certs/ca.key` and `server.key`, do not rerun it or delete them. Existing database passwords are also stored inside the Docker volume; changing `.env` alone does not change those accounts. See [Database Quickstart](database-quickstart.md) and [Database Setup/Reference](database-setup.md) for help.

## 4. Start Java once, so the database tables exist

Open **Terminal A** in the repo root (Git Bash):

```bash
bash scripts/run-backend.sh
```

Leave it open. You want Spring Boot to say `Started MiniSiemApplication`; Flyway creates the tables automatically. The local development API runs on `http://localhost:8080`.

A quick check from **Terminal B** in the repo root:

```bash
curl -i http://localhost:8080/api/v1/session/me
curl http://localhost:8080/api/v1/session/csrf
```

An anonymous `401` on `/me` is **good**; the CSRF request should return JSON with `headerName` and `token`. If the backend won't start, first check whether `db` is healthy, the `.env` passwords match the *existing* database, and `local-certs/ca.crt` exists.

## 5. Create the first Admin and a test source (one time)

**There is no built-in Admin login or default source!** To actually use the API, create one local demo user after Flyway has built the tables. Keep Terminal A running. In **Terminal B**, still in the repo root, enter:

```bash
set -a
source .env
set +a
docker compose exec db psql -U "$DB_ADMIN_USER" -d "$DB_NAME"
```

You should now see a PostgreSQL prompt like `mini_siem=#` or it can also just be a blank line. Paste the following SQL **at that prompt, not in Bash**. Change the two example user passwords if you want to; use only fictional test accounts. These example passwords are meant for your private local demo, not real accounts.

```sql
CREATE EXTENSION IF NOT EXISTS pgcrypto;

INSERT INTO app_user(username, role, active)
VALUES ('demo_admin', 'ADMIN', true),
       ('demo_analyst', 'ANALYST', true)
ON CONFLICT (username) DO NOTHING;

INSERT INTO user_credential(user_id, password_hash)
SELECT user_id,
       crypt(CASE username
           WHEN 'demo_admin' THEN 'change-this-local-admin-password'
           ELSE 'change-this-local-analyst-password'
       END, gen_salt('bf'))
FROM app_user
WHERE username IN ('demo_admin', 'demo_analyst')
ON CONFLICT (user_id) DO NOTHING;

INSERT INTO source(name, category, enabled)
VALUES ('Demo IAM', 'IAM', true)
ON CONFLICT (name) DO UPDATE SET enabled = true
RETURNING source_id;
```

**Write down the `source_id` that PostgreSQL returns.** It is an integer, often `1` or `2`, not the words `SOURCE_ID`. The `ON CONFLICT DO NOTHING` clauses do **not** reset an existing user's password. If the account already existed, use its existing password instead. Type `\q` on its own line to leave PostgreSQL.

If you want to test real login and upload via `curl` *before the React pages are ready*, follow [Access Development > Optional: actually log in and upload](access-development.md#optional-actually-log-in-and-upload-a-file-by-hand). That guide demonstrates the required session cookies, CSRF token, and `source_id`. If you changed the example passwords above, substitute yours there.

## 6. Choose HOW to run the frontend and API

Two good choices. **Choose A for editing React; choose B for testing the full HTTPS deployment.** You do not have to run both at the same time.

### A. Development mode: Java + Vite (easiest for frontend work)

Keep **Terminal A** running Java. Open **Terminal C** in the repo root:

```bash
cd frontend
npm ci
npm run dev
```

Open the local URL Vite prints (normally `http://localhost:5173`). Its `/api` requests are proxied to `http://localhost:8080` by `frontend/vite.config.ts`; frontend code should use relative URLs like `/api/v1/session/me` instead of hardcoding hostnames. **The current page is still a Vite starter**, until the frontend team's screens are merged. See [Frontend Integration Notes](frontend-integration-notes.md) and [Screen-to-API Map](frontend-api-ui-map.md) for the wiring.

To stop: press `Ctrl+C` in the Vite terminal and in the Java terminal, then run `docker compose down` from the repo root to stop PostgreSQL without deleting its volume.

### B. HTTPS demo mode: Docker database + Java + Caddy + built React

This starts the backend *inside Docker* and serves the compiled React files over `https://localhost:8443`. If Terminal A/C are running local Java/Vite, stop them with `Ctrl+C` first. From the repo root in Git Bash:

```bash
# Run ONLY if local-certs/app-server.crt and app-server.key do not exist yet:
bash scripts/generate-app-certs.sh

(cd frontend && npm ci && npm run build)
docker compose -f compose.yaml -f compose.https.yaml config --quiet
docker compose -f compose.yaml -f compose.https.yaml up -d --build db backend web
docker compose -f compose.yaml -f compose.https.yaml ps
bash scripts/https-smoke-test.sh
```

The `config --quiet` check avoids printing expanded environment variables and passwords to your terminal. If you already generated the app certs, **skip** `generate-app-certs.sh`, because it deliberately refuses to overwrite existing keys. The `web` container reads `frontend/dist`, so rebuild React with `(cd frontend && npm run build)` after UI changes.

Open `https://localhost:8443`. For a trusted browser connection on Windows, **only on your own demo computer**, open `certmgr.msc`, navigate to **Current User > Trusted Root Certification Authorities > Certificates**, and import `local-certs/ca.crt`. Verify its origin before trusting it, and remove this development CA from your trust store when you no longer need it. **Never import or share `local-certs/ca.key`.** Other operating systems have their own certificate stores. The command-line smoke test uses `ca.crt` directly; it does not prove your browser trust store is configured.

Expect three `PASS` messages from the smoke script. It checks anonymous `401`, the CSRF endpoint and the TLS certificate/hostname. It does **not** prove a completed React login screen, every role restriction, or full browser acceptance. See [HTTPS Deployment](https-deployment.md) for the security checklist.

Stop HTTPS mode without erasing the database:

```bash
docker compose -f compose.yaml -f compose.https.yaml down
```

**Do not use `down -v` for your normal project.** That flag deletes the PostgreSQL volume and its saved data.

## 7. Check your setup, and know what is still missing

From the repo root, with Docker database healthy, the backend tests can run in Git Bash:

```bash
set -a
source .env
set +a
(cd backend && ./mvnw clean test)
bash scripts/db-smoke-test.sh
bash scripts/db-integrity-check.sh
python scripts/acceptance/verify-fixtures.py
python scripts/acceptance/project-preflight.py
```

If your system only provides `python3`, use it for the last two commands. The integrity command is read-only. The preflight **reports** outstanding work; it is not proof that all acceptance criteria pass. A current Vite starter and no Playwright tests are expected in this uploaded version of `main`.

For source fixtures/detections, see [Acceptance Foundation](acceptance-foundation.md). For disposable recovery testing, see [Recovery Rehearsal](recovery-rehearsal.md). For load/concurrency work, see [Performance Acceptance](performance-acceptance.md). Do **not** run destructive restore or high-volume seed commands on your everyday database.

**What about backup and restore?** The operator `db-backup.sh`, `db-restore.sh` and rehearsal scripts exist. The current `POST /api/v1/admin/backup` Java route calls a host-side script, which is **not available inside the HTTPS backend image** in this uploaded repository. See [Recovery Rehearsal](recovery-rehearsal.md).

## 8. If something goes wrong

| Symptom | Start here |
| --- | --- |
| Docker can't connect to the engine | Open Docker Desktop, wait for startup, retry `docker compose ps` |
| `cd` fails in Git Bash | Open Git Bash inside the repo or use a forward-slash/quoted path |
| Database connection or password failed | Check `.env` versus existing PostgreSQL role passwords; [Database Setup](database-setup.md) |
| Script says certificate files already exist | Normal for a second run; keep them and skip one-time generation |
| HTTPS says `502` | Check `docker compose -f compose.yaml -f compose.https.yaml logs --tail=80 backend web` and wait for Spring Boot to finish starting |
| HTTPS cert untrusted in browser | Trust only the development CA on your own device; check hostname is `localhost` |
| Python says the CA lacks a key usage extension | On an **existing** local CA, run `bash scripts/repair-local-ca-key-usage.sh`, follow its restart/trust instructions, and retry. Do not delete CA keys or database volumes |
| `401` on `/me` | Expected before login; check session cookies after login |
| `403` on a write | Check Admin/Analyst role **and** fresh `X-XSRF-TOKEN` header |
| Page just says "Get started" | That's the current React starter, not a broken backend |
| Python script freezes before password prompt | Use PowerShell for interactive Python; Git Bash can be awkward with `getpass` on Windows |

Keep `.env`, `local-certs/`, `backups/`, and `tmp/` out of Git plz, and don't paste passwords, CSRF tokens, or private keys into issues or screenshots as well plz. If you get stuck, share the **command, error and relevant logs**. We'll figure it out and get it working :3
