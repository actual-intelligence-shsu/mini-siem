# Detection engine & alerts development guide :3

**Big docs update:** This document started as a DET feature-branch guide. DET-01 through DET-08, incidents, dashboard/report APIs, and HTTPS are now present in the combined backend; references below to future branches or old test totals are historical. Follow [First-Time Setup](first-time-setup.md) to run the current app, and [Acceptance Foundation](acceptance-foundation.md) for the final rule fixtures.

Hi guys!! We've reached the part where the Mini-SIEM stops being a box that just *stores* logs and starts being a box that *notices suspicious things*. BIG PROGRESS!!!!!

**Friendly disclaimer:** This is a development explanation, not a promise that every planned feature is finished or that every security rule is production-grade (if the tests pass, it gets a LGTM in my eyes). I may have misunderstood part of the design esp bc i was doing this part late at night, so if anything sounds confusing please ask Erik (or whoever is working on that area)! The User Requirements Specification and System Design remain our central source of truth so if something isn't aligned plz lmk. You absolutely do not have to be deep in the weeds to understand this document :3

## 1. What does this section actually do?

- **Security event:** A log entry describing something that happened, e.g. an unsuccessful login or a firewall-denied connection. The existing ingestion code turns varied JSONL records into consistent `event` rows.
- **Detection rule:** A test for suspicious behavior, e.g. at least *five* failed logins by the same account within *ten minutes*.
- **Rule match:** One case where the evidence meets a rule's condition
- **Alert:** A saved notification that the rule matched. It records the severity, explanation, supporting event IDs, and the configuration in use.
- **Alert disposition:** What an analyst says about the alert: New, In Review, Escalated, Resolved, or Dismissed. Dismissal requires a reason. Changing it is audited.
- **Incident:** A separate investigation/case that could link multiple alerts

Simple example: someone logs in incorrectly five times within ten minutes. The first four rows are still valid events, but there is **no DET-01 alert yet**. The fifth row satisfies the threshold. Mini-SIEM creates an alert and links all five rows as evidence. If you upload the same file again, ingestion detects the duplicate events and doesn't create five more alerts. That's the job of this branch (and if it fails im gonna cry!!)!!

## 2. What is implemented?

- `DetectionRules.java`: ordinary Java rule logic (deliberately separate from SQL so threshold and boundary behavior can be tested)
- `DetectionEngine.java`: reads persisted events, gets the latest settings/account context, evaluates the rules, saves alerts, links evidence, and avoids duplicate matches with a SHA-256 `match_key`.
- `IngestService.java`: now runs detection **inside the import transaction**. Successful batches finish with `status=COMPLETED`, `detectionStatus=COMPLETED`, and an `alerts` count. If the rule engine fails, the import rolls back rather than leaving half-written evidence.
- `AlertController.java`: analyst/admin alert queue, detail and status/disposition endpoints.
- `RuleSettingsService.java` and `DetectionAdminController.java`: admin-only rule listing, configuration updates (new revision rows), enabled switches, and manual batch re-evaluation.
- William's `AuditService`: used to record successful alert status changes, rule setting edits, enable switches, and manual reruns.
- `DetectionRulesTests.java` and `DetectionIntegrationTests.java`: nine threshold/boundary tests and three PostgreSQL integration tests in addition to the original tests.
- Sixteen example JSONL files in `sample-data/detections/`: one positive example and one below-threshold control for each rule. Brady's original sample data is unchanged.

No new Flyway migration was needed: V1 already created `rule`, `rule_setting`, `alert`, and `alert_event`; V2 seeded DET-01 through DET-08; V3 added indexes; V4 protects historical evidence against updates. New settings are *inserted* as revision rows, not edited in place. This is professional grade code that even Burris would be proud of (I hope).

## 3. The eight required detection rules

| Rule | Everyday explanation | Alert level | What the saved evidence shows |
| --- | --- | --- | --- |
| **DET-01** | Five failed logins for one account within ten minutes | Medium | Account, count, time window, linked failures |
| **DET-02** | Three MFA prompt denials in five minutes; an approval within five minutes after the denial burst is extra suspicious | Medium / High | Denials, optional later approval, time window |
| **DET-03** | Login attempt by a currently Inactive or Terminated account; a successful login is worse | High / Critical | Account status, context revision, outcome, event |
| **DET-04** | Explicit privilege/group membership change, such as a Windows 4728 event | High | Event type and account/host |
| **DET-05** | An external IP makes ten denied connections to a private/protected destination across five distinct ports within five minutes | Medium | Source, target, denied count, port count |
| **DET-06** | A private/internal host makes an allowed outbound connection to a public IP on a non-approved destination port | Medium | Source/destination addresses and destination port |
| **DET-07** | One DNS source asks for 25 distinct subdomains of the same base domain in ten minutes | Medium | Source, base domain, distinct count, example names |
| **DET-08** | Current hourly volume is at least ten events and twice the mean of six preceding nonempty hourly buckets | Low | Current count, earlier average, bucket size |

