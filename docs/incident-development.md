# Incident management + investigation notes!

OKAY SO incidents are here now!! we can finally take a suspicious alert and turn it into an actual investigation instead of just staring at a bunch of logs lol

**same disclaimer as always:** this is a guide to what *this branch* adds ONLY. the React Incidents page is a separate thing that the frontend team is working toward rn. plz say smth if u notice a discrepancy or if i forgor anything!!

## 1. what's an incident?

- **Event:** one accepted security log record. maybe a failed login or a firewall connection.
- **Alert:** DET-01 through DET-08 thinks some event(s) look suspicious. it has a rule, severity, status and evidence events.
- **Incident:** a case an analyst creates to investigate **one or more alerts**. it has a title, description, severity, status, optional owner, notes, and an eventual resolution.

For example, a DET-01 burst of failed logins and a DET-05 port scan might be two different alerts. An analyst can decide they're related and place BOTH in the same incident. We aren't automatically deciding they're the same attack; manual grouping is all FR-21 requires and it's easiest for US to implement even if a fancier feature would be sweet in a real prod system.

**Where stuff lives:** `backend/src/main/java/edu/shsu/minisiem/investigation/IncidentController.java` defines the HTTP routes, and `IncidentService.java` does the PostgreSQL queries and transactions. We already had Lia's `incident`, `incident_alert`, and `incident_note` tables from Flyway V1. V4 also already prevents overwriting historical notes!!

## 2. endpoints

These are available to signed-in **ANALYST** and **ADMIN** users. Hudson's session checks + CSRF protection are reused; we are NOT adding a new authentication method. Every mutating request needs the usual `X-XSRF-TOKEN` header and session cookie. See [`access-development.md`](access-development.md) for how login works.

| HTTP request | What it does |
| --- | --- |
| `GET /api/v1/incidents` | List cases; optional `status`, `severity`, `ownerId`, `page`, `size` filters. |
| `GET /api/v1/incidents/{id}` | Open a case, including linked alerts/evidence event IDs and every note. |
| `POST /api/v1/incidents` | Create a case with one or more alerts. |
| `PATCH /api/v1/incidents/{id}` | Edit title, description, severity, status, or assignment; close with a resolution. |
| `POST /api/v1/incidents/{id}/alerts` | Attach extra alerts to a case. |
| `POST /api/v1/incidents/{id}/notes` | Append an author-stamped investigation note. |
| `GET /api/v1/alerts/{id}` | Existing alert detail now also includes an `incidents` array to navigate back to any related cases. |

All incident IDs, timestamps, authors, and row versions are generated/maintained by the server. Don't send your own made-up IDs for new incidents. Also, there is no delete-note or edit-note endpoint. Once a note is written, that's part of the investigation history. bark bark woof woof

## 3. creating a case

After logging in, suppose an alert's ID is `42`. The React frontend (or an API client) sends:

```http
POST /api/v1/incidents
Content-Type: application/json
X-XSRF-TOKEN: <your session token>
```

```json
{
  "title": "Suspicious activity on test account",
  "description": "Several related login alerts need investigation",
  "severity": "HIGH",
  "ownerId": null,
  "alertIds": [42]
}
```

The response is **201 Created** and includes the newly created incident. An `ownerId` is optional (unassigned is fine), but the `alertIds` list needs at least one real saved alert. Maximum **100 IDs per create/link request** to avoid somebody accidentally sending an enormous request. Duplicates in that list are ignored.

Allowed severities are `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`. The case starts in `OPEN`. We don't automatically change the alert's own status; an alert's disposition and an incident's status are two different things!!

## 4. listing cases and opening one

```http
GET /api/v1/incidents?page=0&size=25
GET /api/v1/incidents?status=OPEN&severity=HIGH
GET /api/v1/incidents?ownerId=5
GET /api/v1/incidents/12
```

Page starts at 0; size is 1–100 with default 25. The list is ordered by most recently updated case, then highest incident ID. Each list row has title, severity, status, owner ID/username, creator ID, dates, rowVersion and alertCount.

Detail returns the same `incident` summary plus `description`, `resolutionSummary`, an `alerts` list, and a `notes` list. Each linked alert includes its `alertId`, detection rule, severity/status, reason and `eventIds` evidence. The frontend can use an `eventId` with `GET /api/v1/events/{id}` to inspect the normalized and raw log.

We don't duplicate a huge raw event JSON object inside the case response. That would make it annoying to browse cases and we'd already have a perfectly good Event Detail endpoint for that LOL

## 5. assigning, editing, and resolving

There are four case statuses:

- `OPEN`: the case exists but hasn't necessarily been worked yet.
- `INVESTIGATING`: somebody is working through the evidence.
- `CONTAINED_MONITORED`: something is being watched/contained.
- `CLOSED`: the investigation is finished, and a resolution summary is required.

You can change several fields together with PATCH, but **every PATCH needs the current `rowVersion`**. When the server accepts a change, it increments that version. This protects against two people editing the same case and quietly overwriting each other (dr burris would be so proud rn, probably)

```http
PATCH /api/v1/incidents/12
```

```json
{
  "rowVersion": 1,
  "ownerId": 5,
  "status": "INVESTIGATING"
}
```

