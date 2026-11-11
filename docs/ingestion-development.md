# Event ingestion - team guide

This guide explains the part of Mini-SIEM that brings security logs into our database. You don't need to know how the whole backend works to follow it! If you're setting up the project for the first time, start with [Database Quickstart](database-quickstart.md).

**Current status:** The ingestion code is in place and its automated tests passed locally on November 10, 2026 (13 tests across the backend, with no failures). Some connections to other features are still waiting on those features to be merged. That's expected at this stage tho :3

## What ingestion does

A security log is a record of something that happened, such as a login attempt, a server action, or a network connection. Different systems describe the same kinds of information in different ways. Our ingestion code makes those records consistent enough for Mini-SIEM to store and, later, analyze them!

For each uploaded file, Mini-SIEM:

1. **Reads the log entries.** We currently accept **JSONL** files. JSONL means *one JSON object on each line*, so a file can hold many events without wrapping them in a big JSON array.
2. **Checks each line.** If a required field is missing or invalid, that line is rejected with a readable explanation. Other valid lines can still be saved.
3. **Normalizes the values.** For example, `username` can become `account_key`, `failed` can become `FAILURE`, and timestamps with time-zone offsets are converted to a consistent UTC time.
4. **Skips exact duplicates.** Reimporting the same record from the same source won't create another copy of that event.
5. **Saves the results in PostgreSQL.** The upload gets a batch ID, saved events, and records of any rejected lines.

This makes the data ready for searching and detection rules once those features are connected. **Saving an event does not currently run detection rules or create alerts.**

## What a log file looks like

For example, these are two lines from an IAM (login-related) file:

```jsonl
{"timestamp":"2026-11-09T18:00:00Z","event_type":"login","outcome":"failure","username":"bbee","host":"iam-gateway"}
{"timestamp":"2026-11-09T18:01:00Z","event_type":"login","outcome":"success","username":"bbee","src_ip":"203.0.113.10"}
```

Each line is a separate event. The program reads `username` as the account identifier (`account_key`) and stores `event_type` and `outcome` in a consistent format. It also keeps the original JSON in case we need to see exactly what was uploaded.

**Every event needs** `event_type` and `outcome`. Some sources need one or two extra fields:

| Source category | Extra required fields | What it represents |
| --- | --- | --- |
| `IAM` | `account_key` | Logins and identity/account activity |
| `MFA` | `account_key` | Multi-factor authentication activity |
| `WINDOWS` | `host` | Windows computer/server activity |
| `LINUX` | `host` | Linux computer/server activity |
| `FIREWALL`, `WEB_GATEWAY`, `NETWORK` | `src_ip`, `dst_ip` | Network traffic |
| `DNS` | `domain` | Domain-name lookups |

You can use familiar alternate names in the input: `username` for `account_key`, `hostname` for `host`, `source_ip` for `src_ip`, `destination_ip` for `dst_ip`, `type` for `event_type`, and `result` for `outcome` (among a few others). The files in [`sample-data/events/`](../sample-data/events/) show examples for all six main categories.

Other useful fields include `timestamp`, `dst_port`, and `base_domain`. Timestamps should use an ISO 8601 date and time with a time zone, such as `2026-11-09T18:00:00Z` or `2026-11-09T12:00:00-06:00`. If a timestamp is missing or cannot be understood, the event can still be saved, but its event time is marked `UNKNOWN`. We do not invent a time for it. For DNS records, `base_domain` is helpful for names with endings such as `.co.uk`; the simple automatic fallback assumes the last two parts of a domain are its base domain.

A JSONL file contains event data. **Employee/account-context data is a separate CSV import**, so please don't put account-context rows into these event files.

## What gets saved

These tables already exist in PostgreSQL (created by our Flyway database migrations):

| Table | What it stores |
| --- | --- |
| `source` | Which system the file came from and its category (such as `IAM`). |
| `import_batch` | One record for each upload, including counts of accepted, rejected, and duplicate lines. |
| `event` | Each accepted security event and its original JSON. |
| `rejected_record` | The line number and reason when a log entry cannot be accepted. |
| `account` and `account_context_revision` | Account identifiers and their status/department/privilege history, when that information has been imported separately. |