The threshold values come from the existing Flyway V2 rule settings and can be changed by an admin. Rules can be disabled. No machine-learning model is involved.

**Important assumptions:** DET-04 uses a defined list of event types (such as `PRIVILEGE_ESCALATION`, `GROUP_MEMBERSHIP_CHANGE`, and Windows `4728`), For DET-05 and DET-06, this implementation treats RFC1918/loopback/link-local/IPv6 ULA addresses as internal. It obv doesn't know a real customer's network; a future admin-configurable network list would improve that if we have time. DET-08 requires six preceding *nonempty* buckets so a brand-new source doesn't produce a misleading "huge increase" alert. Actual performance at 100,000 events still needs measurement but we can do that later.

**Time details:** Window rules count only events with `time_quality=ORIGINAL`; events with unknown timestamps remain stored/searchable but aren't assigned to timed windows. DET-03 and DET-04 can still match without a trustworthy event timestamp. DET-03 uses the *latest effective account context* as of evaluation, which is different from the context attached to the event at its historical timestamp.

## 4. How an upload works now

1. An authenticated admin uploads JSONL to the existing `POST /api/v1/admin/ingest` route, selecting a matching enabled `sourceId`.
2. The existing normalizer checks the rows, rejects bad ones, and deduplicates exact copies.
3. `DetectionEngine.runBatch(batchId)` reads the new events **plus relevant earlier/later events** for time-window correlation. It applies the eight enabled policies.
4. New matches create an `alert` with a stable `match_key`, JSON metrics and rule-settings snapshot. `alert_event` links the evidence. For an existing MFA denial alert, a later approval can raise its severity to High **without opening another alert**.
5. The import batch finishes `COMPLETED`, and the response reports accepted/rejected/duplicate counts and **number of new alerts**. William's service audits the completed upload.

The `alerts` field counts **newly created alerts for this upload**, not the total saved alerts and not later severity upgrades. For example, one batch might create six alerts: five inactive-account attempts plus one five-failures burst.

For a batch containing only previously imported duplicate records, expect `accepted: 0`, `alerts: 0`, and `detectionStatus: "COMPLETED"`. A lack of new alerts isn't a sign that detection stopped working.

## 5. Endpoints the frontend can use

All paths begin with `/api/v1/`. The existing session cookies and CSRF protection still apply. See `docs/access-development.md` for login/CSRF flow. Unauthenticated requests normally return **401**. Analysts can read/update alerts; admin-only routes return **403** for analysts.

| Method / URL | What it does |
| --- | --- |
| `GET /api/v1/alerts?page=0&size=25` | Alert queue: most recent first. Returns `content`, `page`, `size`, `totalElements`. Maximum page size 100. |
| `GET /api/v1/alerts?status=NEW&severity=HIGH&ruleId=DET-03` | Optional exact-match filters for `status`, `severity`, `ruleId`, and `entity`; inclusive timezone-aware `from` / `to` timestamps filter by alert creation time. |
| `GET /api/v1/alerts/summary` | Alert totals by severity and status, plus the newest alert time; handy for Barbie dashboard summary cards. |
| `GET /api/v1/alerts/{id}` | One alert with reason, metrics JSON, rule-settings snapshot JSON, and linked evidence (normalized fields and raw JSON). |
| `PATCH /api/v1/alerts/{id}/status` | Change an alert's status, provide current `rowVersion`; dismissal requires `dispositionReason`. Audited. |
| `GET /api/v1/admin/detections/rules` | List all rules, enabled states, latest settings and revision numbers (admin). |
| `PUT /api/v1/admin/detections/rules/{ruleId}/settings/{settingName}` | Append a new validated setting revision, e.g. `{"value":7}` (admin). Audited. |
| `PUT /api/v1/admin/detections/rules/{ruleId}/enabled` | Enable/disable a rule with `{"enabled":false}` (admin). Audited. |
| `POST /api/v1/admin/detections/batches/{batchId}/run` | Re-evaluate an existing batch, e.g. after changing an account context or rule threshold (admin). Audited. |

**Example of changing alert status** (after authenticating and fetching a fresh CSRF token):

```http
PATCH /api/v1/alerts/42/status
Content-Type: application/json
X-XSRF-TOKEN: <token from /api/v1/session/csrf>

{"status":"DISMISSED","dispositionReason":"Confirmed planned test run","rowVersion":1}
```

