# Mini-SIEM

Mini Security Information and Event Management system - COSC 4319 Software Engineering, Sam Houston State University.

**Project status (Nov 16):** The backend now includes PostgreSQL 17 + TLS, session auth, JSONL ingestion, DET-01 through DET-08 and linked alert evidence, event search, incident management, dashboard/report APIs, audited administration and retention preview/confirm. Recovery rehearsal, acceptance fixtures, performance tooling, and a local HTTPS deployment are also in the repo!! The React code in this snapshot is still the Vite starter (but ik yall are working on that in parallel). The Admin backup route exists, but its host-side script does not work inside the current HTTPS backend container; live restore is still an operator-only script. Browser workflows, remaining acceptance evidence, and final delivery are not done yet. Still work to do, but we are getting there :3

## Start Here If You Havent Gotten The Project Running Yet!! :3

**To go from zero to a running Mini-SIEM on your laptop:** Follow [First-Time Setup: Whole App From Scratch](docs/first-time-setup.md). It tells you exactly what to install, which terminals to use, how to get an Admin account, and how to run either Vite development or the full local HTTPS deployment.

**Are you wiring our React frontend?** Plz start with [Frontend Integration Notes](docs/frontend-integration-notes.md), then the [Frontend Screen and API Map](docs/frontend-api-ui-map.md). The frontend is still a starter in this snapshot, so a running site does not yet equal finished UI acceptance.

## Important Docs

- [First-Time Setup: Whole App From Scratch](docs/first-time-setup.md)
- [Frontend Integration Notes](docs/frontend-integration-notes.md)
- [Frontend Screen and API Wiring Map](docs/frontend-api-ui-map.md)
- [HTTPS Deployment Guide](docs/https-deployment.md)
- [Release Checklist](docs/release-checklist.md)
- [User Requirements Specification](docs/user-requirements-specification.md)
- [System Design](docs/system-design.md)
- [Software Installation Guide](docs/software-installation-guide.md)
- [Database Quickstart (database/local backend)](docs/database-quickstart.md)
- [Database Setup and Reference (optional)](docs/database-setup.md)
- [Team Style and Implementation Guide](docs/team-style-guide.md)
- [Access Development Guide](docs/access-development.md)
- [Ingestion Development Guide](docs/ingestion-development.md)
- [Detection Development Guide](docs/detection-development.md)
- [Audit Development Guide](docs/audit-development.md)
- [Administration Development Guide](docs/administration-development.md)
- [Event Search Development Guide](docs/event-search-development.md)
- [Incident Management Development Guide](docs/incident-development.md)
- [Dashboard and Reporting Development Guide](docs/reporting-development.md)
- [Retention and Recovery Development Guide](docs/retention-recovery-development.md)

## Tech Stack

- **Frontend:** React + TypeScript + Vite
- **Backend:** Java 21 + Spring Boot
- **Database:** PostgreSQL 17 + Flyway database migrations
- **Local deployment:** Docker Compose
- **Testing:** JUnit 5 and Spring integration tests; Playwright browser tests are planned for the integrated frontend

These are the technologies selected in our System Design Document. The User Requirements Specification defines the features and acceptance criteria the system must satisfy. Here is how each gets installed:

- **Installed by you, please actively go download and set these up yourself:** Java 21 JDK, Node.js 24 LTS (includes npm), Docker Desktop (includes Docker Compose), GitHub Desktop, Git for Windows (Git Bash/OpenSSL), and Python 3 for testing tools. VS Code/IntelliJ IDEA and DBeaver Community are recommended but optional for running the app.
- **Installed as Java project dependencies by Maven:** Spring Boot, Flyway, JUnit 5, and Spring integration testing libraries.
- **Installed as frontend dependencies by npm:** React, TypeScript, and Vite. Playwright/browser test dependencies will need to be set up when the integrated frontend tests are added.
- **Downloaded as container images by Docker Compose:** PostgreSQL 17, plus Caddy for the optional HTTPS deployment. A separate PostgreSQL Server installation is not needed.

## Where Things Go

| Location | What belongs here |
| --- | --- |
| **`backend/`** | Java server: authentication, REST APIs, event processing, detection rules, and database access. |
| `backend/src/main/java/edu/shsu/minisiem/access/` | Login, sessions, user roles, and permissions. |
| `.../ingestion/` | Import, validate, and normalize security-event records. |
| `.../detection/` | Detection rules DET-01 through DET-08 and alert creation. |
| `.../investigation/` | Event search, alert review, incidents, and investigation notes. |
| `.../reporting/` | Dashboard summaries and CSV/report exports. |
| `.../administration/` | Users, sources, account context, rule settings, audit history, retention, and a host-script-based Admin backup endpoint. |
| `backend/src/main/resources/` | Spring Boot application configuration and other backend resources. |
| `backend/src/main/resources/db/migration/` | Versioned Flyway SQL files for PostgreSQL tables, relationships, constraints, and indexes. |
| `backend/src/test/java/edu/shsu/minisiem/` | Java unit tests and backend integration tests, including tests using PostgreSQL. |
| **`frontend/`** | React application shown in the user's browser. |
| `frontend/src/pages/` | React page components; currently the Vite starter, and the future home of Login, Dashboard, Events, Alerts, and Incidents. |
| `frontend/src/components/` | Reusable UI pieces, such as tables, navigation, buttons, and filters. |
| `frontend/src/api/` | TypeScript functions that call the Java backend's REST API; **not** a second backend. |
| `frontend/public/` | Static files served as-is, such as a favicon or logo. React application code goes in `src/`. |
| **`sample-data/events/`** | Fictional or sanitized IAM, MFA, Windows, Linux, firewall, and DNS event records, usually JSONL. |
| `sample-data/context/` | Fictional account/employee reference records, usually CSV: account status, department, privilege, and effective date. This is **not** React Context. |
| **`tests/e2e/`** | Reserved for Playwright browser tests once real frontend workflows are integrated. |
| **`scripts/`** | Small helpers for local setup, synthetic data generation, certificates, and backups. |
| **`docs/`** | Requirements, design diagrams, API notes, and demo instructions. |
| **`.github/`** | GitHub collaboration templates; automation workflows can be added later. |