An upload must be connected to an **existing, enabled `source`**. The `sourceId` is that source's database ID; it isn't an event type or a random number we choose. The database does **not** currently seed a source for every sample file.

If an event's `account_key` matches an account already in the database, ingestion links that event to the account. When the event has a valid timestamp, it looks for the latest account-context revision effective by that time. If there is no matching account or revision, the event is still saved with its original account key. That's useful because logs can arrive before account information does.

For duplicate checking, the code creates a **fingerprint**, which is just a repeatable identifier calculated from the source ID and the original JSON content. PostgreSQL prevents the same fingerprint from being stored twice for one source. Reordering JSON field names doesn't make a new event, but changing the actual record content can.

## How to test it right now

### 1. Run the automated tests

Start Docker Desktop and follow [Database Quickstart](database-quickstart.md) to set up `.env`, certificates, and PostgreSQL. Then open **Git Bash in the repository's main folder** (the folder containing `compose.yaml`) and run:

```bash
docker compose up -d db
set -a
source .env
set +a
(cd backend && ./mvnw clean test)
```

Look for `BUILD SUCCESS` and `Failures: 0, Errors: 0`. The tests check normalization, required fields, duplicate handling, controller permissions, and real PostgreSQL inserts. The database integration tests create temporary example records and roll them back afterward, so they don't leave test accounts and events in your database.

You can also check the database foundation with:

```bash
bash scripts/db-smoke-test.sh
```

A passing smoke test says `PASS: Smoke test rolled back all sample records`.

### 2. Check the upload endpoint

In one Git Bash terminal, start the backend and leave it running:

```bash
bash scripts/run-backend.sh
```

In a **second** Git Bash terminal, from the same repository folder, try:

```bash
curl -i \
  -F "sourceId=1" \
  -F "file=@sample-data/events/iam.jsonl" \
  http://localhost:8080/api/v1/admin/ingest
```

**For now, `401 Unauthorized` is the expected response.** It means the route exists and refuses an upload from someone who hasn't signed in. This request does not actually import the file. `sourceId=1` is only a placeholder in this example; a future successful upload will need the ID of a real enabled source.

A `403 Forbidden` means the request has a user identity but isn't authorized as an active administrator. A `404 Not Found` on this route, especially after updating files, can mean an older backend is still running on port 8080. Stop the old Java process and start the updated backend. A disabled or missing source can also produce a 404 **after** a request passes authentication.

