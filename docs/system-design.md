**Mini Security Information and Event Management System**

SYSTEM DESIGN

COSC 4319 Software Engineering  
Sam Houston State University  
Team: Actual Intelligence  
Team Members: Gage Allen, Erik Barbieri, Brady Beeson, Hudson Boles, Elisa Garcia, William Henderson, Lane O'Neill, Trinity Pedersen, Kahner Rodriguez, Lía Tobías  
Instructor: Professor Rob Greenberg  
Date: October 18, 2026

Electronic submission: before noon Sunday, October 25, 2026  
Printed submission: Tuesday, October 27, 2026

# Executive Summary

The Mini Security Information and Event Management (Mini-SIEM) system will accept representative security records, standardize and store them, apply eight documented detection rules, and give authenticated users a dashboard, event search, alert review, incident management, audit history, reports, and backup/restore. This design states how to implement the October 6 user requirements without changing their accepted scope.

Four design approaches are compared using the course metrics: object-oriented design, top-down iterative refinement, dynamic data-flow analysis, and Jackson static data-structured design. The selected object-oriented design is developed in greater detail to define its architecture, component boundaries, data model, interfaces, and tests.

The selected solution uses React and TypeScript for the interface, Java 21 and Spring Boot for processing, PostgreSQL for data storage, and Docker Compose for reproducible deployment. TLS protects network connections. Database transactions, optimistic versions, ordered locks, data recovery, and repeatable acceptance tests support reliable operation.

## Design at a Glance

| **Area**                 | **Selected design / acceptance target**                                                                                    |
|--------------------------|----------------------------------------------------------------------------------------------------------------------------|
| Method                   | Object-oriented design (selected); three alternate formal approaches compared in Section 11.                               |
| Architecture             | Three-tier modular monolith: React/TypeScript browser, Spring Boot service, PostgreSQL database.                           |
| Inputs and detections    | IAM, MFA, Windows/Linux, firewall/web gateway, DNS, account context; all DET-01 through DET-08.                            |
| Correctness and recovery | Five concurrent sessions; data integrity and audit trail; working backup and restoration; no silent lost updates.          |
| Performance              | 100,000 events, 2,000 alerts, 100 incidents; 10,000 event batch within five minutes; search/dashboard within five seconds. |
| Scope control            | No required live vendor connectors, ML, automatic blocking, distributed services or real-time chat.                        |

# Scope and Contents

This specification describes the implementation of the Mini-SIEM defined in the October 6, 2026 User Requirements Specification (URS). The final URS establishes the functions, data sources, limits, and acceptance criteria. This system design specifies the components, interfaces, algorithms, and database structures used to meet them.

The interfaces and data models in this document define the proposed implementation. Required and desired features retain the meanings used in the approved URS. All eight required detections, the two required user roles, the optional reviewer role, and the acceptance targets retain the meanings defined in the URS.

## Table of Contents

