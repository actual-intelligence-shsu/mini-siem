# Frontend Integration Notes! :3

The backend already provides session login, ingestion, detection, event search, alerts, incidents, reporting, and administration APIs. The frontend team can start wiring screens now using [the screen and API guide](frontend-api-ui-map.md). I'll also get to wiring ASAP but im studying for another class rn!

## Backend testing and deployment

- Use [Acceptance evidence and reproducible fixtures](acceptance-foundation.md) for repeatable test records and rule cases.
- Use [HTTPS deployment](https-deployment.md) to run the proxy, trust the local certificate, and check sessions and role restrictions.
- Use [Backup and restore rehearsal](recovery-rehearsal.md) to practice recovery on an isolated test database. Agree on the remaining administrator recovery workflow before final signoff.
- Use [Performance and concurrency testing](performance-acceptance.md) to load a disposable scale dataset, time real ingestion, and test simultaneous sessions.

## Frontend connection

Start with Login and navigation, then Events, Alerts, and Incidents. Connect Dashboard, Reports, and Admin to the documented APIs. Handle loading, errors, `401`, `403`, and stale edit conflicts. Keep user-visible data real and persistent<3

The [frontend API wiring guide](frontend-api-ui-map.md) tells you which endpoint to call from each screen and button. Ask the backend contributors before changing an endpoint used by another page.

## Final acceptance and course delivery

When the frontend is integrated, run the full browser walkthrough, security cases, five-user session, and one-hour stability check. Compare the results with the URS and [release checklist](release-checklist.md), gather the final evidence, and rehearse the demo.

Share reproducible errors and the related branch or PR so fixes stay small! :3
