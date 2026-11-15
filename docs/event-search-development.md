# Event search + investigation guide :3

okie!! we can FINALLY look through the logs without opening a bunch of random JSONL files one by one lol. this is the backend search thingy for the Events page the frontend team is designing, plus an event detail view so analysts can actually investigate stuff.

**disclaimer as always:** plz take this with a grain of salt!! this explains what the code in *this branch* does, not what the entire completed SIEM can do yet. if i misunderstood something or a description seems cursed, just ask me and we can check the implementation together. the URS and System Design are the requirements even if i messed up smth here :')

## 1. what are we searching, exactly?

A **security event** is one accepted log record saved in PostgreSQL's `event` table. For example, a failed login at 3 PM, a DNS request, or a firewall connection.

A **source** is where a log came from, such as a named IAM or firewall input. A **category** is the type of log, such as `IAM`, `MFA`, or `DNS`. A **batch** is one upload of a file. They aren't the same thing!

An **alert** is what DET-01 through DET-08 might create *from* events. An event can have **zero, one, or several** associated alerts. A normal login with no alert is still searchable. Very important!! Otherwise we'd only ever see suspicious things and be unable to find the ordinary surrounding activity.

**What this branch adds:** a read-only, paged search API and a detailed event API. They live in `backend/src/main/java/edu/shsu/minisiem/investigation/`, which is the package our System Design reserved for analyst investigation features.

**What it doesn't add:** the actual React Events page, saved searches, the React Incidents page, dashboard graphs, CSV export, and the full 100k-event performance benchmark. Those are different workstreams. No new library or Flyway migration was needed here.

## 2. endpoints (Analysts and Admins)

| Route | What it does |
| --- | --- |
| `GET /api/v1/events` | A paginated list of the accepted events. Can combine a bunch of filters. |
| `GET /api/v1/events/{id}` | One event's normalized info, original JSON, account context, and linked alerts. |

They're both protected by Hudson's existing session/role configuration. An unauthenticated request should get **401**. Both `ANALYST` and `ADMIN` accounts are allowed; a deactivated account is not. Since these are GET requests, there is **no CSRF header needed** to read them. You DO still need the session cookie from login!

If you haven't already signed in, follow the login/cookie steps in [`access-development.md`](access-development.md). The frontend should use the same logged-in session and `credentials: 'include'` when fetching from the backend. No new auth system needs to be invented.

## 3. how to search the events