To close it:

```json
{
  "rowVersion": 2,
  "status": "CLOSED",
  "resolutionSummary": "Reviewed both sources; account secured and activity contained"
}
```

If you're trying to close without a nonblank resolution, that's **400 Bad Request**. A case may be reopened by setting `status` to `OPEN` or `INVESTIGATING` again, and its previous closure summary is cleared so it doesn't look like the reopened case is already resolved. If you need the old conclusion later, put the investigation details in an append-only note before reopening.

**Assignment gotcha:** leaving out `ownerId` keeps the current owner. To explicitly unassign a case send `"clearOwner": true`. New assignments must point to an **active** Analyst or Admin. If a previously assigned user is later deactivated, other analysts can still work the case and change its owner.

## 6. attaching more alerts + adding notes

To add a second alert while looking at a case, use its latest version:

```http
POST /api/v1/incidents/12/alerts
```

```json
{
  "rowVersion": 3,
  "alertIds": [57, 89]
}
```

The server locks the incident first, then locks alert rows in ascending ID order. That's the consistent order specified in System Design Section 6, so future edits involving both records shouldn't accidentally introduce an incident/alert deadlock. The links are kept in `incident_alert` and are never just a comma-separated text field. Sending already linked alert IDs does nothing and doesn't bump the version.

To save your findings:

```http
POST /api/v1/incidents/12/notes
```

```json
{
  "body": "Reviewed the authentication and firewall evidence. Checking with account owner next."
}
```

The response is **201 Created** and contains the refreshed incident detail. The note's author and timestamp come from the logged-in user and PostgreSQL, not from editable client fields. Notes are insert-only, and adding a note also bumps the incident version so another analyst knows their old edit may be stale.

Each note can be up to 4,000 characters; title up to 200; description/resolution up to 4,000. No standalone search-to-incident event attachment yet: FR-11 calls that **Desired**, while linking alerts and their event evidence covers the required FR-17..FR-21 workflow.

## 7. conflicts, audit, and the DB lock stuff

**409 Conflict** means your page has an old `rowVersion`. For example, you loaded version 2, but somebody else saved a note and bumped it to 3. The frontend should refetch the case, let you review the latest changes, then retry *if you still want to*.

**404 Not Found** means a requested case or alert ID doesn't exist. **400 Bad Request** covers invalid statuses, bad IDs, missing title, missing closure reason, invalid owner, bad paging, etc. **401/403** are handled by the existing security configuration. (And yes, CSRF still matters for PATCH/POST even when someone is signed in.)

**William's audit service** records case creation, updates/status changes, alert linking, and note additions. We don't repeat note body text in audit JSON; it's stored in the incident note record already. Audit entries are viewable through the existing admin audit endpoint.

**Transactions:** Create, edit, link and add-note happen inside small Spring transactions. A create with one nonexistent alert should roll back the ENTIRE incident rather than leave an orphan. Two people updating the same rowVersion won't both win: one update succeeds, and the other gets 409. PostgreSQL also detects deadlocks if one occurs, but the global Incident-before-Alert lock order is our main prevention strategy. We didn't add a complex automatic retry mechanism in this first student-sized implementation; any actual deadlock victim should be retried by a caller using the latest version.

Also note that updating an **alert's** status still uses `PATCH /api/v1/alerts/{id}/status` and its own `rowVersion`. Incident creation/linking does not secretly mark alerts as resolved. That's intentional.

## 8. tests and a mini demo path

The new tests check creating cross-rule cases, linked evidence, assigning/unassigning, closing/reopening, notes/author history, paging, invalid requests, stale versions, HTTP sessions/CSRF, and two concurrent editors. The HTTP test also checks real audit entries.

From the repo root (Git Bash, with Docker Desktop running AND the local TLS certs already generated) run this:

```bash
docker compose up -d db
set -a
source .env
set +a
(cd backend && ./mvnw clean test) && bash scripts/db-smoke-test.sh
git diff --check
```

For an API demo:

1. Start the app and sign in (follow [`access-development.md`](access-development.md)).
2. Import account context and Brady's sample event data as documented in the admin/ingestion guides.
3. Open `GET /api/v1/alerts`, grab an alert ID, and create an incident from it.
4. Attach a second alert, add a note, assign an owner, mark the case `INVESTIGATING`, and close it with a resolution.
5. Re-open `GET /api/v1/incidents/{id}` and verify everything persisted. Then open the source alert and see the incident link going back the other direction.
6. Log in using a second Analyst account and attempt a stale version update. The server should respond with 409 and **keep the first person's work**.

## 9. what still isn't finished

We still need the Barbie-themed React Incident page and the frontend API client. Dashboard/report aggregates, CSV exports, admin recovery/retention, browser HTTPS, browser E2E and the big URS performance runs are other workstreams. No automatic incident grouping, no direct arbitrary event-to-incident links, no full assignment notification system, and no user-facing delete incident action are added here bc our lovely little USR doesn't require them and it's WAY more work. Fixed scope = good scope.

I tried to keep everything pretty small: mostly plain SQL using the existing `JdbcTemplate`, two classes, and records for the response data. The goal is that we can actually open this code later and fix inevitable issues when it breaks bc perfect code is impossible :3