- [1. Requirements and Design Constraints](#1-requirements-and-design-constraints)
- [2. Selected Three-Tier Architecture and Interfaces](#2-selected-three-tier-architecture-and-interfaces)
- [3. Object Model and Implementable Modules](#3-object-model-and-implementable-modules)
- [4. Event Processing and Eight Detection Rules](#4-event-processing-and-eight-detection-rules)
- [5. Database, Relationship Cardinalities, and Normalization](#5-database-relationship-cardinalities-and-normalization)
- [6. Concurrent Access, Deadlock, and Lost-Update Control](#6-concurrent-access-deadlock-and-lost-update-control)
- [7. Security, Recovery, and Deployment](#7-security-recovery-and-deployment)
- [8. User Interface Design and Assumptions](#8-user-interface-design-and-assumptions)
- [9. Testing, Acceptance, and Performance](#9-testing-acceptance-and-performance)
- [10. Four Formal Design Approaches](#10-four-formal-design-approaches)
- [11. Comparative Technical Metrics and Selection](#11-comparative-technical-metrics-and-selection)
- [12. Implementation Plan](#12-implementation-plan)
- [13. Reuse, Optimization, and Revision Control](#13-reuse-optimization-and-revision-control)
- [Appendix A. Requirement-to-design traceability](#appendix-a-requirement-to-design-traceability)
- [Appendix B. Glossary](#appendix-b-glossary)

# 1. Requirements and Design Constraints

## 1.1 Design baseline

The October 6, 2026 Mini-SIEM User Requirements Specification is the baseline for the system. The October 12 semester project guidelines establish the system design requirements, including formal design comparisons, a three-tier system, concurrent access, database normalization, security, testing, and an implementation plan. The design methods and metrics used below follow the software engineering and object-oriented design material covered in COSC 4319.

## 1.2 Required features and scope limits

| **Requirement group**  | **Design scope**                                                                                                                                                                                                 |
|------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Required inputs        | IAM, MFA, Windows, Linux, firewall/web gateway, DNS, and employee/account context; exported, generated, or sanitized examples are sufficient.                                                                    |
| Required user journey  | Authentication, dashboard, event search, DET-01 through DET-08, alert evidence and status, incidents and notes, administration, audit, and exports.                                                              |
| Required cross-cutting | Five concurrent sessions; 100,000 events / 2,000 alerts / 100 incidents; 10,000 events processed in 5 minutes; search and dashboard in 5 seconds; 60-minute stability; TLS; password hashes; backup and restore. |
| Desired features       | USR-03 reviewer; FR-11 saved investigation context; FR-24 dashboard drill-down; FR-31 external notification; COR-02 enhanced escalation; OUT-06 demonstration report, and other explicitly desired items.        |
| Outside required scope | Direct live connectors, automated blocking, machine learning, distributed processing, and enterprise high availability.                                                                                          |

## 1.3 Design decisions within the approved scope

| **Topic**                       | **Selected approach**                                                                                                                                                                      |
|---------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Notifications and collaboration | Incident notes preserve investigation work. External email notifications remain a desired feature under FR-31; real-time chat and shared whiteboards are not required by the approved URS. |
| Related-record deadlock         | Alert and Incident records can be updated in competing transactions. Section 6 defines lock ordering, database deadlock detection, and conflict handling.                                  |
| Relational integrity            | The relational schema targets Boyce-Codd normal form (BCNF) for the stated dependencies. Foreign keys and versioned context records preserve historical relationships.                     |
| Encrypted connections           | Certificate-based Transport Layer Security (TLS) protects browser/application and application/database traffic. Certificate generation and trust are documented in Section 7.              |

The current design satisfies the approved scope without amending the user requirements. A material change to required functionality would be reviewed with Professor Greenberg before the specification is revised.

The URS includes a system context diagram, a user-role diagram, and a logical information-flow diagram. The design retains all six input groups: identity and access management (IAM), multi-factor authentication (MFA), Windows/Linux servers, firewall or web gateway, domain name system (DNS) activity, and employee/account context. Accepted events remain searchable whether or not a detection rule creates an alert.

Application interfaces pass data through data transfer objects (DTOs). A DTO contains the fields needed for a request or response and keeps the internal database model separate from the browser views.

# 2. Selected Three-Tier Architecture and Interfaces

## 2.1 Deployment topology

Tier 1 (presentation) uses React and TypeScript in the browser and serves compiled files over HTTPS. Tier 2 (processing) is a Java 21 Spring Boot application that exposes REST endpoints, authenticates users, evaluates rules, and performs authorized updates. Tier 3 (persistence) is PostgreSQL on an internal Docker Compose network, storing normalized tables and bounded JSONB source details. Only the application service and authorized backup/restore maintenance tools access the database; browsers do not connect directly. TLS protects both browser-to-application and application-to-database connections.

## 2.2 Technology choice

| **Choice**                                      | **Reason tied to scope / tradeoff**                                                                                                              |
|-------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------|
| Java 21 + Spring Boot                           | OOD, Spring Security for roles, transaction management, clear JUnit tests; extra boilerplate relative to TypeScript backend.                     |
| React + TypeScript + Vite                       | Typed browser components and reusable view logic; an additional build step is required.                                                          |
| PostgreSQL 16/17 + Flyway migrations            | Foreign keys, transactions, indexes, date grouping, and built-in deadlock detection. Flyway manages versioned database schema migrations.        |
| Spring Data JPA + focused JdbcTemplate          | Simple CRUD repositories; parameterized batch reads/writes and rule queries where ORM adds overhead. Avoid relying on JPA for 10k row ingestion. |
| Docker Compose                                  | One documented repeatable acceptance setup for app, DB and testing; no Kubernetes cluster.                                                       |
| JUnit 5 + Spring integration tests + Playwright | Rule/unit correctness, transactional behavior, one browser journey; Testcontainers optional if container launch is available.                    |
| TLS certificates from project-local CA          | Documented server/public certificate and trust setup; verify both client/server and database connections.                                        |

## 2.3 REST application interfaces

| **Route / method**                                                                          | **Actor / input**                                             | **Result and integration rule**                                                    |
|---------------------------------------------------------------------------------------------|---------------------------------------------------------------|------------------------------------------------------------------------------------|
| POST /api/v1/session/login; POST /api/v1/session/logout                                     | Unauthenticated credential; authenticated session             | Secure HttpOnly cookie; generic invalid login message; audit both results          |
| POST /api/v1/admin/ingest                                                                   | Admin; sourceId + JSONL file                                  | BatchSummary{accepted,rejected,duplicates,alerts}; process rules before completion |
| GET /api/v1/events; GET /api/v1/events/{id}                                                 | Analyst/Admin; timeFrom,timeTo and entity/source filters      | Paged EventSummary and EventDetail, with raw fields clearly separate               |
| GET /api/v1/alerts; GET /api/v1/alerts/{id}                                                 | Analyst/Admin; filters                                        | Paged AlertSummary, AlertDetail with evidence event IDs                            |
| PATCH /api/v1/alerts/{id}                                                                   | Analyst/Admin; status,reason,version                          | AlertView; version conflict 409; audit every disposition                           |
| POST /api/v1/incidents; GET /api/v1/incidents/{id}                                          | Analyst/Admin; title, alertIds, etc.                          | IncidentView; server-owned IDs/timestamps                                          |
| PATCH /api/v1/incidents/{id}; POST /api/v1/incidents/{id}/notes                             | Analyst/Admin; expectedVersion, status, resolution; note text | 409 on stale edit; append-only note and audit                                      |
| POST /api/v1/admin/context; /api/v1/admin/rules; /api/v1/admin/users; /api/v1/admin/sources | Admin; validated changes                                      | Return revision/version; role check on server                                      |
| GET /api/v1/dashboard; GET /api/v1/reports/export                                           | Authorized viewer; date period                                | Summary + lastRefreshedAt; sanitized CSV                                           |
| POST /api/v1/admin/backups; POST /api/v1/admin/restores                                     | Admin; allowlisted action / backup ID                         | BackupJob status; audit success/failure; maintenance barrier for restore           |

The API uses HTTP 400 for invalid requests, 401 for missing authentication, 403 for insufficient authorization, 409 for stale updates, 404 for resources not found, 429 for too many requests and 500 for unexpected server failures. Source-row validation errors include the affected row and a readable reason. All browser views use the same API client and shared response data transfer objects (DTOs).

## 2.4 Example data contract

NormalizedEvent: eventId (server ID), sourceId, occurredAt (UTC or null), timeQuality (ORIGINAL/SUBSTITUTED/UNKNOWN), receivedAt, category, eventType, outcome, accountKey?, hostname?, sourceIp?, destIp?, destPort?, domain?, rawDetails (JSON object). RuleMatch: ruleId, severity, entityKey, windowStart, windowEnd, observedCount?, observedDistinctCount?, baselineAverage?, evidenceEventIds\[\], reason, ruleConfigSnapshot. IncidentPatch: expectedVersion, status?, ownerId?, severity?, resolutionSummary?. All times use ISO 8601 UTC in API; nullable optional inputs stay null, never dummy addresses or invented event timestamps.

# 3. Object Model and Implementable Modules

## 3.1 Implementation packages

| **Package / boundary** | **Constituent objects (example files)**                                                                                                                | **Dependency boundary**                                                       |
|------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------|
| access                 | AuthController, SessionService, AccessPolicy, AppUser, UserCredential                                                                                  | All controllers call AccessPolicy; only AuthService reads credentials.        |
| ingestion              | IngestController, IngestService, SourceAdapter, IdentityAdapter, MfaAdapter, WindowsAdapter, LinuxAdapter, NetworkAdapter, DnsAdapter, EventNormalizer | Detection consumes event IDs through EventQueryPort; no parser writes alerts. |
| detection              | DetectionRule, eight rule classes DET01...DET08, RuleEngine, EventWindowQuery, AlertService                                                            | IngestService calls RuleEngine; IncidentService reads saved alerts.           |
| investigation          | EventQueryService, AlertController, IncidentController, IncidentService, IncidentNoteService                                                           | Frontend via DTO; bounded incident and alert repositories.                    |
| reporting              | DashboardService, TrendBucketService, CsvExportService                                                                                                 | Read-only query API; no mutation of events/alerts.                            |
| administration         | UserAdminService, SourceAdminService, ContextService, RuleConfigService, RetentionService, BackupService, AuditService                                 | Controllers guarded by ADMIN; database ops in transactions.                   |

**Figure 1. Object-Oriented Package and Class Design**

![Figure 1. Object-Oriented Package and Class Design](assets/system-design/figure-1.png)
## 3.2 Package boundaries and schema control

Each application package exposes defined Java methods or REST endpoints. Changes to a shared DTO (data transfer object) require matching updates to its callers. Database schema changes are tracked through Flyway versioned migrations and reviewed together with affected repositories and tests. These boundaries allow a change in one module to be tested before it reaches the full application.

## 3.3 Main Java interface contracts

The following interfaces define the data passed between processing components. Source adapters return normalized events, rule classes return detection matches, and service classes handle database transactions and authorization. The method names show the proposed Java design.

| **Class or interface** | **Method / inputs and output**                                                                       | **Verification**                                                                      |
|------------------------|------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------|
| SourceAdapter          | supports(SourceCategory); parse(RawRecord, SourceDefinition) -\> ValidationResult\<NormalizedEvent\> | One valid and two invalid rows per category; no database access.                      |
| DetectionRule          | id(); evaluate(RuleWindow, RuleConfig, AccountContext) -\> List\<RuleMatch\>                         | Positive, below-threshold, timestamp-boundary and duplicate fixtures.                 |
| EventIngestService     | ingest(SourceId, InputStream) -\> BatchSummary                                                       | 10k-row batch, invalid row visibility, stable fingerprint and idempotent reimport.    |
| IncidentService        | create(CreateIncident); linkAlert(id,alertId,version); changeStatus(id,patch); appendNote(id,text)   | Transaction test: two competing sessions never silently overwrite an accepted change. |
| AccessPolicy           | requireAnalyst(UserPrincipal); requireAdmin(UserPrincipal)                                           | Unauthorized controller and service invocation return 403.                            |
| BackupService          | startBackup(actor) -\> JobId; restore(backupId, actor) -\> JobId                                     | Valid checksum/restore succeeds, tampered copy fails clearly.                         |
| DashboardService       | summarize(TimeRange) -\> DashboardSummary                                                            | Counts match seeded SQL and include lastRefreshedAt.                                  |

A DetectionRule returns RuleMatch values; AlertService owns creation of Alert and AlertEvent records. A SourceAdapter returns NormalizedEvent values and leaves rule evaluation to RuleEngine. This separation keeps validation, detection, and persistence cohesive.

# 4. Event Processing and Eight Detection Rules

## 4.1 Common pipeline and repeatability

1. Upload a bounded JSON Lines (JSONL) batch with source definition and input category. Separately import account context using a documented CSV template. Provide sample exports for each mandatory category.

2. For each row, validate category-specific required fields; preserve raw source details; parse timestamps into UTC with timeQuality; keep unknown original times explicitly marked when other required fields are valid; reject other invalid rows with a visible row number and reason.

3. Compute a deterministic SHA-256 fingerprint of source ID plus a canonicalized, unchanged source record (not a random upload ID); enforce uniqueness to avoid duplicate alerts after the exact same row is resubmitted.

4. Save valid events in batches using parameterized statements; apply required detection rules to affected time windows, including lookback events and historical baseline periods.

5. For matches, save alert summary (including rule severity and any context adjustment), immutable rule-setting snapshot, and every triggering AlertEvent link within one transaction; idempotency key suppresses repeated creation of an identical match.

6. Return accepted/rejected/duplicate counts and created alert IDs. Dashboard is a query over persisted state and displays a last-refreshed timestamp.

## 4.2 Explicit rules, keys, and algorithms

| **Rule** | **Entity/window and exact acceptance logic**                                                     | **Evidence / severity**                                                           |
|----------|--------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------|
| DET-01   | Account; \>=5 failed logins in 10 min. Configurable count/window are desired.                    | Medium+; list five event IDs and count/window.                                    |
| DET-02   | Account; \>=3 MFA denials in 5 min; look forward \<=5 min for approval after burst.              | Medium denial burst; High if later approval. Preserve both kinds of evidence.     |
| DET-03   | Authentication matched to CURRENT inactive/terminated account context at evaluation.             | High for any attempt; Critical for success. Include context status/version.       |
| DET-04   | Privilege escalation or privileged-group change event via explicit normalized type.              | High; event ID and target account.                                                |
| DET-05   | External source + protected host; \>=10 denies AND \>=5 distinct destination ports in 5 min.     | Medium+; source/host/count/distinct ports/evidence.                               |
| DET-06   | Internal source outbound destPort NOT IN administrator-approved port set.                        | Medium+; port, approved-list revision and evidence.                               |
| DET-07   | Source + base domain; \>=25 distinct subdomains in 10 min.                                       | Medium+; distinct count, example domains and evidence.                            |
| DET-08   | Same entity/category bucket; current \>=10 AND current \>=2 x mean(previous 6 matching periods). | At least a trend/alert marker; show current, baseline average, bucket definition. |

Rule time windows are measured using actual occurredAt when available; events without a trustworthy original time remain searchable but must not enter timed-window rules unless the documented time substitution is clearly marked and supported by the test. DET-08 uses six completed comparable periods and does not divide by zero or alert without six baseline periods. Evidence linking and deduplication keys prevent each successive threshold-crossing event from creating an uncontrolled duplicate alert. The default detection thresholds and windows match URS Section 7.1.

# 5. Database, Relationship Cardinalities, and Normalization

## 5.1 Logical tables and keys

| **Table**              | **Primary/foreign keys and essential columns**                                                                                                                                                                                                       | **Relationships**                                                          |
|------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------|
| AppUser                | user_id PK; username UQ; role; active; created_at; row_version                                                                                                                                                                                       | 1:1 UserCredential; 1:M IncidentNote/AuditEntry                            |
| UserCredential         | user_id PK/FK -\> AppUser; password_hash; hash_updated_at                                                                                                                                                                                            | 1:1 AppUser; only AuthService reads                                        |
| Source                 | source_id PK; name UQ; category; enabled                                                                                                                                                                                                             | 1:M Event; 1:M ImportBatch                                                 |
| Account                | account_id PK; account_key UQ                                                                                                                                                                                                                        | 1:M AccountContextRevision; nullable Event account FK                      |
| AccountContextRevision | revision_id PK; account_id FK; revision_no; status; department; privileged; effective_at; recorded_at; UQ(account_id,revision_no)                                                                                                                    | Account 1:M revisions; Event optionally refers to processing-time revision |
| ImportBatch            | batch_id PK; source_id FK; uploaded_by FK; created_at; counts; status                                                                                                                                                                                | 1:M RejectedRecord; 1:M Event                                              |
| RejectedRecord         | rejected_id PK; batch_id FK; row_number; reason; raw_payload                                                                                                                                                                                         | 1:M from ImportBatch                                                       |
| Event                  | event_id PK; batch_id FK; source_id FK; account_id FK?; context_revision_id FK?; occurred_at?; time_quality; received_at; event_type; outcome; host; src_ip; dst_ip; dst_port; domain; base_domain; raw_json; fingerprint; UQ(source_id,fingerprint) | Source 1:M; Alert M:N via AlertEvent                                       |
| Rule                   | rule_id PK (DET-01..08); name; default_severity; enabled                                                                                                                                                                                             | 1:M RuleSetting; 1:M Alert                                                 |
| RuleSetting            | rule_id FK; setting_name; value; revision; PK(rule_id,setting_name,revision)                                                                                                                                                                         | Revisioned rules; alerts snapshot actual settings                          |
| Alert                  | alert_id PK; rule_id FK; created_at; severity; status; reason; window_start/end; metrics_json; settings_snapshot; entity_key; match_key UQ; row_version                                                                                              | M:N Event via AlertEvent; M:N Incident via IncidentAlert                   |
| AlertEvent             | alert_id FK; event_id FK; composite PK                                                                                                                                                                                                               | M:N Alert\<-\>Event evidence                                               |
| Incident               | incident_id PK; title; description; severity; status; owner_id FK?; created_by FK; created_at; updated_at; resolution; row_version                                                                                                                   | M:N Alert via IncidentAlert; 1:M IncidentNote                              |
| IncidentAlert          | incident_id FK; alert_id FK; composite PK                                                                                                                                                                                                            | M:N Incident\<-\>Alert association                                         |
| IncidentNote           | note_id PK; incident_id FK; author_id FK; created_at; body                                                                                                                                                                                           | Incident 1:M; note is append only                                          |
| AuditEntry             | audit_id PK; actor_user_id FK?; actor_name_at_time; action; target_type/id; occurred_at; outcome; details_json                                                                                                                                       | Append-only; affected user may later be deactivated                        |
| BackupJob              | job_id PK; actor_user_id FK; status; file_id; checksum; started_at; finished_at; error?                                                                                                                                                              | 1:M AppUser jobs; fixed allowlisted path                                   |

**Figure 2. Relational Entity-Relationship Diagram**

![Figure 2. Relational Entity-Relationship Diagram](assets/system-design/figure-2.png)
## 5.2 Third normal form and Boyce-Codd normal form

For the named relational columns, each table has atomic values where practical (1NF), no non-key property depends on part of a composite primary key (2NF), and mutable user/source/context/rule descriptions are stored once in their owning tables rather than repeated across alerts or events (3NF). Functional determinants are enforced as candidate keys: e.g., username -\> AppUser row, (account_id, revision_no) -\> context revision, (rule_id, setting_name, revision) -\> setting value, (alert_id, event_id) -\> evidence link, and (incident_id, alert_id) -\> incident link. On these stated dependencies, the relational tables are designed for BCNF. Verify that every additional unique/business dependency discovered during coding is enforced by a candidate key; refactor if it is not.

Raw JSONB input, match metrics JSON and snapshots are intentionally immutable payload/evidence rather than the authoritative source of editable account, user, rule or incident attributes. Their internal nested structure is not claimed to be BCNF. They permit raw log recovery and time-of-decision audit without duplicating editable relational facts. Context revisions are immutable: changing account status inserts a new revision, never rewrites an earlier context revision referenced by an accepted event. Foreign keys use RESTRICT/soft deactivation for protected parents; retention first removes dependent AlertEvent/IncidentAlert links with an explicit policy and audit of what was purged.

## 5.3 Indexes and storage priorities

Start with event indexes on (occurred_at), (source_id, occurred_at), (account_id, occurred_at), (host, occurred_at), (src_ip, occurred_at), (base_domain, src_ip, occurred_at) and the unique (source_id, fingerprint). Add alert indexes on (status, severity, created_at) and incident on (status, updated_at). PostgreSQL EXPLAIN ANALYZE against the 100k-event dataset determines whether to keep or remove expensive indexes; do not create one index for every optional raw JSON key. Page results with limit/cursor to avoid loading 100k records in the browser.

# 6. Concurrent Access, Deadlock, and Lost-Update Control

## 6.1 Concrete two-record deadlock scenario

Two analysts operate on the same Incident I-17 and Alert A-42. Transaction T1 ("attach A-42 to I-17") locks Incident I-17 first, then needs Alert A-42 to update its disposition. Transaction T2 ("escalate A-42 and update linked incident") locks Alert A-42 first, then needs Incident I-17. T1 waits for Alert while holding Incident; T2 waits for Incident while holding Alert. This is a wait-for cycle and constitutes a real potential deadlock. The related incident and alert records already exist in the approved URS, so no new user requirement is needed.

| **Step** | **T1: incident-link workflow**        | **T2: alert-escalation workflow**           |
|----------|---------------------------------------|---------------------------------------------|
| 1        | Lock Incident I-17                    | Lock Alert A-42                             |
| 2        | Request Alert A-42 -\> waits          | Request Incident I-17 -\> waits             |
| 3        | Cycle: T1 waits on T2                 | Cycle: T2 waits on T1                       |
| 4        | DB chooses victim if prevention fails | Victim rolls back; caller must retry safely |

## 6.2 Prevent, detect, retry, and schedule

- Database control: use short PostgreSQL transactions, foreign keys, a consistent isolation policy, and SELECT ... FOR UPDATE only when needed. PostgreSQL detects deadlocks (SQLSTATE 40P01) and aborts one transaction; retry the complete idempotent business operation with bounded backoff (for example, at most two retries).

- Programming avoidance: every transaction that mutates Incident and Alert must acquire row locks in the globally defined order Incident ID ascending, then Alert ID ascending; sorted IDs within each class. Link insertion, incident status and alert status updates go through one service entry point. Never lock in reverse order.

- Lost-update protection: mutable Incident and Alert rows have row_version. An incoming expectedVersion must match; otherwise return HTTP 409 and show the latest record for reload. AppUser/context edits use the same approach.

- Management/operational control: schedule restore and bulk retention/purge for a documented maintenance window, block new writes during those tasks, and avoid launching large conflicting batch imports during a restore.

- Contrast: a DBMS without deadlock detection would require strict lock ordering plus timeouts and recovery logic; PostgreSQL adds detection, but it does not replace designing lock order.

## 6.3 Other risks / five-session test

Other realistic cycles are Account\<-\>ContextRevision when updating context while importing events, RuleSetting\<-\>Alert when changing rules while persisting alerts, and parent Event\<-\>dependent AlertEvent during retention. Avoid these by immutable context revisions, reading rules without holding write locks, completing alert evidence inserts atomically, and scheduling retention as a separate maintenance action. Verify five clients can search/update/import simultaneously and that at least one stale edit returns a handled conflict instead of quietly overwriting another analyst's note or status.

## 6.4 Lock ownership and transaction review

| **Possible shared-record conflict** | **Avoidance invariant**                                                                                                  | **Verification**                                                                    |
|-------------------------------------|--------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------|
| Incident / Alert                    | Mutating transaction locks incident before related alert, IDs ascending within each type.                                | Two controlled threads attempt opposite edits; no unhandled failure or lost update. |
| Account / ContextRevision           | Never mutate an old revision; context update inserts a revision and updates account under one ordered transaction.       | Concurrent import + context edit preserves the revision an event used.              |
| RuleSetting / Alert                 | Read an immutable rule revision for each batch; do not hold a rule-setting write lock while inserting alerts.            | Admin tuning during ingest does not reinterpret saved alert thresholds.             |
| Event / AlertEvent / purge          | Normal ingest writes parents before evidence links; retention removes links before older parent rows during maintenance. | Purge followed by FK integrity check and application search.                        |

The table identifies write paths that can touch more than one related record. Dashboard and search queries use read-only transactions and avoid explicit row locks. Additional multi-record workflows follow the same lock order and transaction review.

# 7. Security, Recovery, and Deployment

## 7.1 Authentication, authorization, and safe input

Store only salted adaptive password hashes using Spring Security PasswordEncoder (BCrypt or Argon2 library), not plaintext or reversible encryption. Use a server-side authenticated session carried in a Secure, HttpOnly, SameSite cookie; log out invalidates it. Every request to an admin endpoint checks ADMIN at the service/controller boundary, not just hidden React menus. A deactivated account is denied at new login and rechecked for ongoing sensitive actions. Enable CSRF defenses for cookie-based modifying requests. Render raw logs as escaped text; parse uploaded JSON with bounded size/depth, no eval or HTML injection.

In our Mini-SIEM architecture rate limiting should be implemented to help reduce excessive API requests. We will implement rate limiting on API on all endpoints. The limits are different for each endpoint as each will need to be called a certain number of times. This limit will help restrict how many requests a single account or IP can make. If an account hits this limit then it will return HTTP 429 (Too Many Requests). This will help protect us from server issues and also help limit the scope of DDOS attacks in the future.These limits will be tested to ensure they do not interfere with the performance requirements established in our system design.

## 7.2 Key generation and encrypted network traffic

For the demonstration, generate a project-local CA private key and public certificate using OpenSSL. Issue a server certificate (with subject-alternative names for the demo host) and a PostgreSQL server certificate signed by that CA. Configure Spring Boot to serve compiled React assets and /api over HTTPS (TLS 1.2/1.3), and configure PostgreSQL ssl=on with JDBC sslmode=verify-full and the mounted CA certificate. Import only the CA PUBLIC certificate to the five client/browser trust stores; never distribute the CA private key. TLS handshakes exchange public certificate/ephemeral session keys automatically. Keep app/DB private keys in local secrets volumes, never Git. Validate with a trusted HTTPS browser request, a failed request without trust, and a JDBC connection that rejects a wrong server name. Do not use trust-all or disable certificate checks in acceptance.

## 7.3 Backup, restore, retention, and operational recovery

1. Provide ADMIN-only backup action. Run a fixed pg_dump custom-format operation through a dedicated allowlisted service/script. Record file ID, creation time, SHA-256 checksum, exit status and actor; do not expose arbitrary shell input.

2. Copy the backup to a separate local directory or removable/cloud-controlled destination not on the same writable PostgreSQL volume; restrict its file permissions. Document how to create a second copy.

3. For restore, enter maintenance mode, reject new application writes, take a protective current snapshot, verify backup checksum, restore to a clean database using pg_restore, re-run integrity checks, then restart/resume the application. Audit the start, failure or success.

4. Retention purges must show the planned date/range, require ADMIN confirmation, delete dependent evidence/relationships consistently, and write an audit summary before/after operation. Reject partial-success claims.

5. Exercise AC-11 with a known point-in-time backup followed by a visible incident/context change, then restore and compare user, event, alert, incident and link counts plus a sampled relationship. Capture screenshots/log excerpts of results.

# 8. User Interface Design and Assumptions

## 8.1 Screen structure and navigation

The browser interface presents the same saved records through role-checked pages. After login, an analyst opens the dashboard, reviews alerts, follows an alert to its supporting events, and creates or updates an incident. An administrator also has pages for sources, application users, account context, rule settings, audit review, retention, and backup or restore. The optional read-only reviewer remains deferred under USR-03.

| **Page or view**      | **Main contents**                                                                                                                           | **Navigation and access**                                                                |
|-----------------------|---------------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------|
| Sign-in               | Username and password; generic error on invalid login.                                                                                      | Public route; redirect authorized user to dashboard.                                     |
| Dashboard             | Open alerts by severity; recent High alerts; incident statuses; event or alert trend; last refresh time.                                    | Analyst and Administrator; severity summary links to filtered alert list when practical. |
| Event search / detail | Time range plus source, account, host, address or severity filters; normalized fields and raw details separated.                            | From sidebar, alert evidence or incident details; server-side page limits.               |
| Alerts                | Status, severity, rule, entity, reason, matched event links; status change and required dismissal note.                                     | Select an alert to inspect evidence or link to an incident.                              |
| Incidents             | Title, status, owner, severity, linked alerts/events, author-stamped notes and close summary.                                               | Open from alert or incident list; stale record edit returns 409.                         |
| Reports / exports     | Selected date range, event/alert trends, incident totals and CSV downloads.                                                                 | Only user-authorized records are returned by the server.                                 |
| Administration        | Users, sources, contexts, rule settings, audit history searchable by time, actor, action and affected item, retention and recovery actions. | Administrator only; the server repeats all authorization checks.                         |
| 404                   | Shows a message that a record cannot be found.                                                                                              | Only processed when a not valid route is used.                                           |

The interface uses readable table headings, labeled form fields, visible error messages, and keyboard-accessible controls. Color is accompanied by severity text so that alert meaning does not depend on color alone. Confirmation prompts are used for destructive retention actions and backup restoration. Browser state may hold filters and form drafts; PostgreSQL stores the authoritative security and investigation records.

## 8.2 Assumptions and dependencies

| **Assumption or dependency** | **Effect on the design**                                                                                                                                           |
|------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Demonstration data           | Generated or sanitized IAM, MFA, Windows/Linux, firewall/gateway and DNS logs plus account context are available. Live vendor connectors are unnecessary.          |
| Operating environment        | A documented team computer runs Docker Compose, the Java service, the browser bundle and PostgreSQL. Performance results are reported with machine specifications. |
| Network trust                | The reverse proxy serves HTTPS. Test clients trust the certificate or a documented test CA. Database traffic stays on the private application network.             |
| External software            | Java 21, Spring Boot, React, TypeScript, PostgreSQL, Flyway, Docker Compose and test libraries are version-pinned for repeatable setup.                            |
| Operating limits             | Acceptance covers at least 100,000 events, 2,000 alerts, 100 incidents and five concurrent sessions. There is no enterprise-availability commitment.               |
| Scope and deployment         | User-approved detection rules and history requirements remain unchanged; automatic remediation and direct vendor integrations remain outside required scope.       |

The selected design is expected to be usable on one demonstrator machine with a local database volume and a documented backup location. External SMTP service and the Read-Only Reviewer are desired features that can be deferred without changing the required workflow. Any resulting dependency limitation is recorded in the acceptance report.

# 9. Testing, Acceptance, and Performance

## 9.1 Test layers and acceptance evidence

Unit tests evaluate pure source mappings and DET-01-08 thresholds; integration tests run PostgreSQL-backed CRUD, FK, optimistic lock, audit, deadlock retry and backup/restore; UI smoke tests execute sign-in/search/incident workflows in a real browser. Black-box tests validate observable behavior from the URS, and white-box tests validate the branching algorithms and transaction boundaries. Test fixtures must include normal and just-below-threshold cases for every rule. Additionally we shall test and validate the HTTP 404 and the HTTP 429 items. We shall accomplish this by ensuring that HTTP 404 responds correctly to invalid routes and that HTTP 429 is rate limiting correctly.

| **URS acceptance** | **Repeatable test / expected outcome**                                                                           | **Evidence**                                      |
|--------------------|------------------------------------------------------------------------------------------------------------------|---------------------------------------------------|
| AC-01              | Anonymous access 401/redirect; Analyst forbidden Admin 403; Admin allowed; bad sign-in generic error.            | HTTP assertions and two role screens.             |
| AC-02              | Import JSONL for IAM, MFA, Windows, Linux, Firewall/SWG, DNS, and context CSV; search each category.             | Batch summary + search table.                     |
| AC-03              | DET-01..08 suspicious fixtures create stated min severity; boundary fixtures do not; evidence/counters match.    | Eight signed-off rule fixture logs.               |
| AC-04              | Open alert -\> evidence -\> create incident -\> link mixed alerts -\> note -\> status -\> close with resolution. | UI walkthrough + saved row verification.          |
| AC-05              | Inactive attempt High, inactive success Critical; revision linked and visible.                                   | Context fixture and two alert details.            |
| AC-06              | Hour/day/week or day/week/month buckets; events and alert counts and severity/status summary.                    | Dashboard screenshot and query totals.            |
| AC-07              | ADMIN insert/edit/deactivate/delete appropriate user/context row; restart; preserved audit references.           | Before/after queries and UI.                      |
| AC-08              | Five concurrent sessions; stale version yields 409; no lost accepted incident change.                            | Browser sessions + conflict test log.             |
| AC-09              | TLS browser and JDBC verified; passwords hashed; least-privilege block.                                          | Cert test, DB config, hash sample (not password). |
| AC-10              | Audit sign-in, role change, context edit, rule edit, incident status, alert disposition and recovery.            | Admin audit filtered list.                        |
| AC-11              | Backup -\> change incident/context -\> restore -\> relationships and counts match backup point.                  | Checksum, restore log, SQL integrity report.      |
| AC-12              | PERF-01..07 on documented hardware and data; no unhandled application crash.                                     | Timing CSV and 60-minute run log.                 |

## 9.2 Performance test protocol

Use a fixed acceptance setup recorded with CPU, RAM, Docker/OS, Java/PostgreSQL versions and dataset generator seed. Seed at least 100,000 unique accepted events, 2,000 alerts, and 100 incidents; include all rule positive/negative cases. Measure PERF-02 from accepted 10,000-row import start until rule checks finish (\<=300 seconds). Measure the first useful event-search page (\<=5 seconds) using common indexed filters. Measure dashboard usable after auth (\<=5 seconds). Run five authenticated sessions with background import and edits; log responses and any 409 conflicts. Capture 60-minute stability logs. The recorded test results establish whether the performance criteria are met.

## 9.3 Testable quality gates before feature expansion

- Gate A: schema migration, login, HTTPS and seeded data work on a clean Docker Compose setup.

- Gate B: six event source categories and account context are searchable; malformed and duplicate records produce predictable results.

- Gate C: DET-01..DET-08 positive and negative fixtures pass with linked evidence.

- Gate D: incident edits, all audit duties, administrator functions, deadlock/409 tests, and CSV exports pass.

- Gate E: TLS end-to-end, restore, 100k data performance, retention-control testing, and a 60-minute run meet AC-01..12. Only then attempt desired email or read-only reviewer.

# 10. Four Formal Design Approaches

Each design method addresses the functional, detection, persistence, concurrency, recovery, security, performance, and acceptance requirements from the URS. The methods differ in their organization of processing, data, and control. Each decomposition below identifies operations, inputs, outputs, and dependencies.

## 10.1 Approach A - Object-oriented design (OOD)

Object-oriented design groups data and behavior around domain objects such as Event, Source, Alert, Incident, AccountContextRevision, and Rule. Each object supports operations appropriate to its purpose, including normalize, evaluate, attach, close, and back up. Interfaces separate source parsing, rule evaluation, persistence, and application services. Composition is favored over deep inheritance. Six application packages contain the main functions: access, ingestion, detection, investigation, reporting, and administration. Shared security and database utilities support these packages.

| **Object/service**                             | **Main responsibility**                                                               | **Required inputs -\> outputs**                                    |
|------------------------------------------------|---------------------------------------------------------------------------------------|--------------------------------------------------------------------|
| EventNormalizer + SourceAdapter                | Validate and map a source-specific record into an immutable normalized event.         | RawRecord, SourceDefinition -\> NormalizedEvent or RejectionReason |
| EventIngestService                             | Enforce hash-based idempotency; save accepted events and rejected-record explanation. | Batch, Source -\> persisted Event IDs, BatchSummary                |
| DetectionRule interface; eight implementations | Compute a deterministic detection result with evidence and threshold values.          | EventWindow, RuleConfig, AccountContext -\> RuleMatch list         |
| AlertService                                   | Save alert and evidence atomically; handle queue/dispositions.                        | RuleMatch -\> Alert, AlertEvent rows, audit                        |
| IncidentService                                | Create, link, update, close incidents and append immutable notes.                     | Commands + current version -\> IncidentView or HTTP 409            |
| AccountContextService                          | Create immutable context revisions and return latest effective status.                | Context update -\> revision ID; account lookup                     |
| AuditService                                   | Persist actor, action, target, timestamp and outcome.                                 | AuthorizedCommand / AuthenticationResult -\> audit row             |
| BackupService                                  | Coordinate fixed backup/restore operations, never arbitrary client shell commands.    | Admin request + approved backup ID -\> Job status                  |
| Query/ReportService                            | Paginated filters, dashboard aggregates, trend buckets and CSV exports.               | SearchFilters / time range -\> DTOs, CSV                           |

## 10.2 Approach B - Top-down iterative refinement

Start from the user goal "Operate Mini-SIEM." Divide into six actions, then refine each until a module has one purpose and a narrow I/O contract. Modules near the root coordinate while leaf modules validate, read, compute, write or render. Each parent below has no more than six children, within the course's Miller's Law guidance.

- Operate Mini-SIEM -\> authenticate session; accept source data; detect suspicious activity; investigate alerts; present reports; administer and recover.

- Accept source data -\> identify source; parse source row; validate required fields; normalize timestamps/entities; reject or save; return batch outcome.

- Detect suspicious activity -\> load event window; load effective context/config; evaluate DET-01-DET-08 through a rule registry; deduplicate matches; persist evidence.

- Investigate alerts -\> search events; review alert; create/link incident; append note; change status; close with resolution.

- Administer and recover -\> manage users; manage sources; revise context; manage rule settings; audit/retention; backup/restore.

Example refinement contract: EvaluateDetection(input: OrderedEvents, RuleSettings, EffectiveContext) -\> RuleMatch\[\]; it must not write the database. PersistMatches(input: RuleMatch\[\]) -\> CreatedAlertIds; it manages database transactions and duplicate constraints. This isolates business decisions from side effects.

## 10.3 Approach C - Dynamic data-flow analysis (DDFA)

Use transform-centered factoring, with afferent input, central transform, and efferent output. Afferent flow collects and validates source rows and policy/context; the central transform normalizes, groups event windows and applies the eight rules; efferent branches store events/alerts, produce dashboard/report responses, and return validation results. Feedback for an incident update is a separate transaction, not a hidden feedback edge in a rule bubble.

| **Data-flow transform** | **Incoming data**                                                 | **Outgoing data**                                  |
|-------------------------|-------------------------------------------------------------------|----------------------------------------------------|
| P1 Receive/validate     | JSONL source rows, source ID, input schema                        | Valid raw records, explicit rejected rows          |
| P2 Normalize/context    | Valid raw records, source mapping, timestamp rules, account state | NormalizedEvent, linked context revision           |
| P3 Group windows        | Accepted events, event time, account/host/IP/domain               | Ordered grouped windows and baseline period counts |
| P4 Match policies       | Grouped windows, DET-01-08 thresholds, approved ports             | RuleMatch{rule, severity, evidence IDs, metrics}   |
| P5 Save evidence        | Event ID, RuleMatch, prior alert natural key                      | Alert rows, AlertEvent rows, audit records         |
| P6 Present/query        | Authenticated filters, saved events/alerts/incidents              | Dashboard DTO, paginated results, reports          |

**Figure 3. Factored Dynamic Data-Flow Design**

![Figure 3. Factored Dynamic Data-Flow Design](assets/system-design/figure-3.png)

## 10.4 Approach D - Static data-structured (Jackson) design

The Jackson philosophy matches program structure to the structure of input and output data. This is especially natural for a bounded import: Batch = one or more SourceRecord; SourceRecord = common header plus one selected source payload; ValidRecord maps to Event; Window = one or more Events grouped by rule/entity/time; RuleResult = zero or more Matches; Alert has one or more Evidence links. Selection chooses source category and rule, iteration processes records, and sequence performs validation before output.

| **Jackson input/output structure**                               | **Sequence, iteration, or selection** | **Program operation aligned to data**                   |
|------------------------------------------------------------------|---------------------------------------|---------------------------------------------------------|
| ImportBatch = SourceHeader + {SourceRecord}\*                    | Sequence + iteration                  | readHeader -\> forEachRecord -\> writeImportSummary     |
| SourceRecord = IAM \| MFA \| Windows \| Linux \| Firewall \| DNS | Selection                             | selectAdapter -\> parseFields -\> preserveSourceDetails |
| Record = required fields + optional fields                       | Sequence, optional parts              | checkMinimumFields -\> normalizeCommonFields            |
| RuleWindow = RuleID + EntityKey + {Event}\*                      | Sequence + iteration                  | groupByRuleEntityWindow -\> evaluateWindow              |
| RuleMatch = metrics + {EvidenceEvent}+                           | Sequence + iteration                  | saveAlert -\> saveEvidenceLinks                         |
| Report = Header + {PeriodSummary}\* + Footer                     | Sequence + iteration                  | calculateBuckets -\> renderRows -\> export              |

Jackson static data-structured design fits repeated file records, source-specific data selection, and structured reports. However, user sessions, incident state changes, role checks, and simultaneous database transactions cross several data structures. For these reasons, its main use in the selected implementation is within source parsers and reporting routines. The data-to-program correspondence is shown by the sequence, selection, and iteration mappings above.

# 11. Comparative Technical Metrics and Selection

The following scores compare the expected design qualities of the four approaches. Each of the first eight technical criteria receives 1 to 5 points with equal weight. A 5 indicates a clear boundary or favorable dependency pattern in the stated decomposition; 4 indicates mostly separate responsibilities; 3 indicates several shared dependencies; 2 indicates cross-cutting coordination in core operations; and 1 indicates an unsuitable decomposition. For data and control coupling, higher scores mean fewer unnecessary dependencies. The scores use the package, module, transform, and data-structure definitions in Section 10 and the specific review checks in Section 11.3. These are design-stage assessments that can be tested against the implemented dependencies. Overall fit is listed separately as a summary and is excluded from the technical subtotal.

| **Metric / concern**                            | **OOD** | **Top-down** | **DDFA** | **Jackson static** |
|-------------------------------------------------|---------|--------------|----------|--------------------|
| Functional cohesion (5 high)                    | 5       | 4            | 5        | 4                  |
| Low data coupling (5 best)                      | 4       | 3            | 4        | 3                  |
| Low control coupling (5 best)                   | 4       | 3            | 4        | 3                  |
| Factoring and low-change blast radius           | 5       | 4            | 5        | 3                  |
| Black-box reuse and fan-in                      | 5       | 4            | 4        | 3                  |
| Scope of effect within control                  | 4       | 3            | 4        | 3                  |
| Fit for CRUD + concurrent state                 | 5       | 4            | 3        | 2                  |
| Fit for event batch transforms                  | 4       | 4            | 5        | 5                  |
| Overall fit for Mini-SIEM scope                 | 5       | 4            | 4        | 3                  |
| **Eight-criterion technical subtotal (max 40)** | **36**  | **29**       | **34**   | **26**             |

| **Metric**            | **OOD**                                                   | **Top-down**                                    | **DDFA**                                    | **Jackson**                                                         |
|-----------------------|-----------------------------------------------------------|-------------------------------------------------|---------------------------------------------|---------------------------------------------------------------------|
| First-level fan-out   | 6 cohesive packages                                       | 6 major activities                              | 3 branches; 6 transforms                    | 6 input alternatives                                                |
| Typical deeper fan-in | Audit/Access/Repository interfaces reused by 4-6 packages | Shared I/O helpers reused by several leaves     | Shared validation and transform pipelines   | Parser loops reused for each source format                          |
| Where coupling arises | Repositories if domain services bypass ownership          | Parent control flags and shared structures      | Shared schema across bubbles                | Cross-cutting state outside record structure                        |
| Main weakness         | Risk of too many tiny classes/layers                      | A change in workflow can alter several branches | Incident state feels awkward in linear flow | Web sessions/roles and database transactions cross input boundaries |

## 11.1 Miller's Law, Graicunas' Law, scope, and black boxes

Miller's Law is commonly summarized as 7 plus or minus 2 items that can be handled at one level of attention. The six main application packages provide a manageable first level; each complex package is then divided into smaller services. Graicunas' Law models the rapid growth in possible management relationships as a group grows. Using N(2^(N-1) + N - 1), the count is 44 for four people and 222 for six people. The same principle supports limiting component interactions through stable interfaces. Authorization, normalization, and audit services may have high fan-in because several modules reuse them. Individual detection rules keep low fan-out by depending on a small set of declared inputs. Detection decisions remain within the rule engine, while incident state changes remain within IncidentService. Each service exposes a black-box interface with defined inputs and outputs.

## 11.2 Selected method

Object-oriented design (OOD) is selected for implementation. It provides direct models for incidents, alerts, immutable event evidence, access policy, and audit records. Separate rule and source-adapter interfaces keep most changes local to one package. Java and Spring Boot support these class and service boundaries. Top-down refinement also informs the task sequence, dynamic data-flow analysis describes ingestion and detection, and Jackson structures guide file parsing and report generation.

## 11.3 What the comparison scores measure

The comparison uses expected module boundaries and dependencies. During implementation, cohesion can be reviewed by counting unrelated reasons for changing a class, while coupling can be reviewed through public parameters and package dependencies. The checks below connect each course metric to a specific design concern.

| **Metric**                     | **Interpretation for Mini-SIEM**                                                                           | **Review check**                                                               |
|--------------------------------|------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------|
| Cohesion                       | Each service has one central purpose (e.g., normalize records or mutate incidents).                        | Can one change be made without modifying unrelated functions?                  |
| Data coupling                  | Modules exchange declared DTOs, IDs, and rule results rather than shared mutable database objects.         | Inspect public parameters and imports across packages.                         |
| Control coupling               | One component does not pass mode flags commanding another to run unrelated algorithms.                     | Count cross-module boolean/mode switches and eliminate unnecessary ones.       |
| Factoring / Miller's Law       | Keep around six stable first-level responsibilities and refine complex components behind named submodules. | Draw direct children/dependencies for each coordinator.                        |
| Graicunas / interactions       | More unrestricted pairwise contacts increase coordination risk; keep dependencies directional.             | Review package dependency diagram for uncontrolled edges.                      |
| Scope of control/effect        | Owner of a decision can contain the behavioral consequences of changing it.                                | Change one rule threshold and note touched packages/tests.                     |
| Black boxes / fan-in / fan-out | Reuse narrow, tested interfaces; no rule class needs broad knowledge of unrelated services.                | Count incoming users of stable interfaces and outgoing dependencies per class. |

## 11.4 Equivalent scenario across all four designs

For DET-01, an account produces five failed IAM sign-ins within ten minutes. In OOD, IdentityAdapter returns NormalizedEvent objects; the DET-01 rule evaluates the time window and returns RuleMatch; AlertService stores the result and links its evidence. Top-down refinement performs import, validation, normalization, rule checking, evidence storage, and alert display in sequence. In DDFA, the source records pass through input validation, event grouping, rule evaluation, and output storage. In the Jackson approach, repeated IAM records are grouped by account and time before a rule result and its evidence references are produced.

Each method produces the same expected result: five stored events, at least one Medium alert for DET-01, the observed count and time window, links to the supporting events, and a role-checked analyst view. This common outcome allows comparison of internal design quality while preserving the functional requirements.

# 12. Implementation Plan

## 12.1 Development milestones

| **Date**           | **Planned result**                                                                                                                                  | **Critical dependency**                                                          |
|--------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------|
| Oct 18-24          | Review all four design methods and metrics; complete ERD and available digital figures; validate the selected interface, database and test designs. | URS baseline, reviewed contracts and database model.                             |
| Before Oct 25 noon | Email the design specification to Professor Greenberg before Sunday noon.                                                                           | Four design views and measurement evidence reviewed.                             |
| Tue Oct 27         | Turn in printed design specification at start of class.                                                                                             | Final print copy matches emailed design unless professor authorizes corrections. |
| Oct 25-Nov 1       | After completing the design, initialize database migrations, Compose setup, HTTPS, login/roles and browser navigation.                              | Schema and access path unblock dependent modules.                                |
| Nov 2-12           | Implement ingestion, eight rule tests, alert and incident workflows, UI reports, audit and administration.                                          | Stable DTOs, source fixtures and rule contracts.                                 |
| Nov 13-18          | Run five-user conflicts, restore, security, performance and one-hour demonstration tests; prepare complete project package.                         | Integrated end-to-end release candidate.                                         |
| Nov 19             | Submit implementation and all required documentation; present the working Mini-SIEM.                                                                | URS, design, code, demonstrations and acceptance evidence.                       |

## 12.2 Integration sequence and acceptance readiness

Implementation begins with the database schema, application startup, and role enforcement because these are dependencies for event intake and incident updates. Source adapters and detection rules can then be developed against their Java interfaces while browser views use the defined REST responses. Integration tests verify the import-to-alert flow before dashboard and incident features are added. A final feature freeze leaves time for concurrent-use, recovery, performance, and presentation testing before November 19.

# 13. Reuse, Optimization, and Revision Control

## 13.1 Reusable artifacts

Reusable specification: stable FR/DET/AC IDs, source input meanings, security/retention expectations, positive/negative rule fixtures and acceptance procedures. Reusable design: SourceAdapter, DetectionRule, NormalizedEvent/RuleMatch contracts, authorization policy, EventQueryFilter, incident optimistic update policy, backup restore checklist, and migration/test setup. Avoid coupling a component to one vendor log or one screenshot.

## 13.2 Time and space optimization opportunities

| **Area**    | **Optimize for time**                                                                         | **Optimize for space / risk**                                          |
|-------------|-----------------------------------------------------------------------------------------------|------------------------------------------------------------------------|
| Ingestion   | Batch prepared inserts, keep transactions short, index window keys.                           | Bound upload size; do not keep full batch in heap; discard duplicates. |
| Search      | Composite date/entity indexes, limited page size, query plans.                                | Index only demonstrated frequent filters; archive/retain by date.      |
| Detection   | Evaluate only affected windows, cache approved-list config during batch; DB grouping by keys. | Store match summary and evidence links, not duplicate full raw rows.   |
| Dashboard   | Aggregate SQL buckets; short-lived query cache if measured necessary.                         | Avoid always-on per-user snapshots and separate analytics DB.          |
| Persistence | PostgreSQL bulk copy / prepared statements after profiling.                                   | Retention and bounded JSON payload; VACUUM/ANALYZE after large loads.  |

## 13.3 Change control

The October 6 URS remains the requirements baseline. Design changes are recorded with their effects on Java interfaces, database tables, tests, and deployment. A change affecting required functions or acceptance targets must be reviewed with Professor Greenberg before the URS is amended. Performance problems are addressed first through query and processing improvements.

# Appendix A. Requirement-to-design traceability

| **URS IDs**         | **Owning design sections** | **Verification**                             |
|---------------------|----------------------------|----------------------------------------------|
| USR-01-03; FR-01-03 | 2.3; 3.1; 7.1; 8.1         | AC-01; optional reviewer explicitly deferred |
| FR-04-08; IN-01-03  | 3.1; 4.1-4.2; 5.1          | AC-02 / invalid/duplicate fixtures           |
| FR-09-11            | 2.3; 3.1; 8.1              | AC-04; saved search desired                  |
| FR-12-16; DET-01-08 | 3.1; 4.2; 5.1; 8.1         | AC-03 / AC-05 / evidence                     |
| FR-17-21; COR-01-02 | 2.3; 3.3; 5.1; 6.2; 8.1    | AC-04; COR-02 desired                        |
| FR-22-25; OUT-01-06 | 3.1; 8.1; 9.1              | AC-06; OUT-06 desired                        |
| FR-26-31            | 2.3; 3.1; 7.1; 7.3; 8.1    | AC-07 / AC-10; email desired                 |
| DATA-01-04          | 5.1-5.2; 7.3               | AC-07 / relationship tests                   |
| CON-01-03           | 6.1-6.4; 9.2               | AC-08 / PERF-05                              |
| REC-01-03           | 7.3                        | AC-11                                        |
| SEC-01-06           | 7.1-7.2; 8.1               | AC-01 / AC-09 / AC-10                        |
| PERF-01-07          | 5.3; 7.3; 9.2; 13.2        | AC-12 / retention procedure                  |
| AC-01-12            | 9.1-9.2                    | Signed acceptance sheet and demo             |

# Appendix B. Glossary

| **Term**      | **Meaning in this design**                                                                                      |
|---------------|-----------------------------------------------------------------------------------------------------------------|
| API / REST    | Application programming interface / Representational State Transfer; HTTP endpoints used by browser and server. |
| DTO           | Data transfer object. A typed request or response shared across a defined interface.                            |
| ERD / FK / PK | Entity-relationship diagram / foreign key / primary key, used to document relational tables and links.          |
| Flyway        | A versioned database migration tool that applies tracked schema changes in order.                               |
| OOD / DDFA    | Object-oriented design / dynamic data-flow analysis, two of the four compared methods.                          |
| SIEM          | Security Information and Event Management; centralized security event review and alerting.                      |
| TLS           | Transport Layer Security, used to encrypt network communications.                                               |
| JSONL / JSONB | JSON Lines file input / PostgreSQL binary JSON column type.                                                     |
| URS           | User Requirements Specification, the accepted description of required behavior.                                 |
