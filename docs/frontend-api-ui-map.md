# Frontend screen and API wiring guide :3

This guide maps the React pages and main controls to the existing Spring Boot routes. The frontend team can wire these up while the rest of the acceptance tests are underway. All paths are relative to the same origin, so the browser should call `/api/v1/...` through the Vite proxy or the HTTPS Caddy proxy.

## Shared behavior on every screen

- Send cookies with `credentials: "include"`. Show loading, empty, and error states. Keep role restrictions in the UI and let the server enforce them.
- Start with `GET /api/v1/session/csrf`. For POST, PATCH, PUT, and DELETE, use the returned `headerName` and `token`; obtain a new token after login.
- Keep all untrusted event, note, account, and alert text escaped as plain React text. Do not put raw log strings into HTML.
- An expired login returns `401`; an authenticated user without permission gets `403`. Treat `409` as a conflict that needs a reload/retry. Validate required fields before sending requests.
- Use the `rowVersion` or `expectedVersion` supplied by GET/detail responses when editing records. A successful change should refresh the visible data.

## Login, navigation, and user menu

| UI element | HTTP route | What to send / display |
|---|---|---|
| Login page load | `GET /api/v1/session/csrf` | Save `headerName`, `token` and the session cookies |
| Sign in button | `POST /api/v1/session/login` | JSON `{"username":"...","password":"..."}` with CSRF header |
| Refresh session / protected layout | `GET /api/v1/session/me` | Display `username`, `role`; redirect to Login on `401` |
| Log out button | `POST /api/v1/session/logout` | CSRF header; clear user state and return to Login |
| Sidebar links | No API request | Show Dashboard, Events, Alerts, Incidents, Reports; show Admin tools only to `ADMIN` |
| Unknown page | Client-side 404 page | Do not redirect unknown routes silently |

## Events screen

| UI element | HTTP route | What to send / display |
|---|---|---|
| Event table, search button, paging | `GET /api/v1/events` | `page`, `size`, filters below; render returned results |
| Date and event filters | Same | `from`, `to`, `sourceId`, `batchId`, `category`, `eventType`, `outcome`, `accountKey`, `host`, `sourceIp`, `destinationIp`, `domain`, `timeQuality`, `severity`, `alertId`, `q` |
| Click a row / evidence link | `GET /api/v1/events/{id}` | Render normalized fields and raw JSON safely as text |

Use ISO 8601 timestamps with timezone offsets for `from` and `to`. Reset pagination when changing filters.

## Alerts screen

| UI element | HTTP route | What to send / display |
|---|---|---|
| Alert queue | `GET /api/v1/alerts` | `page`, `size`, `status`, `severity`, `ruleId`, `entity`, `from`, `to` |
| Overview counters | `GET /api/v1/alerts/summary` | Counts by severity and status, newest alert time |
| Click an alert | `GET /api/v1/alerts/{id}` | Alert detail, evidence events, incident links, and rule snapshot |
| Change status / disposition | `PATCH /api/v1/alerts/{id}/status` | JSON `{"status":"IN_REVIEW","rowVersion":1}`; include `dispositionReason` when dismissing |
| Open linked incident | `GET /api/v1/incidents/{id}` | Navigate to case detail |

Alert statuses: `NEW`, `IN_REVIEW`, `ESCALATED`, `RESOLVED`, `DISMISSED`. Always send the current alert `rowVersion`.

## Incidents screen

| UI element | HTTP route | What to send / display |
|---|---|---|
| Incident table / filters | `GET /api/v1/incidents` | `page`, `size`, `status`, `severity`, `ownerId` |
| Click an incident | `GET /api/v1/incidents/{id}` | `incident`, `description`, `resolutionSummary`, linked `alerts`, `notes` |
| New incident button | `POST /api/v1/incidents` | JSON `{"title":"Test case","description":"...","severity":"HIGH","alertIds":[123]}`; optional `ownerId`. Replace `123` with an **existing** alert ID from the alert list; 1 to 100 alerts are required |
| Save details, assign owner, change status | `PATCH /api/v1/incidents/{id}` | JSON with `rowVersion` plus changed fields, e.g. `{"rowVersion":1,"status":"INVESTIGATING"}` |
| Close incident | Same PATCH | Send `status:"CLOSED"` and a nonempty `resolutionSummary` |
| Add alert links | `POST /api/v1/incidents/{id}/alerts` | JSON `{"rowVersion":1,"alertIds":[123]}` |
| Add note | `POST /api/v1/incidents/{id}/notes` | JSON `{"body":"Investigation note"}` |