The response includes the updated alert and evidence. If another analyst updated the alert after you opened it, the stale `rowVersion` causes **409 Conflict**; refresh to get the new version rather than overwriting your teammate. Valid statuses: `NEW`, `IN_REVIEW`, `ESCALATED`, `RESOLVED`, `DISMISSED`. Valid severities: `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`.

The `metricsJson`, `settingsSnapshotJson`, and `rawJson` fields in the alert detail are **JSON strings**, not pre-parsed JavaScript objects. The React frontend can parse/display them. Use text labels as well as the beautiful hot-pink theme colors; Critical/High still need to be recognizable. :3

## 6. Testing this branch on your Windows laptop

Start from a **fresh feature branch made from the latest `main`**, then copy the supplied overlay into the repo. Do not extract an old full repo over new main.

Run from Git Bash at the repository root:

```bash
docker compose up -d db
set -a
source .env
set +a
(cd backend && ./mvnw clean test) && bash scripts/db-smoke-test.sh
git diff --check
git status --short
```

**Expected target is 43 Java tests** (31 existing + nine rule tests + three new database integration tests), zero failures/errors, `BUILD SUCCESS`, and a passing database smoke test. This number assumes no other new tests landed on main rn. A successful local run has not yet been confirmed in this environment but ill get one done before PR and merging.

The automated tests check each rule's positive and below-threshold example, a five-failure burst across ingestion, inactive-account context and evidence links, duplicate uploads, optimistic status conflicts, a later MFA approval, and immutable settings revisions. These are unit/integration tests, not a performance certification.

### Try the demo JSONL files manually

There are eight pairs in `sample-data/detections/positive/` and `sample-data/detections/control/`, explained in `sample-data/detections/README.md`.

1. Ensure an admin application user exists and sign in (Hudson's access system).
2. Create and enable a `source` row with the correct category (`IAM`, `MFA`, `WINDOWS`, `FIREWALL`, `DNS`) for the file. Source IDs are local database-generated numbers, not hard-coded values. You can now create the source with `POST /api/v1/admin/sources` (see `administration-development.md`); no frontend management page is connected yet.
3. Upload the matching JSONL file via the admin ingestion route with session cookie and CSRF header. The API is multipart: fields `sourceId` (number) and `file` (JSONL upload).
4. Open `GET /api/v1/alerts`, or filter by the rule ID and click through to the evidence.
5. Compare positive and control files. **Use a separate source or a clean test database** for independent threshold comparisons, because the rule engine can legitimately combine events from more than one upload. This is a SIEM after all, it kinda just mashes everything together to figure out if there's security issues :3

For DET-03, a mere JSONL account name does not prove an employee is terminated. You must first create an `account` plus `account_context_revision` with status `TERMINATED` and an effective timestamp before now for account key `det03-terminated`. Brady's employee-context CSV can now be uploaded at `POST /api/v1/admin/context/import` after signing in as an admin!! See `administration-development.md` - do this BEFORE the event JSONL upload. Already-saved events are not relinked automatically.

## 7. Things that are *not* done yet

- **Incident management now has its own backend branch** (see [`incident-development.md`](incident-development.md)). Dashboard counts and the Barbie frontend are still separate sections; this detection guide covers alerts, not those screens.
- **Account-context CSV loading is now available** through `POST /api/v1/admin/context/import`, but it still needs an administrator to upload the file BEFORE importing related events. Simply merging the CSV doesn't load it. See `administration-development.md`.
- **Reports, backup/restore** and other acceptance workflows are not part of this feature. The separate Event Search branch now adds `/api/v1/events` and event details; see [event-search-development.md](event-search-development.md).
- **Tuning/performance:** No 10,000-events-in-five-minutes benchmark or full 100,000-event acceptance run has been executed here; do not claim those goals are met just because 43 unit/integration tests pass locally plz, we actually gotta stress test it later. Scans currently review relevant time ranges; larger production loads would benefit from bounded/entity-specific SQL and additional indexing.
- **Network classification:** Using private versus public IP ranges is a classroom default, not a configurable company asset inventory.
- **Rule configuration changes** affect new evaluations; existing alert settings snapshots remain as written. Re-evaluating old batches uses the current configuration and can add new matches. There is no full historical "what would have happened under the old rule revision?" simulator.
- **Audit limitations:** Status and admin rule changes audit successful changes through William's service after their database operations. For enterprise-grade guarantees, a transactional outbox would make business-change/audit delivery atomic across crashes. That is beyond this first capstone pass.

Again, if u have questions, plz DM either Erik or anyone else working on the backend!
