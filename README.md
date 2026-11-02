# Mini-SIEM

Mini Security Information and Event Management system - COSC 4319 Software Engineering, Sam Houston State University.

**Project status:** This repository is currently a folder scaffold, **not a runnable application**. The `.gitkeep` files let Git track otherwise-empty directories. Delete a `.gitkeep` file when you add real files to its directory.

## Important Docs

- [User Requirements Specification](docs/user-requirements-specification.md)
- [System Design](docs/system-design.md)
- [Software Installation Guide](docs/software-installation-guide.md)
- [Team Style and Implementation Guide](docs/team-style-guide.md)

## Tech Stack

- **Frontend:** React + TypeScript + Vite
- **Backend:** Java 21 + Spring Boot
- **Database:** PostgreSQL 16/17 + Flyway database migrations
- **Local deployment:** Docker Compose
- **Testing:** JUnit 5, Spring integration tests, and Playwright browser tests

These are the technologies selected in our System Design Document. The User Requirements Specification defines the features and acceptance criteria the system must satisfy. Here is how each gets installed:

- **Installed by you, please actively go download and set these up yourself:** Java 21 JDK, Node.js 24 LTS (includes npm), Docker Desktop (includes Docker Compose), GitHub Desktop, VS Code and/or IntelliJ IDEA, and DBeaver Community.
- **Installed as Java project dependencies by Maven:** Spring Boot, Flyway, JUnit 5, and Spring integration testing libraries.
- **Installed as frontend/testing dependencies by npm:** React, TypeScript, Vite, and Playwright Test. Playwright also downloads browser binaries for automated testing.
- **Downloaded as a container image by Docker Compose:** PostgreSQL 16/17. A separate PostgreSQL Server installation is not needed.

## Where Things Go

| Location | What belongs here |
| --- | --- |
| **`backend/`** | Java server: authentication, REST APIs, event processing, detection rules, and database access. |
| `backend/src/main/java/edu/shsu/minisiem/access/` | Login, sessions, user roles, and permissions. |
| `.../ingestion/` | Import, validate, and normalize security-event records. |
| `.../detection/` | Detection rules DET-01 through DET-08 and alert creation. |
| `.../investigation/` | Event search, alert review, incidents, and investigation notes. |
| `.../reporting/` | Dashboard summaries and CSV/report exports. |
| `.../administration/` | Users, sources, account context, rule settings, audit history, and backup/restore. |
| `backend/src/main/resources/` | Spring Boot application configuration and other backend resources. |
| `backend/src/main/resources/db/migration/` | Versioned Flyway SQL files for PostgreSQL tables, relationships, constraints, and indexes. |
| `backend/src/test/java/edu/shsu/minisiem/` | Java unit tests and backend integration tests, including tests using PostgreSQL. |
| **`frontend/`** | React application shown in the user's browser. |
| `frontend/src/pages/` | Complete screens, such as Login, Dashboard, Events, Alerts, and Incidents. |
| `frontend/src/components/` | Reusable UI pieces, such as tables, navigation, buttons, and filters. |
| `frontend/src/api/` | TypeScript functions that call the Java backend's REST API; **not** a second backend. |
| `frontend/public/` | Static files served as-is, such as a favicon or logo. React application code goes in `src/`. |
| **`sample-data/events/`** | Fictional or sanitized IAM, MFA, Windows, Linux, firewall, and DNS event records, usually JSONL. |
| `sample-data/context/` | Fictional account/employee reference records, usually CSV: account status, department, privilege, and effective date. This is **not** React Context. |
| **`tests/e2e/`** | Playwright end-to-end tests of complete browser workflows through the frontend, backend, and database. |
| **`scripts/`** | Small helpers for local setup, synthetic data generation, certificates, and backups. |
| **`docs/`** | Requirements, design diagrams, API notes, and demo instructions. |
| **`.github/`** | GitHub collaboration templates; automation workflows can be added later. |

**Why `edu/shsu/minisiem`?** Java packages commonly use a reversed organization domain: `shsu.edu` becomes `edu.shsu`, followed by the application name `minisiem`. For example, a file in `detection/` can declare `package edu.shsu.minisiem.detection;`. This reflects the project's SHSU course affiliation. **It does not mean the software runs on the `shsu.edu` network, requires SHSU servers, or is officially hosted or endorsed by SHSU.** Java would also allow a shorter package name such as `minisiem`, but the longer name is conventional and helps distinguish this code from unrelated projects. `src/main/java` contains application code; the matching `src/test/java` tree contains Java tests.