Valid incident statuses: `OPEN`, `INVESTIGATING`, `CONTAINED_MONITORED`, `CLOSED`. A stale `rowVersion` should result in an understandable conflict message. The note form may be used without editing the incident version.

## Dashboard and Reports

| UI element | HTTP route | What to send / display |
|---|---|---|
| Dashboard cards, graphs, manual refresh | `GET /api/v1/dashboard?period=24h` | Data returned for period `1h`, `24h`, `7d`, or `30d` |
| Reports summary | `GET /api/v1/reports/summary?period=7d` | Same period values; optional `from` and `to` |
| Export CSV | `GET /api/v1/reports/export?type=alerts&period=7d` | Types `summary`, `alerts`, `incidents`; download the CSV response |

Show when the dashboard was refreshed. Display severity labels and status text alongside chart colors. Render CSV exports as downloads rather than interpreting their contents as HTML.

## Admin screens (Admin users only)

| UI element | HTTP route | What to send / display |
|---|---|---|
| Import JSONL button | `POST /api/v1/admin/ingest` | Multipart `sourceId` and `file`; show `accepted`, `rejected`, `duplicates`, `alerts`, `detectionStatus` |
| User list / view | `GET /api/v1/admin/users`, `GET /api/v1/admin/users/{id}` | List result has `users` and `total`; each user has a `rowVersion` |
| Add user | `POST /api/v1/admin/users` | JSON `{"username":"...","role":"ANALYST","password":"..."}` |
| Edit user / disable account | `PATCH /api/v1/admin/users/{id}` | JSON with `expectedVersion` and changed `role`, `active`, or `password` |
| Delete user | `DELETE /api/v1/admin/users/{id}?expectedVersion=1` | Only when the server permits removal |
| Sources list / detail | `GET /api/v1/admin/sources`, `GET /api/v1/admin/sources/{id}` | Show source name, category, enabled state |
| Add source | `POST /api/v1/admin/sources` | JSON `{"name":"Demo IAM","category":"IAM","enabled":true}` |
| Edit source | `PATCH /api/v1/admin/sources/{id}` | JSON `{"name":"Demo IAM","enabled":true}` |
| Account context list / detail / history | `GET /api/v1/admin/context`, `GET /api/v1/admin/context/{id}`, `GET /api/v1/admin/context/{id}/revisions` | Show status, effective date, department, and revision |
| Add account context | `POST /api/v1/admin/context` | JSON with `accountKey`, `status`, `department`, `privileged`, `effectiveAt` |
| Edit account context | `PATCH /api/v1/admin/context/{id}` | JSON with `expectedVersion` and context fields |
| Import context CSV | `POST /api/v1/admin/context/import` | Multipart `file`; show `added`, `updated`, `unchanged`, `rejected` |
| View detection settings | `GET /api/v1/admin/detections/rules` | Show eight rules, enabled state, settings and revision values |
| Save rule setting | `PUT /api/v1/admin/detections/rules/{ruleId}/settings/{setting}` | JSON `{"value":5}` (value type depends on setting) |
| Enable/disable a rule | `PUT /api/v1/admin/detections/rules/{ruleId}/enabled` | JSON `{"enabled":false}` |
| Rerun detection for a batch | `POST /api/v1/admin/detections/batches/{batchId}/run` | Show `alertsCreated`; avoid duplicate user submissions |
| Audit search | `GET /api/v1/admin/audit` | `page`, `size`, `actor`, `action`, `targetId`, `targetType`, `from`, `to` |
| Retention preview | `GET /api/v1/admin/retention/preview?before=...` | Display `events`, `alerts`, `incidentsAffected` before confirmation |
| Confirm retention | `POST /api/v1/admin/retention/purge` | JSON with `before`, `expectedEvents`, `expectedAlerts`, `expectedIncidents`, `confirmation:"PURGE"` |

**Backup and restore:** The backend currently exposes `POST /api/v1/admin/backup`, but the HTTPS container cannot launch its host-side backup script as configured. A REST restore route and backup-job list are not present. Keep backup/restore buttons out of the completed UI until the team agrees on and verifies a safe operator workflow. For now, use the operator scripts and the recovery rehearsal.

## Testing the wiring

Login as an Admin and an Analyst. Try each core screen, refresh the browser, and confirm records remain in the database. Verify server-side `403` for Admin routes called by an Analyst, `401` for logged-out users, `409` for stale edits, and CSRF rejection for writes without the token. Keep private keys, passwords, and real security logs out of screenshots and Git.