When the login integration is available, the intended upload is `POST /api/v1/admin/ingest` with two multipart form fields: `sourceId` (the source's ID) and `file` (the JSONL file). An authorized upload returns a batch ID, accepted/rejected/duplicate counts, and any rejected row numbers and reasons.

**For now, the response also says `detectionStatus: "PENDING"` and `alerts: 0`.** The database batch stays `PROCESSING` because detection has not been connected yet. Those values do **not** mean the detection rules ran and found zero threats.

## How this fits with the rest of the team

The notes below describe **what exists in the repository snapshot used for this feature**. Teammates may already be working on newer code in their own branches. Nothing here is meant as surprise homework or a request to rewrite someone else's feature!

**Hudson - sign-in and access control**

- **Exists now:** The ingestion controller checks for a signed-in user with the `ADMIN` role. The service also checks that `app_user` contains an active administrator with the same username.
- **Not in this snapshot yet:** The actual sign-in/session implementation that supplies that user identity and role to HTTP requests. Because of this, anonymous uploads currently get 401.
- **Needed for a real upload:** After the access module is merged, the controller must recognize the signed-in administrator. Its current check uses the servlet user principal's name and `isUserInRole("ADMIN")`.
- **Who handles the connection:** **I'll review and adapt the ingestion side** to Hudson's finished access code and test the roles. Hudson doesn't need to change his implementation just because this document describes the current expectation; I'll coordinate if anything needs agreement.

**William - audit logging**

- **Exists now:** The database already has an `audit_entry` table. Ingestion saves upload batches and events.
- **Not connected yet:** Ingestion does **not** currently call a shared `AuditService`, and that service isn't present in the snapshot this work started from. The exact shared method signature has not been agreed on here.
- **Needed later:** When the audit service is available, record the upload action, which administrator performed it, and the result, without putting passwords or unnecessary sensitive data in audit details.
- **Who handles the connection:** **I'll review William's actual service when it is available and add the ingestion call.** William doesn't have to guess what arguments my code wants or change his work preemptively.

**Brady - example account data and security logs**

- **Exists now:** There are small fictional JSONL files in `sample-data/events/`. Ingestion can match an event's `account_key` to account records **if those records have already been saved**.
- **Not connected yet:** Brady's account-context CSV is separate from the event JSONL importer. This snapshot doesn't include an account-context CSV upload endpoint or automatic CSV-to-database loading.
- **Helpful for testing:** Security logs should reuse the exact `account_key` values from the account data so the two datasets can be linked. For example, a login from a terminated account makes a useful future detection test.
- **Who handles the connection:** **I'll review the datasets and take care of ingestion-side mismatches or integration fixes** as we put the pieces together. Brady can focus on making realistic, consistent sample data.

**Detection, administration, and frontend - remaining project connections**

- **Detection engine:** The database has eight seeded **rule definitions**, but the Java rule-processing engine and automatic alert creation aren't included in this snapshot. The remaining implementation must check accepted events (including the relevant earlier time windows), create alerts and event-evidence links, and mark batches complete after processing. **I'll handle the ingestion-side hookup and review any mismatches** when that feature is ready. This document doesn't assign the detection engine to anyone...and I'll probs do it tomorrow or smth unless any of yall grab it first :3
- **Source and user setup:** The database tables exist, but there are no default admin logins or source definitions seeded. The application still needs a way to create an active administrator and enabled sources before real uploads can work. **I'll help review and fix the ingestion integration** once the administration/access pieces are available.
- **Frontend:** There's no finished upload screen connected to this endpoint in the snapshot. A future administrator-facing screen can send the same `sourceId` and `file` fields. **I'll check and fix the ingestion API side** when the frontend is hooked up.
- **Other acceptance work:** Project-required HTTP rate limiting (429), HTTPS for the application, and the 10,000-event import **plus detection** performance check still need system-level integration/testing. These are not complete just because ingestion's unit tests pass. The current Java code limits uploads to **50 MB**, **20,000 lines**, and **65,536 characters per line**. Oversized lines are rejected individually; a file over the upload limit or row-count limit is rejected as a whole.

**Important for everyone:** If something is missing, inconsistent, or breaks when another branch is merged, **I'll review it and handle the necessary ingestion-side fixes myself**. I'll ask questions where our modules need to agree on a shared format or method. Nobody needs to panic, reverse-engineer this guide, or fix their code on my behalf. We're building this together and it'll all mesh in the end dw :3

## Where the code lives

The implementation uses our existing **Java 21 + Spring Boot 4 + PostgreSQL 17 + Flyway** setup:

| File | Plain-English job |
| --- | --- |
| `IngestController.java` | Receives the HTTP file upload and checks permission. |
| `IngestService.java` | Reads the file, saves events, counts duplicates, and stores rejected-line reasons. |
| `EventNormalizer.java` | Makes different field names and values consistent. |
| `SourceAdapter.java` and `SourceAdapters.java` | Check the extra required fields for each source type. |
| `NormalizedEvent.java` and `IngestSummary.java` | Small data containers for an event and the upload result. |
| `InvalidRecordException.java` | Gives understandable reasons when a line is invalid. |
| `backend/src/test/java/edu/shsu/minisiem/ingestion/` | Automated tests for this feature. |

You can find these Java files under `backend/src/main/java/edu/shsu/minisiem/ingestion/`. The code uses Spring's regular `@RestController`, `@Service`, `@Transactional`, and `JdbcTemplate` features, plus Jackson for JSON. Those are standard features provided by our tech stack; no extra ingestion framework or fancy external library was added!! (please don't add extra frameworks / external libraries so Prof Greenberg doesn't smite us for not having it in the system design..)

For the complete project requirements and planned flow, see [User Requirements Specification](user-requirements-specification.md) (FR-04 to FR-08) and [System Design](system-design.md) (Sections 3.1, 3.3, and 4.1).

If yall have any questions just dm me! (this is Erik / Dohinkus)