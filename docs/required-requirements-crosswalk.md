# Requirements and verification guide!

The User Requirements Specification (URS) contains the full requirement wording, thresholds, and acceptance conditions. This table helps us find the tests and application workflows that exercise each required item.

Start with [the acceptance guide](acceptance-foundation.md). Results and screenshots can be collected during the final demonstration using the release checklist.

| Requirement | URS topic | Verification area |
|---|---|---|
| USR-01 | Security Analyst | Browser roles and access tests |
| USR-02 | System Administrator | Browser roles and access tests |
| FR-01 | User Authentication | Login UI and access tests |
| FR-02 | Role Enforcement | Login UI and access tests |
| FR-03 | Session Handling | Login UI and access tests |
| FR-04 | Event Intake | Ingestion and Admin UI |
| FR-05 | Input Validation | Ingestion and Admin UI |
| FR-06 | Consistent Event Fields | Ingestion and Admin UI |
| FR-07 | Duplicate Handling | Ingestion and Admin UI |
| FR-08 | Source Identification | Ingestion and Admin UI |
| FR-09 | Event Search | Events, alerts and incident UI |
| FR-10 | Event Detail | Events, alerts and incident UI |
| FR-12 | Rule Checking | Events, alerts and incident UI |
| FR-13 | Alert Creation | Events, alerts and incident UI |
| FR-14 | Alert Queue | Events, alerts and incident UI |
| FR-15 | Alert Status | Events, alerts and incident UI |
| FR-16 | Alert Evidence | Events, alerts and incident UI |
| FR-17 | Incident Creation | Events, alerts and incident UI |
| FR-18 | Incident Relationships | Events, alerts and incident UI |
| FR-19 | Incident Notes | Events, alerts and incident UI |
| FR-20 | Incident Status | Events, alerts and incident UI |
| FR-21 | Cross-Source Grouping | Events, alerts and incident UI |
| FR-22 | Main Dashboard | Dashboard and reports UI |
| FR-23 | Time-Range Selection | Dashboard and reports UI |
| FR-25 | Data Freshness | Dashboard and reports UI |
| FR-26 | Application User Management | Administration and audit UI |
| FR-27 | Context Management | Administration and audit UI |
| FR-28 | Rule Setting Management | Administration and audit UI |
| FR-29 | Audit Trail | Administration and audit UI |
| FR-30 | Export | Administration and audit UI |
| IN-01 | Time Interpretation | Ingestion and source fixtures |
| IN-02 | Sanitized Demonstration Data | Ingestion and source fixtures |
| IN-03 | Partial Data | Ingestion and source fixtures |
| OUT-01 | Alert Output | Browser views and exported output |
| OUT-02 | Incident Output | Browser views and exported output |
| OUT-03 | Event Search Output | Browser views and exported output |
| OUT-04 | Trend Output | Browser views and exported output |
| OUT-05 | Administrative Audit Output | Browser views and exported output |
| DET-01 | Repeated Failed Authentication | Positive/control rule fixtures |
| DET-02 | MFA Fatigue Pattern | Positive/control rule fixtures |
| DET-03 | Inactive or Terminated Account Activity | Positive/control rule fixtures |
| DET-04 | Privilege Change | Positive/control rule fixtures |
| DET-05 | External Scan Pattern | Positive/control rule fixtures |
| DET-06 | Unapproved or Rare Outbound Port | Positive/control rule fixtures |
| DET-07 | DNS Tunneling Indicator | Positive/control rule fixtures |
| DET-08 | Volume Trend Anomaly | Positive/control rule fixtures |
| COR-01 | Related Alert Correlation | Alert and incident relationships |
| DATA-01 | Record Creation | Database, retention and recovery checks |
| DATA-02 | Record Update | Database, retention and recovery checks |
| DATA-03 | Record Deletion and Retention | Database, retention and recovery checks |
| DATA-04 | Relationship Integrity | Database, retention and recovery checks |
| CON-01 | Concurrent Sessions | Five-user and update conflict checks |
| CON-02 | Event Input During Use | Five-user and update conflict checks |
| CON-03 | Conflicting Updates | Five-user and update conflict checks |
| REC-01 | Full Backup | Backup and restore rehearsal |
| REC-02 | Restore | Backup and restore rehearsal |
| REC-03 | Failure Visibility | Backup and restore rehearsal |
| SEC-01 | Protected Network Communication | HTTPS, roles and security checks |
| SEC-02 | Credential Protection | HTTPS, roles and security checks |
| SEC-03 | Least Privilege by Role | HTTPS, roles and security checks |
| SEC-04 | Sensitive Context Minimization | HTTPS, roles and security checks |
| SEC-05 | Audit Protection | HTTPS, roles and security checks |
| SEC-06 | Safe Display | HTTPS, roles and security checks |
| PERF-01 | Stored Data Set | Scale, timing and stability tests |
| PERF-02 | Batch Processing | Scale, timing and stability tests |
| PERF-03 | Interactive Search | Scale, timing and stability tests |
| PERF-04 | Dashboard Response | Scale, timing and stability tests |
| PERF-05 | Concurrent Users | Scale, timing and stability tests |
| PERF-06 | Demonstration Stability | Scale, timing and stability tests |
| PERF-07 | Retention Control | Scale, timing and stability tests |

## Desired features (basically skip for now)

The URS lists these as desired features, which can be deferred while the required work is completed (aka this project is already massive and the deadline is approachign extremely quickly, so let's just ignore these for now and crack onto the required stuff above first):

- `USR-03` - Read-Only Reviewer
- `FR-11` - Saved Investigation Context
- `FR-24` - Drill Down
- `FR-31` - High-Severity Notification
- `OUT-06` - Acceptance/Demonstration Report
- `COR-02` - Cross-Source Escalation

## Customer acceptance being done

AC-01 through AC-12 are described in URS section 11. Those twelve criteria are the final demonstration checks; System Design section 9 also identifies missing-route HTTP 404 and rate-limit HTTP 429 cases. Once the team (my laptop + at least one other member) has run the checks, we could add the results to the final report with the commit, machine, inputs, and observed behavior.
