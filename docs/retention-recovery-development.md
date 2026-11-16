# retention + recovery checks!!!

OKAY we have most of the backend now, but one thing the URS still asks for is **controlled deletion of old data**. security logs can't just live in PostgreSQL forever unless we somehow magically get infinite storage

**BIG WARNING:** this is the first intentionally DESTRUCTIVE backend operation. plz test it on fake data and make a backup FIRST. this is especially relevant if you make any special new data and dont commit or store it anywhere and then accidenatlly nuke it. plz dont do that.

## 1. why this branch exists

- `DATA-03` / `PERF-07`: an admin needs a clear retention/purge action for old events.
- `DATA-04`: alert evidence and incident relationships need to stay consistent afterward.
- `FR-29` / `SEC-05`: retention is audited, and Analysts can't erase audit history.
- `REC-01..03` / `AC-11`: we already had backup/restore shell scripts. this branch makes their checksum check safer and adds a way to inspect the restored database. **Big docs update note: the Admin backup POST route has since been added, but it still calls the host-side script and cannot run inside the HTTPS backend container as deployed. A web restore route is not present.**

## 2. two-step admin retention

These are real backend endpoints, not React screens (the frontend team still needs to make that UI!):

| Request | What it does |
| --- | --- |
| `GET /api/v1/admin/retention/preview?before=2026-01-01T00:00:00Z` | Shows the EXACT count of affected events, alerts and incidents, without changing data. |
| `POST /api/v1/admin/retention/purge` | Deletes only when you explicitly confirm the count you previewed. |

**ADMIN only!** An Analyst receives 403; a visitor without login receives 401. The POST also needs Hudson's normal session cookie + `X-XSRF-TOKEN` header. Never let the React UI send this automatically just bc someone changed a date filter (Prof Greenberg will probs try everything he can to break it)

Example preview (fake numbers!):

```json
{
  "before": "2026-01-01T00:00:00Z",
  "events": 100,
  "alerts": 4,
  "incidentsAffected": 2
}
```

To confirm those **same** counts, the admin must send:

```http
POST /api/v1/admin/retention/purge
Content-Type: application/json
X-XSRF-TOKEN: <the token from your logged-in session>
```

```json
{
  "before": "2026-01-01T00:00:00Z",
  "expectedEvents": 100,
  "expectedAlerts": 4,
  "expectedIncidents": 2,
  "confirmation": "PURGE"
}
```

If new data arrived or another admin already changed the counts, the backend returns **409 Conflict** and changes NOTHING. Preview again. Wrong confirmation, empty selection or future date returns **400**. A successful request returns the actual deletion counts plus its audit ID.

**What does `before` mean??** It means `event.received_at` is strictly **before** that exact ISO timestamp. Not `occurred_at`. So a historical log from 2024 that Brady imports *today* doesn't get deleted just bc its original event date was old. This is a deliberate retention policy; the admin is choosing which **stored** events are old. A record exactly on the cutoff stays. Ideally plz make the UI label say **"Received before"** so nobody mistakes it for event occurrence time.

## 3. what happens to connected records

One event might be evidence for an alert, and that alert might be attached to an incident. PostgreSQL uses RESTRICT foreign keys, so we can't just delete the event first and hope for the best lol

The policy for this first version is:

1. Select all events received before the chosen time.
2. Select **every alert supported by at least one selected event**, even when it also links to a newer event. Doing this avoids leaving incomplete/partly deleted alert evidence behind.
3. For each affected incident, **append** an authored note explaining how many alert links were removed.
4. Remove those incident-alert and alert-event relationships, then the affected alerts, then the old events. **Keep the incidents, their titles, status, ownership, resolutions, and original notes.**
5. Insert a `RETENTION_PURGE` success audit with cutoff and counts in the SAME transaction.

If any step fails, PostgreSQL rolls the whole thing back. The controller attempts a separate FAILURE audit for rejected operations too.

What stays: source definitions, import-batch metadata/counts (these remain **import-time** totals!), rejected-row history, accounts/context revisions, detection rules/settings, application users, incident cases/notes, and audit history. The original alert evidence cannot be restored without restoring a prior database backup.

