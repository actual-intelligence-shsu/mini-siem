# Mini-SIEM

Our full-stack SIEM collects and analyzes security logs, detects suspicious activity, and generates alerts! It also helps analysts investigate incidents and administrators manage security monitoring.

We built this security information and event management (SIEM) system as **Team Actual Intelligence** for **COSC 4319: Software Engineering** at Sam Houston State University (SHSU), Fall 2026. Our frontend has its own Barbie's DreamSOC theme!

## Demo

![Mini-SIEM application showcase cycling through the dashboard, security events, alerts, incidents, incident details, reports, and administration](docs/assets/demo/mini-siem-demo.gif)

*This slideshow uses screenshots of the running application with synthetic demo data. The captured demo contains 75 security events, six alerts, four incidents, five log sources, and eight enabled detection rules.*

## Features

- **Security event ingestion:** Import JSONL logs from configured sources, validate and normalize records, and detect duplicate events.
- **Event search:** Search and filter security events by time, source, category, event type, outcome, and other evidence fields.
- **Rule-based detection:** Evaluate eight configurable detection policies covering suspicious authentication, MFA denials, inactive accounts, privilege changes, firewall and DNS activity, and unusual event volume.
- **Alert and incident investigation:** Review alerts and linked evidence, track incident status, assign investigations, and record notes and resolution summaries.
- **Dashboard and reporting:** Visualize event and alert trends, severity breakdowns, incident counts, and export reports as CSV.
- **Administration:** Manage users and roles, log sources, account contexts, detection settings, and audit history; support retention and backup/recovery workflows.
- **Local deployment:** Run the React frontend, Spring Boot REST API, and PostgreSQL locally, with an optional Docker Compose HTTPS deployment.

## Application Screenshots

Click any screenshot to open the full-size image. All screenshots are from the running application using demonstration accounts and synthetic logs.

### Dashboard

Alert counts, incident statuses, recent high-priority alerts, and seven-day event and alert trends.

[![Dashboard showing alert counts, incident statuses and a seven-day trend chart](docs/assets/demo/dashboard.png)](docs/assets/demo/dashboard.png)

### Security Events and Alerts

Search imported security events, filter evidence, and review generated alerts by severity, rule, and status.

| Security Events | Security Alerts |
| --- | --- |
| [![Security event search and log table](docs/assets/demo/events.png)](docs/assets/demo/events.png) | [![Security alert queue and severity counts](docs/assets/demo/alerts.png)](docs/assets/demo/alerts.png) |

### Incident Investigation

Track investigations, link alerts to incidents, assign owners, and add investigation notes.

| Incidents | Incident Details |
| --- | --- |
| [![Incident list with multiple statuses and owners](docs/assets/demo/incidents.png)](docs/assets/demo/incidents.png) | [![Terminated account investigation with a linked alert and notes](docs/assets/demo/incident-details.png)](docs/assets/demo/incident-details.png) |

### Reports

Review activity by category, alert severity, and security activity over a selected date range, with CSV export available.

[![Reports showing 75 events, six alerts, four incidents and activity charts](docs/assets/demo/reports.png)](docs/assets/demo/reports.png)

### Administration

Manage sources, users, account context, detection policies, log imports, and administrative activity.

[![Administration overview showing log counts, users, sources and detection rules](docs/assets/demo/administration.png)](docs/assets/demo/administration.png)

<details>
<summary>More screenshots: login, detection settings, account contexts, and log import</summary>

| Login | Detection Rules |
| --- | --- |
| [![Login screen with empty credential fields](docs/assets/demo/login.png)](docs/assets/demo/login.png) | [![Configurable detection rule settings](docs/assets/demo/detection-rules.png)](docs/assets/demo/detection-rules.png) |

| Account Contexts | Log Import |
| --- | --- |
| [![Demo account context records](docs/assets/demo/account-contexts.png)](docs/assets/demo/account-contexts.png) | [![Log import dialog with source selection](docs/assets/demo/log-import.png)](docs/assets/demo/log-import.png) |

</details>

