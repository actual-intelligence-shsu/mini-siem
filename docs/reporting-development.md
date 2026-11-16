# Dashboard + reporting development guide!!!

**Big docs update:** This started as a reporting feature-branch guide. Since then, the repository gained retention tooling, local browser HTTPS, and backend performance/recovery test helpers. The complete React dashboard and final browser acceptance still need integration tho. For the current startup path plz use [First-Time Setup](first-time-setup.md).

This is the backend for the Dashboard/Home and Reports pages!! it reads the SAME events, alerts, and incidents that our other modules already save, so we dont have to make up numbers for the UI.

**the usual disclaimer!!** this describes the code in this branch, not every requirement in the whole finished app. if something sounds off plz check the URS and System Design bc those are the actual requirements. this is still just the backend piece only; it doesnt make the React pages for us (sadly)

## 1. why are we doing this?

An **event** is one accepted security log. An **alert** is a suspicious pattern identified by one of our DET rules. An **incident** is a case an analyst creates to investigate one or more alerts. This module just summarizes their saved records. It doesn't change evidence, recalculate detections, or close incidents.

Our URS wants a dashboard with open alerts by severity, recent important alerts, incident statuses, and time-based activity trends (FR-22). It also wants multiple reporting periods (FR-23), a refresh timestamp (FR-25), and an export (FR-30). OUT-04 also calls for event AND alert trends. The System Design already planned a `reporting/` package and these endpoints

**What this branch adds:** JSON summary endpoints for the website, plus CSV files for summary, alerts, or incident lists. **What the current main still needs:** the actual Barbie dashboard UI, live browser integration, complete admin backup/restore deployment, and final integrated acceptance evidence. Local HTTPS, retention and backend benchmark tooling have been added since this original reporting branch.

## 2. routes (Analysts and Admins)

| Route | What's in it |
| --- | --- |
| `GET /api/v1/dashboard` | Summary counts, recent important alerts, and a zero-filled event/alert trend. |
| `GET /api/v1/reports/summary` | Same summary format, just a nicer route for the Reports page. |
| `GET /api/v1/reports/export?type=summary` | Download a summary CSV of counts, breakdowns, and trends. |
| `GET /api/v1/reports/export?type=alerts` | Download alert rows in the chosen period. |
| `GET /api/v1/reports/export?type=incidents` | Download incident summary rows in the chosen period. |

They're read-only `GET` requests. An Analyst or Admin must be signed in (the existing session cookie works); no new password system and no CSRF token for GET. A visitor without a session gets 401. The controller also uses `AccessPolicy.requireAnalyst()` so a deactivated account can't continue viewing our data.

## 3. time ranges (very important so charts make sense)

Pick one of these:

```http
GET /api/v1/dashboard?period=1h
GET /api/v1/dashboard?period=24h
GET /api/v1/dashboard?period=7d
GET /api/v1/dashboard?period=30d
```

Default is `24h`. For a particular demo period or historical Brady logs, use **both** endpoints of a custom range:

```http
GET /api/v1/dashboard?from=2026-11-01T00:00:00Z&to=2026-11-14T00:00:00Z
GET /api/v1/reports/export?type=alerts&from=2026-11-01T00:00:00Z&to=2026-11-14T00:00:00Z
```

`from` and `to` must be proper ISO timestamps with an offset like `Z`, `from` must come before `to`, and a custom range can be at most 366 days. If you supply them, they override `period`. Missing one endpoint or an unknown period gives HTTP 400. Times in JSON are UTC.

**Important:** the filter is `[from, to)` — includes records exactly at `from`, excludes records exactly at `to`. that way adjacent reports dont double-count boundary records.

The trend buckets are 5 minutes for one hour, one hour for a 24-hour range, and one day for 7/30 days. For custom ranges we choose the bucket size based on how long it is. Empty buckets contain zero, bc a chart shouldn't pretend nothing exists just bc one hour was quiet. A bucket's `start` can be slightly before your exact `from` because it aligns to a normal UTC clock boundary; the counts themselves are still filtered to your exact range.

### which time are we counting?

- **Alerts:** `alert.created_at` (when the alert was created).
- **Incidents:** `incident.created_at` (when the case was created).
- **Events:** `event.occurred_at` when known, otherwise `event.received_at` for reporting only.

An event with `timeQuality=UNKNOWN` still has a receipt time, so its log isn't invisible in our dashboard BUT we never overwrite its unknown `occurredAt`. Event Search still treats its original time as unknown and handles its time filters differently, as described in [`event-search-development.md`](event-search-development.md)

Also these counts describe things **created during the selected period**, with their **current** status. An incident created last month doesnt suddenly become a new incident this week if somebody edits it today. And a High alert that is RESOLVED doesn't count as *open*, but it still counts toward all High alerts. This distinction avoids some very silly reporting math.

## 4. what the summary JSON contains

```http
GET /api/v1/dashboard?period=7d
```

