# Frontend Integration Notes! :3

The backend already provides session login, ingestion, detection, event search, alerts, incidents, reporting, and administration APIs. [The screen and API guide](frontend-api-ui-map.md) maps the React screens to these APIs.

**Big docs update:** Start with [Mini-SIEM: from a fresh laptop to a running app](first-time-setup.md) first. That is the full install/start/login bootstrap, not just the frontend instructions. Should help u get everything working<3

## Before starting React

1. Pull current `main`, install the tools, create `.env` and database certificates, and start the Docker database using the [whole-project setup guide](first-time-setup.md).
2. Start Spring Boot with `bash scripts/run-backend.sh`, and wait for `Started MiniSiemApplication`.
3. In a **separate** terminal, run `cd frontend`, `npm ci` (first time), then `npm run dev`. Open the URL printed by Vite (usually `http://localhost:5173`).
4. The React pages live in `frontend/src/pages/`. A page loading is a setup check; API behavior can be checked separately.

## How React talks to Spring Boot

- Make requests using relative URLs like `/api/v1/session/me`. `frontend/vite.config.ts` already forwards `/api` to Java on `http://localhost:8080` in development. In the HTTPS deployment, Caddy forwards `/api/*` to the Docker backend. **No separate frontend backend, no hardcoded localhost API URL in components, and no CORS workaround needed.**
- Use `credentials: "include"` in `fetch` so the `JSESSIONID` cookie stays with the session. The server decides who is allowed to do something; hiding a button isn't security.
- Before Login, call `GET /api/v1/session/csrf` and use its `headerName`/`token` for `POST /api/v1/session/login`. **Request a NEW CSRF token after successful login**. Include that token in the header for writes (POST, PATCH, PUT, DELETE); refresh it when needed. Keep the token out of URLs and logs.
- On page reload, call `GET /api/v1/session/me` to restore the logged-in user and their `ADMIN` or `ANALYST` role. On Logout, call the API with CSRF, clear local user state, and navigate to Login.
- Display loading, empty, and error states. `401` means log in again; `403` means forbidden or invalid CSRF; `409` means reload the current record before retrying a stale edit. Respect `429` responses instead of hammering the API.
- Render raw event data, notes, and imported text as normal escaped React text. Don't inject `innerHTML` or use `dangerouslySetInnerHTML` with untrusted content. Download CSV from the API as a file, not HTML.

## Screen and API reference (real API first)

1. **Login, Logout, current-user state, routing and 404.** An Admin and an Analyst should get different allowed navigation, with server-side permissions intact.
2. **Events and Alerts.** Search/filter/page events; open raw evidence; list alerts, inspect linked events, and change alert status using the server's version field.
3. **Incidents.** Create a case with **at least one existing alert ID** (the backend rejects an empty `alertIds` list), then link more alerts, assign, add notes, update statuses, and close with a resolution. Handle `409` stale edits.
4. **Dashboard and Reports.** Use the real summary, periods, refresh timestamp, and CSV export routes.
5. **Admin.** Connect users, sources, account-context CSV, rule settings, audit and *two-step* retention preview/confirm. Keep destructive actions explicit.

All the exact endpoint paths, request fields, statuses, and examples are in [Frontend Screen and API Wiring](frontend-api-ui-map.md). Use that document rather than guessing API field names.

## Development vs HTTPS demo

- For **hot-reload development**, leave Java running locally on port `8080` and Vite on its printed port, usually `5173`.
- For a **browser HTTPS demonstration**, stop those local dev processes, build React using `(cd frontend && npm run build)`, and run the Docker/Caddy instructions in [HTTPS Deployment](https-deployment.md). The page on `https://localhost:8443` serves `frontend/dist`. If you don't rebuild, you may be looking at yesterday's UI!
- The HTTPS backend container does **not** have the host backup script/Docker CLI needed by `POST /api/v1/admin/backup`. Use the operator scripts in [Recovery Rehearsal](recovery-rehearsal.md).

## Backend testing and deployment

- Use [Acceptance evidence and reproducible fixtures](acceptance-foundation.md) for repeatable test records and rule cases.
- Use [HTTPS deployment](https-deployment.md) to run the proxy, trust the local certificate, and check sessions and role restrictions.
- Use [Backup and restore rehearsal](recovery-rehearsal.md) to practice recovery on an isolated test database.
- Use [Performance and concurrency testing](performance-acceptance.md) to load a disposable scale dataset, time real ingestion, and test simultaneous sessions.

## Acceptance reference

The URS and [release checklist](release-checklist.md) describe the browser walkthrough, security cases, five-user session, and one-hour stability check. These are verification procedures, not recorded results.

Share reproducible errors and the related branch or PR so fixes stay small! :3