**Why `edu/shsu/minisiem`?** Java packages commonly use a reversed organization domain: `shsu.edu` becomes `edu.shsu`, followed by the application name `minisiem`. For example, a file in `detection/` can declare `package edu.shsu.minisiem.detection;`. This reflects the project's SHSU course affiliation. **It does not mean the software runs on the `shsu.edu` network, requires SHSU servers, or is officially hosted or endorsed by SHSU.** Java would also allow a shorter package name such as `minisiem`, but the longer name is conventional and helps distinguish this code from unrelated projects. `src/main/java` contains application code; the matching `src/test/java` tree contains Java tests.

**Why two test locations?** `backend/src/test/java/` tests Java logic and backend/database behavior with JUnit and Spring tests. `tests/e2e/` is reserved for future real-browser Playwright journeys after the frontend is integrated. They test different layers of the same application.

## Database: Where to Work and How to Run It

PostgreSQL is our database server. **We commit the files needed to create and use the database, not the live database itself.** Docker Compose will run PostgreSQL locally on each teammate's computer, using a Docker-managed volume to retain its data.

For teammates working on the database:

1. **Schema changes:** Add numbered Flyway SQL migrations in `backend/src/main/resources/db/migration/`. For example, `V1__create_core_tables.sql` might create the first tables and foreign keys; `V2__add_event_indexes.sql` might add indexes. After a migration has been applied by teammates, create a new migration for further changes rather than rewriting the old one.
2. **Local database startup:** `compose.yaml` already runs the `db` service with a named Docker volume. Copy the committed `.env.example` to your own ignored `.env` and follow [First-Time Setup](docs/first-time-setup.md) rather than making a second Compose file.
3. **Backend connection:** Spring Boot datasource/Flyway configuration already lives in `backend/src/main/resources/` and reads connection values from environment variables. Java entities, repositories, and services live under the matching feature packages.
4. **Demo records and utilities:** Put fictional event and account-context inputs in `sample-data/`. Reusable setup, seed, backup, and restore scripts live in `scripts/`; follow the matching guide in `docs/`.

For teammates who want **everything running**, use [First-Time Setup](docs/first-time-setup.md). For just the database and local Java backend, use [Database Quickstart](docs/database-quickstart.md). The optional [Database Setup and Reference](docs/database-setup.md) explains the tables, backend integration, and maintenance tasks.

There is **no separate `database/` directory** because Flyway migrations already have a standard home inside the backend. Add a separate directory only if the team later has substantial database-only files that do not fit migrations, sample data, or scripts. The database server's actual data files and local backups must stay out of GitHub.

## Working Together with GitHub Desktop

1. Accept the repository invitation and use **GitHub Desktop > File > Clone repository**.
2. Before changing code, use **Current Branch > New Branch** (for example, `feature/event-search`). Do not work directly on `main`.
3. Use **VS Code** for frontend work and **IntelliJ IDEA** for the Java backend.
4. **Commit** your changes, **Push origin / Publish branch**, and open a **Pull Request** on GitHub.
5. Check what you changed and run relevant checks before merging. **A second-person review is optional**, not required. Ask for help or review when changing shared APIs, database migrations, security, or anything you are unsure about. Fetch and pull updates regularly.

## Next Implementation Tasks

1. Finish the React Login, Dashboard, Events, Alerts, Incidents, Reports, and Admin screens and wire them to the **existing** APIs. See [Frontend Integration Notes](docs/frontend-integration-notes.md).
2. Run full role/cookie/CSRF tests and browser Playwright workflows on trusted HTTPS. The Caddy entry point is implemented; the browser acceptance walkthrough still needs evidence.
3. Use the committed [acceptance fixtures](docs/acceptance-foundation.md), [performance tooling](docs/performance-acceptance.md), and [release checklist](docs/release-checklist.md) to finish AC-01 through AC-12 and the 60-minute integrated run. Backend benchmark tools are present; final UI evidence is not.
4. Resolve the remaining Admin backup/restore deployment and design decisions. The host-side backup API is **not** currently runnable inside the HTTPS backend container, and online restore is deliberately not exposed.

The backend can ingest events, create alerts, search evidence, manage incidents, and return dashboard/report data. We also have retention, local HTTPS, operator recovery scripts, and isolated recovery/performance tests now!! No new feature is considered verified until its tests pass locally but usually I test things well enough before merging<3

## Safety Reminders

Never commit real passwords, `.env` secrets, private TLS keys, actual security logs, database volumes/backups, or generated build output. Use synthetic or sanitized data for the capstone.


## Detections and alerts

The eight seeded detection policies now run after an accepted JSONL import. Alerts include linked event evidence and are available through `GET /api/v1/alerts`. Admins can inspect/tune rule settings through `/api/v1/admin/detections/rules`. See [the detection development guide](docs/detection-development.md) and [the synthetic DET fixtures](sample-data/detections/README.md).