A simplified example (fictional numbers!!):

```json
{
  "period": "7d",
  "from": "2026-11-07T00:00:00Z",
  "to": "2026-11-14T00:00:00Z",
  "lastRefreshedAt": "2026-11-14T00:00:01Z",
  "eventCount": 150,
  "alertCount": 8,
  "incidentCount": 2,
  "openAlertsBySeverity": {"LOW": 0, "MEDIUM": 2, "HIGH": 3, "CRITICAL": 0},
  "alertsBySeverity": {"LOW": 1, "MEDIUM": 3, "HIGH": 4, "CRITICAL": 0},
  "alertsByStatus": {"NEW": 4, "IN_REVIEW": 1, "ESCALATED": 0, "RESOLVED": 2, "DISMISSED": 1},
  "incidentsByStatus": {"OPEN": 1, "INVESTIGATING": 0, "CONTAINED_MONITORED": 0, "CLOSED": 1},
  "eventsByCategory": {"IAM": 120, "FIREWALL": 30},
  "alertsByRule": {"DET-01": 5, "DET-03": 3},
  "recentHighAlerts": [
    {"alertId": 123, "ruleId": "DET-03", "severity": "HIGH", "status": "NEW",
     "entityKey": "employee123", "reason": "Account is terminated", "createdAt": "2026-11-13T20:00:00Z"}
  ],
  "trend": [
    {"start": "2026-11-07T00:00:00Z", "events": 10, "alerts": 1}
  ]
}
```

Real `trend` responses have **every** bucket, not just the one shown in this shortened example. `recentHighAlerts` includes at most 10 recent High/Critical alerts from the chosen period, including resolved ones (severity doesn't just disappear after review). Use `alertId` to open `/api/v1/alerts/{id}` if someone clicks a row.

`lastRefreshedAt` means **when the server built this response**, NOT the last time the user imported a file. The UI can show it beside a Refresh button. An automatic refresh timer is optional. The backend doesn't claim to push live updates by itself.

For a Barbie Dashboard page, I would do severity cards along the top, a trend chart below those, recent alerts beside/below it, and incident status cards, but rly the specifics matter less than just making it easily viewable and look polished-ish enough for the demo. The Reports page can reuse the same API, with the time selector and export controls. You don't need two separate number-calculating systems in React! just ask the backend again using the API :3

## 5. the CSV files

```http
GET /api/v1/reports/export?type=summary&period=7d
GET /api/v1/reports/export?type=alerts&period=7d
GET /api/v1/reports/export?type=incidents&period=7d
```

The response is `text/csv` with a download filename. `summary` uses three columns `section,name,value` and includes totals, severity/status/category/rule breakdowns, and trend points. The other two are simple tables of alert details or incident summaries.

**A CSV is not an unlimited database dump.** Alert/incident exports are capped at 5,000 rows per request. If more than 5,000 match, the server returns 413 and asks you to narrow the date range, rather than silently omitting data. Our frontend should show that error to the user ideally.

Also, titles and reasons are user/data-generated text. We quote CSV fields, replace embedded newlines, and prefix potentially dangerous spreadsheet formula values with an apostrophe. Fixed a tiny security footgun here; exporting `=HYPERLINK(...)` as a live Excel formula would be very not epic..

## 6. what the code looks like

| File | Job |
| --- | --- |
| `reporting/ReportingController.java` | Receives GET requests, checks permissions, and sets download headers. |
| `reporting/ReportingService.java` | Runs parameterized count/grouping queries, makes time buckets, and formats CSV. |
| `ReportingIntegrationTests.java` | Tests exact counts, status rules, bucket boundaries, unknown times, CSV safety and validation against PostgreSQL. |
| `ReportingHttpIntegrationTests.java` | Checks anonymous 401, real Analyst login, JSON response, CSV headers, and bad parameters. |

## 7. testing (ive done this by the time you see it, but yall plz run it on ur machine too)

From the repository root in Git Bash:

```bash

docker compose up -d db
set -a
source .env
set +a
(cd backend && ./mvnw clean test) && bash scripts/db-smoke-test.sh
```

## 8. what still needs doing

- **Frontend:** the actual React Dashboard and Reports pages, chart, filters, refresh button and CSV download links. The backend returns data but it doesnt draw the pretty graphs that everyone actually cares about.
- **Security/operations:** browser HTTPS, admin-controlled backup/restore and retention with auditing, and evidence that a restore works.
- **Final acceptance:** the 100k-event / 2k-alert / 100-incident dataset, 10k-event import timing, five concurrent sessions, 60-minute stability, and Playwright browser workflow. (im thinking of doing this after this branch)
- **Small nice thing to add:** auto-refresh is desirable but not required to finish this backend section!

We can now do ingestion -> detections -> alerts -> investigations -> incident closure, **AND** ask the backend for real dashboard/report data. Backend is rly almost done now :3