**Why two test locations?** `backend/src/test/java/` tests Java logic and backend/database behavior with JUnit and Spring tests. `tests/e2e/` tests complete user journeys in a real browser with Playwright. They test different layers of the same application.

## Database: Where to Work and How to Run It

PostgreSQL is our database server. **We commit the files needed to create and use the database, not the live database itself.** Docker Compose will run PostgreSQL locally on each teammate's computer, using a Docker-managed volume to retain its data.

For Lia and any other teammates working on the database:

1. **Schema changes:** Add numbered Flyway SQL migrations in `backend/src/main/resources/db/migration/`. For example, `V1__create_core_tables.sql` might create the first tables and foreign keys; `V2__add_event_indexes.sql` might add indexes. After a migration has been applied by teammates, create a new migration for further changes rather than rewriting the old one.
2. **Local database startup:** Add `compose.yaml` at the **repository root**. Define a PostgreSQL service named `db` using a named Docker volume for persistent data. Add `.env.example` with placeholder local configuration values, never real passwords.
3. **Backend connection:** Put Spring Boot datasource/Flyway configuration in `backend/src/main/resources/` when the Java backend is initialized. Read connection settings and passwords from environment variables, not committed credentials. Java entities, repositories, and database-related services live under the appropriate `backend/src/main/java/edu/shsu/minisiem/` feature packages.
4. **Demo records and utilities:** Put fictional event and account-context inputs in `sample-data/`. Put reusable setup, seed, backup, or restore scripts in `scripts/` when needed. Add a short usage note to `docs/` if a script needs special instructions.

For teammates who want to run the database (once `compose.yaml` and `.env.example` have been added):

1. Install and start Docker Desktop, then clone or pull the repository.
2. Make a local copy of `.env.example` called `.env` and fill in the documented local-only settings. Do not commit `.env`.
3. From the repository root, run `docker compose up -d db`. This starts the PostgreSQL service when that configuration exists.
4. After the Spring Boot backend and Flyway are configured, starting the backend will apply pending migrations. To inspect the database in DBeaver, connect using the host, port, database name, and login documented in the Compose setup. A `localhost` connection requires the Compose file to publish the database port locally.
5. `docker compose down` stops the services without removing named volumes. **Do not use `docker compose down -v` casually:** it also removes the database volume and its saved data.

There is **no separate `database/` directory** because Flyway migrations already have a standard home inside the backend. Add a separate directory only if the team later has substantial database-only files that do not fit migrations, sample data, or scripts. The database server's actual data files and local backups must stay out of GitHub.

## Working Together with GitHub Desktop

1. Accept the repository invitation and use **GitHub Desktop > File > Clone repository**.
2. Before changing code, use **Current Branch > New Branch** (for example, `feature/event-search`). Do not work directly on `main`.
3. Use **VS Code** for frontend work and **IntelliJ IDEA** for the Java backend.
4. **Commit** your changes, **Push origin / Publish branch**, and open a **Pull Request** on GitHub.
5. Check what you changed and run relevant checks before merging. **A second-person review is optional**, not required. Ask for help or review when changing shared APIs, database migrations, security, or anything you are unsure about. Fetch and pull updates regularly.

## First Implementation Tasks

The build and startup files below **are not included yet**:

1. Initialize Spring Boot in `backend/`, including `pom.xml`, a main application class in `edu.shsu.minisiem`, and initial Java tests. Include the **Maven Wrapper** (`mvnw`, `mvnw.cmd`, and `.mvn/wrapper/`). The wrapper lets teammates run the project's selected Maven version without separately installing Maven; on Windows, use `mvnw.cmd` from the backend folder.
2. Initialize React + TypeScript + Vite in `frontend/`, including `package.json`, `package-lock.json`, and `src/App.tsx`.
3. Add root-level `compose.yaml` and `.env.example`, as described in the database section.
4. Add SQL migrations, synthetic sample records, tests, and documented HTTPS and backup/restore workflows.

Until those tasks are complete, **Docker Compose startup, npm installs, and Maven builds are not expected to work** on this scaffold. Add new files in the existing directories instead of creating another nested `backend/` or `frontend/` folder.

## Safety Reminders

Never commit real passwords, `.env` secrets, private TLS keys, actual security logs, database volumes/backups, or generated build output. Use synthetic or sanitized data for the capstone.