The old incident will now have fewer linked alerts, but its retention note and the admin audit clearly explain why. This is better than a mystery case with missing evidence (esp bc we might assume there's a bug if we saw what looked like a broken case bc of this)

## 4. backup + restore (run by us for now)

We ALREADY had `scripts/db-backup.sh` and `scripts/db-restore.sh`, and we're keeping them.

This branch tightens two things:

- Backups get private file permissions (`umask 077`). Keep `.dump` and `.dump.sha256` together, outside the database's Docker volume. Copy them to another safe disk if you want recovery from laptop failure.
- Restore now checks that the SHA-256 hash belongs to the ACTUAL file you selected, not just any filename recorded in the checksum text. After `pg_restore`, it also runs `scripts/db-integrity-check.sh` before declaring completion.

The new `db-integrity-check.sh` is **read-only**. It prints user/source/event/alert/incident/note/link counts and checks that alert-event, incident-alert and incident-note references aren't broken. Useful before/after restore, and after testing retention.

```bash
# From repo root, after Docker and .env are configured
bash scripts/db-integrity-check.sh
bash scripts/db-backup.sh
```

**Practicing AC-11** (please use a disposable development database with our known seed data so u dont nuke anything important u wanted to add; RESTORE REPLACES the current data!):

1. Import a fixture, create an incident with a note, then run `bash scripts/db-integrity-check.sh > backups/before-restore-check.txt`.
2. Run `bash scripts/db-backup.sh`, note the printed `.dump` filename, and keep its `.sha256` file.
3. Make an obvious change AFTER the backup, e.g. create a unique test source with the admin endpoint or change the test incident status. Confirm the change really saved.
4. **Stop the Java backend and other writers**; run `bash scripts/db-restore.sh backups/<your actual filename>.dump`. It asks for the literal word `RESTORE` and makes a protective snapshot before replacing anything.
5. Run `bash scripts/db-integrity-check.sh > backups/after-restore-check.txt` and compare the two with `diff -u backups/before-restore-check.txt backups/after-restore-check.txt`. The test change should be gone and the earlier event/alert/incident links and counts should be back.
6. Restart the backend and run `bash scripts/db-smoke-test.sh`. Save the commands/output and machine details for your AC-11 submission evidence.

All this is an **operator (us) workflow**. It isn't safe to have an HTTP request run `pg_restore` while the same Spring Boot process is writing to PostgreSQL. The System Design calls for maintenance mode, allowlisted backup IDs, `backup_job` tracking, and auditable web-initiated backups/restores. **A host-side Admin backup action and `backup_job` row now exist**, but the HTTPS container cannot execute that host script as configured; a restore API/maintenance barrier is not implemented. These scripts/verification still cover the manual recovery path bc it's easier. We cant say full REC-01..03 are acceptance-complete until we prove the workflow and records recovery/audit evidence.

## 5. tests and local setup

The branch adds real PostgreSQL integration tests for preview counts, received-vs-occurred time, evidence/incident consistency, original notes, successful audit, stale preview, wrong confirmation, repeated preview and a real SQL-failure rollback. There's also a real HTTP test for Analyst/Admin access and missing CSRF.

## 6. what's still left after merging?

- **Backend ops:** make the existing host-script Admin backup route work safely in the HTTPS deployment, and decide the supported restore/maintenance workflow. `backup_job` exists, but a complete Admin jobs list/restore API does not. We intentionally did NOT try to squeeze a dangerous online restore into this branch. (Manual scripts are useful in the meantime.)
- **Network/security:** local browser HTTPS using our project CA now exists; still verify browser trust, real user cookies, role checks and no leaked secrets.
- **Testing:** scale seed, 10k import, five-session backend benchmark and an isolated restore rehearsal now have tooling. Save actual results and finish the 60-minute browser-integrated stability, detection fixture evidence, and AC-11 final walkthrough.
- **Frontend:** Login, Dashboard, Events, Alerts, Incidents, Reports and Admin pages (including a **two-step** retention confirmation form), all calling the real APIs!

## Windows note for the Admin Backup API (Kahner branch)

The new `/api/v1/admin/backup` endpoint runs our existing `scripts/db-backup.sh`.
When Java starts a program simply named `bash` on Windows, it might pick **WSL Bash**
instead of the **Git Bash** we use for this repo. That makes the backup test fail
with exit code 1 even though the database itself is healthy.

`BackupService` now looks for Git for Windows' `bash.exe` automatically on Windows;
Linux continues using ordinary `bash`. Normally **you do not need an extra setting**.
If you installed a portable/custom Git distribution, plz set an optional local override
in your ignored `.env` (replace the path with the actual one on YOUR computer):

```bash
BACKUP_BASH_EXECUTABLE='C:/path/to/Git/bin/bash.exe'
```

Then run `set -a; source .env; set +a` before Maven, as usual. Plz never accidentally commit your
`.env`. If the backup script fails, the nested exception now includes its real
error output, so we can tell a Bash-path issue from a Docker/pg_dump failure.
The backup test writes and cleans up a real temporary `.dump` file