## System Architecture

```mermaid
flowchart LR
    UI[React + TypeScript] -->|REST API| API[Spring Boot / Java 21]
    API -->|JDBC / JPA| DB[(PostgreSQL 17)]
    LOG[JSONL security logs] --> UI
    API --> DET[Rule-based detection]
    DET --> DB
```

The React frontend calls the Spring Boot REST API, which handles access control, event ingestion, detection, investigation, reporting, and administration. PostgreSQL stores the application data; Flyway manages the database schema. Vite supports local frontend development, and Caddy provides the reverse proxy for the optional HTTPS deployment.

See our [System Design](docs/system-design.md) and [Frontend Screen and API Wiring Map](docs/frontend-api-ui-map.md) for more detail.

## Tech Stack

| Area | Technologies |
| --- | --- |
| Frontend | React, TypeScript, Vite |
| Backend | Java 21, Spring Boot, Spring Security, Maven |
| Database | PostgreSQL 17, Flyway, JDBC, JPA |
| Deployment | Docker Compose, Caddy (optional local HTTPS) |
| Testing | JUnit 5, Spring integration tests, acceptance scripts |

## Getting Started

**[First-Time Setup: Whole App From Scratch](docs/first-time-setup.md)**

Follow this guide to install the prerequisites, start PostgreSQL, run the backend and frontend, and create your first administrator account. It covers both Vite development mode and the local HTTPS deployment.

To populate the application with demonstration records, see the [extra demo sample data](sample-data/extra-demo-sample-data/README.md). Import the account-context CSV before the event JSONL files and use the matching source categories. The fixture timestamps are fixed; select a date range covering them when viewing historical events. Alerts generated during import and manually created incidents may have different timestamps.

### Additional Setup Guides

- [Software Installation Guide](docs/software-installation-guide.md)
- [Database Quickstart](docs/database-quickstart.md)
- [Database Setup and Reference](docs/database-setup.md)
- [HTTPS Deployment Guide](docs/https-deployment.md)

## Project Structure

| Directory | Purpose |
| --- | --- |
| `backend/` | Java REST API, detection engine, access control, persistence, and tests |
| `frontend/` | React pages, styles, shared components, and API clients |
| `sample-data/` | Synthetic event and account-context data, including detection fixtures |
| `scripts/` | Local setup, testing, synthetic data generation, and recovery utilities |
| `deployment/` | Local HTTPS deployment configuration |
| `docs/` | Project requirements, system design, technical guides, and screenshots |

The [Development Reference](docs/development-reference.md) preserves our original team-facing repository layout, database workflow, collaboration instructions, and development guidance.

## Documentation

### Core Project Documents

- [User Requirements Specification](docs/user-requirements-specification.md)
- [System Design](docs/system-design.md)

### Frontend and Team Development

- [Frontend Integration Notes](docs/frontend-integration-notes.md)
- [Frontend Screen and API Wiring Map](docs/frontend-api-ui-map.md)
- [Team Style and Implementation Guide](docs/team-style-guide.md)
- [Development Reference](docs/development-reference.md)

### Backend Development

- [Access Development Guide](docs/access-development.md)
- [Ingestion Development Guide](docs/ingestion-development.md)
- [Detection Development Guide](docs/detection-development.md)
- [Audit Development Guide](docs/audit-development.md)
- [Administration Development Guide](docs/administration-development.md)
- [Event Search Development Guide](docs/event-search-development.md)
- [Incident Management Development Guide](docs/incident-development.md)
- [Dashboard and Reporting Development Guide](docs/reporting-development.md)
- [Retention and Recovery Development Guide](docs/retention-recovery-development.md)

### Testing and Recovery

- [Synthetic Detection Fixtures](sample-data/detections/README.md)
- [Recovery Rehearsal](docs/recovery-rehearsal.md)

## Project Scope

This is an educational capstone project! The detection rules are configurable heuristics, and the screenshots use demonstration data rather than actual security incidents!

This project reflects our work as a student team; it is not officially hosted or endorsed by SHSU.