Some examples (once you're logged in):

```http
GET /api/v1/events?page=0&size=25
GET /api/v1/events?category=IAM&outcome=failed
GET /api/v1/events?accountKey=bbee&from=2025-10-01T00:00:00Z&to=2026-12-01T00:00:00Z
GET /api/v1/events?sourceId=1&host=server01
GET /api/v1/events?sourceIp=192.0.2.10
GET /api/v1/events?destinationIp=203.0.113.20&domain=example.test
GET /api/v1/events?severity=HIGH
GET /api/v1/events?alertId=42
GET /api/v1/events?q=login
```

Filters can be combined. These are the currently supported query parameters:

| Filter | What it means |
| --- | --- |
| `page`, `size` | Page number starts at 0; default 25 rows, max 100 rows per page. |
| `from`, `to` | Inclusive time range for when the event **occurred**, using ISO 8601 with timezone (like `Z`). |
| `sourceId`, `batchId` | Exact source ID or upload batch ID. |
| `category`, `eventType`, `outcome` | Exact normalized values stored during ingestion. |
| `accountKey`, `host`, `domain` | Exact account/hostname/domain values. |
| `sourceIp`, `destinationIp` | Exact numeric IPv4 or IPv6 address. Hostnames don't work here. |
| `timeQuality` | `ORIGINAL`, `SUBSTITUTED`, or `UNKNOWN`. |
| `severity` | Only events associated with **at least one** alert of that severity. |
| `alertId` | Only evidence events linked to that particular alert. |
| `q` | A small convenience search over account, host, domain, event type, outcome, or source name. Case-insensitive and partial-match. |

You can use the search box for `q`, or the more precise filters when looking for one specific thing. The exact-match filters don't guess what you meant or search every field in a giant JSON object. `q` is limited to common searchable fields, not the original raw JSON, so it shouldn't mysteriously dredge up unrelated log text.

**Time gotcha:** `occurredAt` is when the activity happened, but `receivedAt` is when Mini-SIEM saved it. For a log with no usable original timestamp, `occurredAt` is `null` and `timeQuality` is `UNKNOWN` (we don't make up timestamps here). Those events **do appear** in an unfiltered search or with `timeQuality=UNKNOWN`, but they are excluded when `from` or `to` is applied. Unknown-time events sort after events with actual times.

**Severity gotcha:** severity belongs to **alerts**, not events. So `severity=HIGH` means "give me events used as evidence by a HIGH alert," not "this event itself has a severity field." If an event links to two matching alerts, it still appears **once** in the search results.

If a search has no matches, `content` will just be an empty list and `totalElements` will be 0. That's normal, not an error. On the other hand, invalid paging, invalid IP filters, or a backwards time range should get HTTP **400**. Bark bark, we will not ask PostgreSQL to figure out whether `not-an-ip` is an IP address.

## 4. what the list returns

Here's a simplified example of the response. IDs and times are just examples; they aren't guaranteed to exist in your local DB, I just like examples bc for me personally it's the easiest way to actually understand what's going on.

```json
{
  "content": [
    {
      "eventId": 123,
      "batchId": 12,
      "sourceId": 3,
      "sourceName": "brady-iam-demo",
      "occurredAt": "2026-11-10T13:00:00Z",
      "timeQuality": "ORIGINAL",
      "receivedAt": "2026-11-13T20:00:00Z",
      "category": "IAM",
      "eventType": "login",
      "outcome": "failed",
      "accountKey": "bbee",
      "host": null,
      "sourceIp": "192.0.2.10",
      "destinationIp": null,
      "destinationPort": null,
      "domain": null,
      "alertCount": 1
    }
  ],
  "page": 0,
  "size": 25,
  "totalElements": 1
}
```

The frontend can use this for a table: time, source/category, event type, relevant account/host/IP, outcome, and alert count. When somebody clicks a row, use its `eventId` to open the detail endpoint. You don't need to load every original JSON blob just to build a table.

Page 0 starts at the newest **occurred** timestamp, with `eventId` breaking ties so rows stay in a consistent order. Search queries are bounded to 100 rows per page rather than dumping the whole database to a browser.

## 5. what the event detail shows

```http
GET /api/v1/events/123
```

The response has these main parts:

- **`event`**: all the list fields above, using normalized names. In particular, `sourceName` and `sourceId` tell us which configured input it came from.
- **`rawJson`**: the original source record stored during import, as a JSON **string**. React can `JSON.parse()` it for a prettier display. Plz dont confuse it with the normalized `event` object; the two may use different field names!!
- **`fingerprint`**: the saved SHA-256 fingerprint used to avoid duplicated imports.
- **`baseDomain`**: normalized domain context if available.
- **`contextAtImport`**: the linked account-context revision (status, department, privilege, effective time) **if one was attached**. This is historical context, not necessarily the person's current status. It can be `null`.
- **`alerts`**: alert IDs, rule IDs, severity, status and reasons for alerts that include this event as evidence. The frontend can link each ID to `/api/v1/alerts/{id}`.

A `404 Not Found` means there is no event with that ID. It's not a sign that the database vanished, although if u actually did make ur db vanish, you'll probs be seeing it a lot.

For the Barbie Events page UI, I'd suggest a list/table on the left or main area, and a detail panel/modal when the user clicks a row. Tabs like **Normalized**, **Original JSON**, **Linked Alerts**, and **Account Context** would be nice. Cute pink is encouraged, but long JSON and timestamps need a readable normal font. The frontend team can decide the exact layout and im sure itll be super cute :3

## 6. a demo path with Brady's data

1. Start PostgreSQL and the backend with the existing scripts. Log in as an admin.
2. Create an IAM source (or use an existing enabled one) through the admin source API in [`administration-development.md`](administration-development.md).
3. Import `sample-data/Test Account Records.csv` through `POST /api/v1/admin/context/import` **before** importing new security logs.
4. Import `sample-data/events/brady-auth.jsonl` with that IAM source through `POST /api/v1/admin/ingest`.
5. Log in as an Analyst (or stay signed in as admin), then search `GET /api/v1/events?accountKey=bbee` or `?category=IAM`.
6. Open one returned event ID; inspect its normalized fields, original JSON, and any linked alerts.
7. Click a linked alert or use `?alertId=...` to show just that alert's evidence events.

If your DB already has those exact sample records, the importer will skip duplicates. Don't delete the database or change event records just to make a fresh demo.

## 7. where the code is and how to test

| File | Why it exists |
| --- | --- |
| `investigation/EventController.java` | The two GET routes and parsing the incoming filters. |
| `investigation/EventQueryService.java` | Parameterized SQL, filtering, pagination and the response objects. |
| `investigation/EventQueryIntegrationTests.java` (test tree) | Real PostgreSQL checks for time, source/account filters, severity, alert links, details, paging, and bad input. |
| `investigation/EventHttpIntegrationTests.java` (test tree) | Real HTTP login, analyst access, anonymous 401, bad filters, and event detail. |

From the repo root in Git Bash (with `.env` and local DB certificates already set up):

```bash
docker compose up -d db
set -a
source .env
set +a
(cd backend && ./mvnw clean test) && bash scripts/db-smoke-test.sh
```

Look for `BUILD SUCCESS`, zero failures/errors, and the smoke-test `PASS`. This branch adds **7 tests**, so the expected suite is **61** if you're starting with the same 54-test `main` snapshot. I didn't run the full PostgreSQL tests in this environment, so please don't PR/merge just from reading this doc; run them on your laptop first. Unless ofc I forget to push this as I have for some of the past branches and by the time its pushed its already merged into main.

## 8. limitations / stuff for later

- **No saved search or attaching standalone events to incidents yet.** FR-11 is desired, and the new incident management API is documented in [`incident-development.md`](incident-development.md).
- **No general event export yet.** Reporting/export is still a separate module.
- **No performance claim yet.** We use the existing V3 indexes and bounded pages, but the 100k-event / under-five-second search acceptance test still needs to be benchmarked on the actual test machine.
- **No text search through entire `raw_json`.** That would be a larger and slower feature and isn't needed for the basic URS search.
- **No extra audit rows for every read/search.** William's audit log records important changes; this read-only endpoint doesn't change saved state.
- **Read-only by design.** An event's normalized fields and original source data aren't editable through this endpoint.

If something weird happens while connecting it to the frontend, plz tell me what request + response u got and we can figure it out together. And then we can BOTH be confused at why it isnt working instead of only one of us being confused (jk hopefully it isnt too hard to solve) :3
