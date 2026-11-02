**Mini Security Information and Event Management System**

USER REQUIREMENTS SPECIFICATION

COSC 4319 Software Engineering  
Sam Houston State University  
Team: Actual Intelligence  
Team Members: Gage Allen, Erik Barbieri, Brady Beeson, Hudson Boles, Elisa Garcia, William Henderson, Lane O'Neill, Trinity Pedersen, Kahner Rodriguez, Lía Tobías  
Instructor: Professor Rob Greenberg  
Date: October 6, 2026

# Executive Summary

The Mini-SIEM is a small security monitoring system for a small organization, lab, or class demonstration. It will collect security events from several types of logs, keep the important information from those events, run a set of understandable detection rules, and show the results to logged-in users. The goal is to include the main workflow of a real Security Information and Event Management system without trying to match the size or number of features in a commercial SIEM.

The required inputs include identity and access activity, multi-factor authentication activity, Windows and Linux server events, firewall or web-gateway activity, DNS requests, and employee or account status information. These sources give the system enough different types of data to show useful security analysis without needing access to a real company's systems. The system shall make accepted records searchable, create alerts from defined rules, let users group related alerts and events into incidents, and keep an audit trail of important user and administrator actions.

The required project is limited on purpose. Direct vendor connectors, machine-learning models, automatic account lockout, automatic firewall changes, large distributed processing, and enterprise high availability are not required. The project instead focuses on features that can be built and tested during the semester: handling events in a consistent way, finding useful security problems, supporting multiple logged-in users, protecting network traffic, saving records, backing up and restoring data, producing reports, and passing repeatable acceptance tests.

## Main Requirements at a Glance

| **Area**       | **Required behavior**                                                                                  | **Practical limit**                                                                                                 |
|----------------|--------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------|
| Security data  | IAM/MFA, Windows/Linux server, firewall/SWG, DNS, and employee/account-status inputs.                  | Exported, generated, or sanitized records are enough. Direct live vendor connectors are not required.               |
| User workflow  | Logged-in dashboard, event search, alert review, incident tracking, audit review, and reports/exports. | Monitoring and investigation are required. Automatic blocking or remediation is not.                                |
| Analysis       | Simple threshold and correlation rules that show the reason and severity.                              | Machine learning and model training are not required.                                                               |
| Data integrity | Saved records, controlled updates, audit records, backup/restore, and multiple users at the same time. | Correct multi-user behavior is required, but the spec does not require a specific threading or locking method.      |
| Security       | Role-based access and protected network communication.                                                 | The exact encryption library, protocol setup, and key handling are design choices.                                  |
| Acceptance     | Repeatable tests with known data, expected alerts, response limits, and backup/restore checks.         | Enterprise load, geographic distribution, and production service-level guarantees are outside the semester project. |

Acceptance should answer four questions: Did the system accept the required data? Could users search it? Did the rules create the expected alerts and show why? Could multiple authorized users work at the same time without losing or corrupting saved data? Section 11 lists the detailed checks.

# Requirement Wording and Specification Boundary

In this document, "shall" means a required item. "Should" means a wanted feature that can be delayed if time or feasibility becomes a problem. "May" means optional. Items marked \[Desired\] are not part of the minimum acceptance baseline unless the team intentionally changes them to required before design begins. Requirement IDs are included so later design work, code, tests, and the final demonstration can be matched back to this document.

This document lists the required inputs, outputs, user functions, detection rules, saved information, multi-user behavior, backup and recovery behavior, security limits, performance limits, and acceptance checks. The diagrams in this document are specification-level planning drawings. They show the system context, user roles and major actions, and high-level information flow. They are not implementation designs or coded screens.

# Table of Contents

- [1. Introduction](#1-introduction)
- [2. Product Scope and Operating Context](#2-product-scope-and-operating-context)
- [3. Users and Major Usage Scenarios](#3-users-and-major-usage-scenarios)
- [4. Functional Requirements](#4-functional-requirements)
- [5. Input Requirements](#5-input-requirements)
- [6. Output and Reporting Requirements](#6-output-and-reporting-requirements)
- [7. Detection, Correlation, and Prioritization Rules](#7-detection-correlation-and-prioritization-rules)
- [8. Persistent Information, Concurrency, and Recovery](#8-persistent-information-concurrency-and-recovery)
- [9. Security and Privacy Requirements](#9-security-and-privacy-requirements)
- [10. Performance and Other Processing Constraints](#10-performance-and-other-processing-constraints)
- [11. Customer Acceptance Criteria](#11-customer-acceptance-criteria)
- [12. Scope Boundaries and Deferred Capabilities](#12-scope-boundaries-and-deferred-capabilities)
- [Appendix A. Requirements Traceability Summary](#appendix-a-requirements-traceability-summary)

# 1. Introduction

## 1.1 Purpose

This document lists the user requirements for a small Security Information and Event Management system called the Mini-SIEM. The Mini-SIEM shall accept security records from several common types of sources, keep the important information from those records, apply simple security rules, and show the results to an authenticated user. It is not meant to replace a commercial SIEM. It is meant to show the main things a SIEM does: collect logs, put important fields into a consistent format, search events, find suspicious patterns, create alerts, group related activity, and let a user investigate the results.

The document is written from the user's point of view. It says what the finished Mini-SIEM needs to do and what information it needs to show. It does not decide the programming language, database product, class structure, thread model, internal storage format, or exact interface technology. Those choices belong in the later design document. Keeping those choices out of this document also makes it possible for more than one design to satisfy the same requirements.

## 1.2 Problem Statement

Security information is usually spread across several systems. Login services record successful and failed logins. MFA services record prompts, approvals, and denials. Servers record operating-system and security activity. Firewalls and web gateways record allowed and blocked traffic. DNS logs show what domain names systems try to reach. Employee or account information can show whether an account belongs to an active employee or to someone who should no longer have access. Each log can be useful by itself, but checking all of them separately makes it harder to notice activity that happens across more than one system.

The Mini-SIEM shall reduce this problem by giving the user one place to review accepted events and the alerts created from them. It shall show simple relationships between events without making the user read large log files one line at a time. It shall also keep enough information to show why an alert was created. The result should look and act like a small SIEM workflow while still being reasonable to build and test in one semester.

## 1.3 Objectives

- Show selected identity, endpoint, network, DNS, and employee/account information in one system.

- Turn raw or exported log records into searchable events with the important fields in a consistent format.

- Use a defined set of rules to find suspicious login, privilege, network, DNS, and account-status activity.

- Show alerts and let users group related alerts and events into incidents.

- Support multiple logged-in users, saved records, audit records, backup and recovery, and protected network communication.

- Keep the project at Mini-SIEM size. It should show real SIEM ideas without requiring enterprise-scale integrations or automatic response.

# 2. Product Scope and Operating Context

## 2.1 Intended Environment

The Mini-SIEM is intended for a small monitored environment, not a large enterprise security operations center. A normal class demonstration may represent dozens of users and hosts even when the data is generated. The system shall support records from critical servers, user identities, firewall or web-gateway activity, DNS activity, and an employee/account-status lookup. The team shall be able to demonstrate the product with generated or sanitized data, so a real corporate identity provider, firewall, or production network is not required.

For this project, the important requirement is that the system can accept example data from every selected source type. Direct live connectors to products such as Entra ID, Okta, or a commercial firewall are not required. Exported logs, generated test data, or another accepted input method can represent the real source as long as the data contains the fields required in Section 5. This keeps the project focused on SIEM behavior instead of spending most of the semester connecting to outside vendor systems or APIs.

## 2.2 In-Scope Security Information

- Identity and access activity, including successful and failed sign-ins, account creation, password resets, and privilege changes.

- Multi-factor authentication activity, including prompts, approvals, denials, repeated denials, and use of bypass or recovery methods when the source provides them.

- Critical server operating-system activity from Windows and Linux sources, including security-relevant system, authentication, and administrative events.

- Firewall or secure web gateway activity, especially denied traffic, unusual outbound destination ports, and URL-filtering blocks.

- DNS request activity sufficient to review queried domains and detect high-volume or repetitive patterns that can indicate command-and-control or tunneling behavior.

- Employee or account context showing whether a person is active, terminated, or otherwise not expected to use the monitored environment.

**Figure 1. System Context Diagram**

![Figure 1. System Context Diagram](assets/user-requirements/figure-1.png)
## 2.3 Product Boundary

The Mini-SIEM shall watch, organize, and report security information. It is not required to automatically change another system. For example, it can report repeated failed logins or a possible scan, but it does not need to lock an account, block an IP address, change a firewall rule, or stop a process. The project is focused on monitoring and investigation instead of automatic response.

The system shall also avoid collecting personnel information that is not needed for security analysis. The employee/account context only needs information such as account ID, department, active or terminated status, and the date that status became effective. The Mini-SIEM does not need payroll data, Social Security numbers, home addresses, medical information, or other unrelated employee data.

# 3. Users and Major Usage Scenarios

## 3.1 User Classes

USR-01 - Security Analyst. An analyst shall be able to sign in, view the dashboard, search events, review alerts, create or update incidents, change incident status, and add investigation notes. This is the main everyday user of the system.

USR-02 - System Administrator. An administrator shall be able to do the analyst functions and shall also be able to manage application users, source definitions, employee/account context, rule settings, data retention actions, and backup or recovery operations. Administrative actions shall be recorded in the audit trail.

USR-03 - Read-Only Reviewer. The system should support a read-only user who can view dashboards, alerts, incidents, and reports but cannot change investigation or administrator records. This can be useful for an instructor, manager, auditor, or person watching a demonstration. \[Desired\]

## 3.2 Major Usage Scenarios

A normal analyst session starts with signing in and checking the dashboard. The analyst reviews new or high-severity alerts, opens an alert to see the events that caused it, searches for related activity, and then either dismisses the alert with a reason or links it to an incident. An incident can have an owner, a status, and investigation notes. The user should be able to go from the dashboard to the supporting events without opening separate log files by hand.

A normal administrator session can include adding or changing a monitored source, importing account context, managing application users, reviewing the audit trail, and creating a backup. The administrator may also change simple rule values that are marked configurable. The system does not need to make every detection rule editable. Common values such as event counts, time windows, and approved lists are enough.

The system shall also support more than one user at the same time. For example, one analyst may review an incident while another searches events and an administrator changes an account-context record. The system shall keep the saved data consistent and shall not quietly lose one user's accepted change because another user was active at the same time. How the system prevents that problem will be decided in the design document.

Figure 2 summarizes the user permissions by grouping common actions, actions shared by the Security Analyst and System Administrator, and administrator-only actions. The Read-Only Reviewer remains an optional user type as described in USR-03.

**Figure 2. User Roles and Major Actions Diagram**

![Figure 2. User Roles and Major Actions Diagram](assets/user-requirements/figure-2.jpg)

| Explains actions that each type of user can take |
|--------------------------------------------------|

# 4. Functional Requirements

## 4.1 Authentication and Session Functions

FR-01 - User Authentication. The system shall require a user to sign in with a valid account before security events, alerts, incidents, employee context, administrative settings, or reports can be viewed. Failed authentication shall not reveal whether a username exists.

FR-02 - Role Enforcement. The system shall limit functions based on the user class defined in Section 3. A user shall not gain an administrative capability just by knowing where that function is located.

FR-03 - Session Handling. The system shall identify the logged-in user for each change that is written to an incident, rule setting, account-context record, user account, or administrative configuration. A session shall end when the user signs out and should expire after a reasonable period of inactivity. \[Desired\]

## 4.2 Security Event Intake and Normalization

FR-04 - Event Intake. The system shall accept security-event records from every in-scope source type listed in Section 2. An accepted event may arrive individually or as part of a batch. The same product demonstration does not have to use the same delivery method for every source type.

FR-05 - Input Validation. The system shall check whether an incoming record contains the minimum information required for its source type. A record that cannot be interpreted shall be rejected or set aside as invalid rather than silently treated as a valid event. The user shall be able to determine why a rejected record was not accepted.

FR-06 - Consistent Event Fields. The system shall show common fields in a consistent way even when the original source uses different wording. At minimum, the user shall be able to identify the event time, source type, event type, outcome or action, and the most relevant user, host, address, or domain associated with the event when those values exist in the source data.

FR-07 - Duplicate Handling. The system shall avoid creating repeated alerts solely because the exact same event record was accidentally submitted more than once. The specification does not require perfect duplicate detection across unrelated sources; it requires reasonable handling of repeated copies of the same accepted record.

FR-08 - Source Identification. Each accepted event shall include a source name or source ID so the analyst can tell, for example, one firewall or server from another. The user shall be able to filter events by source.

## 4.3 Event Search and Investigation

FR-09 - Event Search. An analyst shall be able to search accepted events by a time range and at least one additional property such as event category, user/account, hostname, source address, destination address, domain, severity, or source. Multiple filters should be usable together.

FR-10 - Event Detail. A user shall be able to open a search result and review the important fields of the standardized event along with the original or source-specific details kept for investigation. The user shall be able to distinguish normalized values from raw source text when both are displayed.

FR-11 - Saved Investigation Context. An analyst should be able to save a useful search or attach selected events to an incident so that the same evidence can be reviewed later without repeating the entire investigation. \[Desired\]

## 4.4 Alert Generation and Review

FR-12 - Rule Checking. The system shall evaluate accepted events against the required detection policies in Section 7. Rules that require a time window shall consider related events within that window rather than evaluating every record in isolation.

FR-13 - Alert Creation. When a required rule condition is satisfied, the system shall create an alert that identifies the rule, alert time, severity, current status, and the event or event set that caused the alert. The user shall be able to understand the reason for the alert without reading source code.

FR-14 - Alert Queue. The system shall provide a view of alerts that can be ordered or filtered by severity, time, rule type, status, and relevant entity. New or unresolved high-severity alerts shall be visually distinguishable from closed or low-severity alerts.

FR-15 - Alert Status. An analyst shall be able to mark an alert with a disposition such as New, In Review, Escalated, Resolved, or Dismissed. Dismissal shall require a short reason or note so that an alert is not removed from consideration without an audit trail.

FR-16 - Alert Evidence. An alert shall keep a link to the event or events that caused it. If a rule uses a count or time window, the alert detail shall show the count, time period, or other value that caused the threshold to be met.

## 4.5 Incident Management

FR-17 - Incident Creation. An analyst shall be able to create an incident from one or more alerts. An incident shall have a unique identifier, short title, description, severity, status, owner or assignee, creation time, and last-update time.

FR-18 - Incident Relationships. An incident shall be able to contain or link to more than one alert. An alert shall show whether it is unassigned or linked to an incident. From the incident view, the user shall be able to reach the related alerts and events.

FR-19 - Incident Notes. Authorized users shall be able to add investigation notes to an incident. Each note shall identify its author and time. Existing historical notes shall not be silently replaced by a later note from another user.

FR-20 - Incident Status. An analyst shall be able to move an incident through a small set of understandable states such as Open, Investigating, Contained/Monitored, and Closed. Closing an incident shall require a resolution summary.

FR-21 - Cross-Source Grouping. The system shall allow alerts from different source categories to be grouped into the same incident when the analyst determines they are related. Automatic grouping may be provided, but manual grouping is sufficient for acceptance unless a rule in Section 7 explicitly requires cross-source correlation.

## 4.6 Dashboard and Trend Functions

FR-22 - Main Dashboard. After authentication, an analyst shall be able to reach a dashboard that summarizes the security information currently stored by the system. The dashboard shall include counts of open alerts by severity, recent high-severity alerts, incident status counts, and at least one time-based event or alert trend.

FR-23 - Time-Range Selection. Dashboard and reporting views shall support more than one reporting period. At minimum, the user shall be able to compare recent activity using a short period such as the last hour or day and a longer period such as the last seven or thirty days when enough data exists.

FR-24 - Drill Down. Summary values on the dashboard should lead the user to the underlying alerts or events when practical. For example, a count of High alerts should allow the user to reach the set of High alerts represented by that count. \[Desired\]

FR-25 - Data Freshness. The dashboard shall make it clear when its information was last refreshed. Automatic live refresh is desirable, but a manual refresh action is acceptable for this project if the user is not misled into believing stale information is current.

## 4.7 Administration and Audit Functions

FR-26 - Application User Management. An administrator shall be able to create, update, deactivate and, when needed, delete application user records. Deactivation shall immediately prevent new authenticated use by that account while preserving historical audit references to the user.

FR-27 - Context Management. An administrator shall be able to insert, update, and remove or deactivate employee/account context records. The system shall prevent a bad context change from breaking the historical relationship between existing security events and the identity that was known at the time of processing.

FR-28 - Rule Setting Management. An administrator shall be able to view the required detection rules and change selected user-facing thresholds or approved lists identified in Section 7. A change shall not rewrite the meaning of alerts that were already created.

FR-29 - Audit Trail. The system shall create an audit record for successful and failed application sign-ins, application user changes, context changes, rule-setting changes, incident status changes, alert dispositions, backup/restore operations, and retention deletions. The audit trail shall be viewable by an administrator and shall identify the acting user when applicable.

FR-30 - Export. A user shall be able to export selected search results, alert data, incident summaries, or reports in at least one common file or printable format. The export shall only include information the user is allowed to view.

FR-31 - High-Severity Notification. The system should be able to send an external notification, such as an email, when a High or Critical alert is created. Failure of the notification method shall not cause the alert itself to be lost. \[Desired\]

# 5. Input Requirements

This section lists the minimum information needed from each input type. It does not define internal record layouts or database fields. A source can contain more information than the fields shown here, and the system may keep extra fields when they are useful. The minimum fields are here so the required rules can be tested without depending on the exact wording or format of one vendor's logs.

## 5.1 Identity and MFA Inputs

| **Input concept** | **Minimum meaning needed**                                                                              | **Examples of accepted values**    |
|-------------------|---------------------------------------------------------------------------------------------------------|------------------------------------|
| Event time        | When the authentication or account action occurred.                                                     | 2026-10-05 11:42:19                |
| Identity          | Account or user affected by the event.                                                                  | jsmith, service-backup             |
| Action/type       | Login success/failure, account creation, reset, privilege change, MFA prompt, approval, denial, bypass. | failed login; MFA denial           |
| Origin/context    | Source IP, device, host, or location information when the source supplies it.                           | 10.20.4.18; WS-17                  |
| Result/details    | Outcome and enough source detail to distinguish important cases.                                        | success, failure, denied, approved |

## 5.2 Critical Server Endpoint Inputs

| **Input concept**      | **Minimum meaning needed**                                                                 | **Examples of accepted values**     |
|------------------------|--------------------------------------------------------------------------------------------|-------------------------------------|
| Event time             | When the server event occurred.                                                            | timestamp from Windows or Linux log |
| Host                   | Server or monitored asset producing the event.                                             | DC-01; WEB-LNX-02                   |
| Event category         | Authentication, security, system, PowerShell/administrative, service, or similar category. | security; authentication            |
| User/process context   | Relevant user, process, service, or executable when available.                             | administrator; powershell           |
| Event identity/details | Event identifier or message sufficient to interpret the source record.                     | event ID; syslog message            |

## 5.3 Network, Web Gateway, and DNS Inputs

| **Input concept** | **Minimum meaning needed**                                                   | **Examples of accepted values** |
|-------------------|------------------------------------------------------------------------------|---------------------------------|
| Event time        | When the connection, block, or DNS request occurred.                         | timestamp                       |
| Source            | Source host or address.                                                      | 10.20.4.18                      |
| Destination       | Destination address, port, domain, or URL as appropriate.                    | 203.0.113.50:4444; example.test |
| Action            | Allowed, denied, blocked, resolved, failed, or equivalent source outcome.    | deny; URL block                 |
| Protocol/type     | Transport protocol, DNS query type, or other source category when available. | TCP; UDP; A; AAAA               |

## 5.4 HR/Account Context Inputs

| **Input concept**        | **Minimum meaning needed**                                                                             | **Examples of accepted values** |
|--------------------------|--------------------------------------------------------------------------------------------------------|---------------------------------|
| Identity key             | Value that can be matched to an account in security events.                                            | jsmith                          |
| Employment/access status | Whether the person/account is active, terminated, disabled, or otherwise not expected to authenticate. | active; terminated              |
| Department or group      | Organizational context useful for investigation.                                                       | Finance; IT                     |
| Effective date           | Date on which the status became effective when relevant.                                               | termination effective date      |
| Privilege indicator      | Whether the account is expected to have elevated access when such context is available.                | standard; privileged            |

## 5.5 Input Quality and Test Data

IN-01 - Time Interpretation. Incoming event times shall be handled consistently enough that events from different sources can be compared in a common investigation window. If the source time is missing or invalid, the system shall not make up an exact original event time without marking that the value was substituted or unavailable.

IN-02 - Sanitized Demonstration Data. The product shall be testable with synthetic or sanitized data. Test data shall include both normal and suspicious cases for every required rule so acceptance does not require private production logs.

IN-03 - Partial Data. A record may be accepted when an optional field is absent, but missing information shall not be filled with a misleading value. If a rule requires a field that is not present, the event may remain searchable without triggering that particular rule.

# 6. Output and Reporting Requirements

The outputs shall be understandable to a user who did not write the detection rules. The system may use tables, charts, summary boxes, detail views, exported files, or printable reports. The exact screen layout is not being designed here. The information listed below simply needs to be available somewhere in the user-facing system.

OUT-01 - Alert Output. Each alert shall show a unique identifier, creation time, severity, rule name, current status, primary user/host/address/domain when applicable, and a short explanation of why the alert was created.

OUT-02 - Incident Output. Each incident shall show its identifier, title, description, severity, status, owner, creation and update times, linked alerts, resolution summary when closed, and investigation notes with authors and times.

OUT-03 - Event Search Output. Search results shall show enough columns to tell events apart before opening them individually. At minimum this shall include time, source/category, event type, relevant entity, and action or outcome. The detailed view shall show additional source information.

OUT-04 - Trend Output. The system shall provide a summary over time of at least event volume and alert volume. The user shall be able to view the summary by more than one time period, and at least one summary shall be broken down by severity or event category.

OUT-05 - Administrative Audit Output. An administrator shall be able to review auditable application actions by time, user, action type, and affected item when applicable.

OUT-06 - Acceptance/Demonstration Report. The team should be able to produce a compact report or export showing the number of processed events, alerts by severity, incidents by status, and major rule detections for a selected demonstration period. \[Desired\]

# 7. Detection, Correlation, and Prioritization Rules

The project does not require machine learning. It shall use simple threshold and correlation rules that the team can explain and test. If a threshold is marked configurable, an administrator should be able to change that value without changing the program code. The later design can choose how the rules are evaluated as long as the results match these requirements.

## 7.1 Required Detection Policies

DET-01 - Repeated Failed Authentication. Generate at least a Medium alert when the same account has five or more failed authentication events within ten minutes. The rule may also consider repeated failures from the same source address. The alert shall show the observed count and time window. The count threshold and time window should be administrator-configurable.

DET-02 - MFA Fatigue Pattern. Generate at least a Medium alert when the same account records three or more MFA denials within five minutes. Raise the result to High when an approval for the same account occurs within five minutes after the denial burst, because this may indicate a user eventually accepted an unwanted prompt. The count and window should be configurable.

DET-03 - Inactive or Terminated Account Activity. Generate a High alert for any authentication attempt associated with an account whose current context says the account or employee is terminated or inactive. A successful authentication for such an account shall be Critical. The alert shall show the relevant account status so the analyst can understand the context that changed the severity.

DET-04 - Privilege Change. Generate a High alert for an event that represents privilege escalation, privileged-group membership change, or another selected elevation action. If the affected account is already identified as a privileged account, the alert may include that context but the event shall still remain visible.

DET-05 - External Scan Pattern. Generate at least a Medium alert when one external source produces ten or more denied connection attempts to at least five distinct destination ports on the same protected host within five minutes. The alert shall show the source, target, number of attempts, and number of distinct ports. The thresholds should be configurable.

DET-06 - Unapproved or Rare Outbound Port. Generate at least a Medium alert when a monitored internal source makes an outbound connection using a destination port that is not on the customer's approved/common port list. The approved list shall be viewable and changeable by an administrator. This rule is intentionally list-based rather than dependent on a large statistical training period.

DET-07 - DNS Tunneling Indicator. Generate at least a Medium alert when a single source requests twenty-five or more distinct subdomains under the same base domain within ten minutes. The system may also raise severity when query names are unusually long, but the distinct-subdomain rule is sufficient for acceptance. The count and time window should be configurable.

DET-08 - Volume Trend Anomaly. Provide at least one simple trend anomaly rule. One acceptable default is to flag a source or category when its current period count is at least twice the average of the previous six similar periods and the current count is at least ten. The alert or trend marker shall show the current count and the earlier average. Another simple trend rule may be used if it is written into this specification before implementation begins.

## 7.2 Correlation and Incident Support

COR-01 - Related Alert Correlation. The system shall allow an analyst to find alerts sharing an account, host, address, or domain within a selected time range. This relationship may be shown by a related-alert list or by search filters; it does not require a graph database or automated inference.

COR-02 - Cross-Source Escalation. If an inactive or terminated account has a successful login and another High alert involving the same account or known host occurs within fifteen minutes, the system should show the activity as possible Critical activity or clearly recommend that the analyst escalate it to an incident. \[Desired\]

## 7.3 Severity Prioritization

Alerts shall use four visible severity levels: Low, Medium, High, and Critical. Normal informational events can stay as events without becoming alerts. A detection rule may directly set the minimum severity. The system should also be able to raise severity for simple context, such as a privileged account or a critical server.

PRI-01 - Context Severity Changes. If an event or alert involves an account explicitly marked privileged, the system should increase the alert one level unless it is already Critical. The same should be possible for a source explicitly marked as a critical monitored asset. If both modifiers apply, the alert shall remain capped at Critical. \[Desired\]

PRI-02 - Severity Explanation. The alert detail shall show whether severity came directly from the detection rule or was increased by context. The user shall not be required to infer the reason from a hidden score.

# 8. Persistent Information, Concurrency, and Recovery

## 8.1 Persistent Information

The system shall keep important information after a normal application restart. Saved information shall include application users and roles, monitored-source definitions, events, alerts, incidents, incident notes, employee/account context, configurable rule values, audit records, and the information needed for backup and restore. This specification does not choose the database product, number of tables, key type, or storage layout.

DATA-01 - Record Creation. Authorized users shall be able to create new saved records when a user function needs them, including application users, context entries, incidents, notes, and configuration values.

DATA-02 - Record Update. Authorized users shall be able to update appropriate values on records that are allowed to change, such as user role/status, employee context, incident ownership/status, resolution information, and configurable thresholds. Historical security events shall not be edited to make them say something different from the accepted source event.

DATA-03 - Record Deletion and Retention. Administrator functions shall support deletion or deactivation when needed. Old events, alerts, incidents, and audit records shall normally be removed through a clear retention or purge action instead of being deleted casually by an analyst. Removing a context or user record shall not make older audit information unreadable.

DATA-04 - Relationship Integrity. Links among events, alerts, incidents, notes, users, sources, and context shall stay consistent. If an old related item was removed by a retention action, the remaining record should make that clear instead of pointing to something that appears to still exist.

## 8.2 Concurrent Use

CON-01 - Concurrent Sessions. The system shall support at least five user sessions logged in at the same time during acceptance testing. These users may read data and make normal updates at the same time.

CON-02 - Event Input During Use. The system shall be able to accept or process event data while an authenticated user searches existing events or reviews alerts. Normal investigation shall not require the system to be taken offline for each batch of new events.

CON-03 - Conflicting Updates. If two users attempt to change the same incident or administrative record at nearly the same time, the system shall avoid quietly losing an accepted update. The user may be notified of a conflict, asked to reload, or shown the resulting current value. The specific concurrency method belongs to design.

Figure 3 gives a high-level view of the logical information flow. Accepted events can remain available for normal search and reporting, while events or groups of events that meet detection conditions can produce alerts that are shown through the dashboard and other outputs.

Figure 3. Logical Information Flow Diagram

![Figure 3. Logical Information Flow Diagram](assets/user-requirements/figure-3.png)
## 8.3 Backup and Recovery

REC-01 - Full Backup. An administrator shall be able to create a backup of the saved information needed to restore normal operation. The backup shall include enough information to restore user accounts, settings, context, rules, events, alerts, incidents, notes, and audit history that existed at the backup point.

REC-02 - Restore. An administrator shall be able to restore a valid backup and get back a consistent set of records. The restore test may use the controlled acceptance data set instead of production-scale data.

REC-03 - Failure Visibility. If an import, backup, restore, or retention operation fails, the product shall report the failure clearly. The system shall not claim completion while leaving the user unable to tell whether records were only partially processed.

# 9. Security and Privacy Requirements

A SIEM contains security information that can also be sensitive. Usernames, internal IP addresses, server names, security failures, and employee status could help an attacker if they were exposed. The Mini-SIEM therefore needs basic security controls even though it is a class project. The requirements below say what must be protected without choosing the exact security library or network technology.

SEC-01 - Protected Network Communication. Credentials and security data transmitted between separate parts of the deployed product shall be protected against basic network eavesdropping. Plaintext transmission of application passwords or session credentials is not acceptable.

SEC-02 - Credential Protection. The system shall not store application user passwords as readable plain text. Passwords shall be stored using a security method that is appropriate for a multi-user application.

SEC-03 - Least Privilege by Role. Analyst and administrator capabilities shall remain separated as described in Section 3. If the optional read-only role is implemented, its capabilities shall also remain read-only. Administrative functions shall require administrative authorization rather than relying only on a hidden menu item.

SEC-04 - Sensitive Context Minimization. The HR/account context function shall store only information useful to security analysis. Unneeded employee details shall not be required for the system to operate.

SEC-05 - Audit Protection. Normal analyst users shall not be able to edit or erase individual audit entries. An administrator may remove old audit data through a retention action, but normal users shall not be able to rewrite the audit history.

SEC-06 - Safe Display. Raw log text shall be treated as untrusted data. Displaying a log message shall not cause the product to execute commands or interpret source text as an administrative instruction.

# 10. Performance and Other Processing Constraints

The Mini-SIEM is not expected to process data at the speed of an enterprise SIEM. The limits below are set at a size that should still be meaningful for a senior project and should be possible to test on the team's demonstration computer. The team shall record what hardware and data set were used for the final performance tests.

PERF-01 - Stored Data Set. The system shall remain usable with at least 100,000 accepted security events, 2,000 alerts, and 100 incidents stored in the system. Generated records may be used to reach this amount.

PERF-02 - Batch Processing. The system shall be able to accept and process a batch of 10,000 example event records within five minutes on the team's acceptance setup. The required detection rules in Section 7 shall be applied before the batch is considered finished.

PERF-03 - Interactive Search. A filtered search over the acceptance data set shall return its first useful results within five seconds for common filters such as time range plus account, host, source, or severity.

PERF-04 - Dashboard Response. The main dashboard shall become usable within five seconds after authentication when the acceptance data set is already loaded. A refresh of normal summary values should complete within five seconds under the same conditions.

PERF-05 - Concurrent Users. Five logged-in user sessions shall be able to perform a mix of dashboard viewing, search, alert review, and incident updates without corrupting data or causing an unhandled application failure.

PERF-06 - Demonstration Stability. The system shall run for at least sixty continuous minutes during a controlled demonstration without an unhandled crash that loses saved data.

PERF-07 - Retention Control. An administrator shall be able to remove events older than a selected date or remove a selected range of test data. The system is not required to keep unlimited history.

# 11. Customer Acceptance Criteria

The system will be accepted when the required items can be shown with a controlled test data set and the results can be repeated. The final test does not need a live company network. Known input cases shall be used so the team can compare the expected results with the actual results. Desired features are useful, but they do not automatically fail the project if the team documents that they were delayed because of time.

| ID / Area | Acceptance condition | Evidence expected |
| --- | --- | --- |
| AC-01 / Authentication and roles | A non-authenticated user cannot view SIEM data. Analyst and administrator accounts can authenticate. An analyst cannot perform at least one administrator-only action. | Final demonstration plus a short test record or exported result. |
| AC-02 / All source categories | The test set includes IAM, MFA, Windows/Linux server, firewall/web-gateway, DNS, and HR/account-context records, and each category can be found through the system after processing. | Final demonstration plus a short test record or exported result. |
| AC-03 / Detection correctness | Known test sequences trigger DET-01 through DET-08 at the expected minimum severity. A normal test sequence for each rule does not trigger the same rule when its threshold is not met. | Final demonstration plus a short test record or exported result. |
| AC-04 / Investigation workflow | A user can open an alert, view its evidence, search for related events, create an incident, attach or associate alerts, add a note, assign a status, and close the incident with a resolution summary. | Final demonstration plus a short test record or exported result. |
| AC-05 / Context-aware detection | Activity for a terminated/inactive account is identified using the supplied context data and is more severe when the authentication succeeds. | Final demonstration plus a short test record or exported result. |
| AC-06 / Trend and reporting | The dashboard or report shows event/alert activity over more than one reporting period and provides a readable alert/incident summary. | Final demonstration plus a short test record or exported result. |
| AC-07 / Persistent CRUD behavior | An administrator can create, change, and remove or deactivate appropriate application/context records, and the changes persist across a normal restart. | Final demonstration plus a short test record or exported result. |
| AC-08 / Concurrent use | Five sessions can stay logged in while users perform the activities in PERF-05. A controlled update conflict does not quietly throw away an accepted change. | Final demonstration plus a short test record or exported result. |
| AC-09 / Security | Networked use protects credentials and security data in transit, saved application passwords are not readable plain text, and role checks block unauthorized administrator actions. | Final demonstration plus a short test record or exported result. |
| AC-10 / Audit | The acceptance run creates audit entries for authentication and selected administrative/investigation changes, and an administrator can review them. | Final demonstration plus a short test record or exported result. |
| AC-11 / Backup and restore | A backup is created, data is changed after the backup, and the backup can be restored to recover the expected earlier state without broken alert/incident relationships. | Final demonstration plus a short test record or exported result. |
| AC-12 / Performance | The product satisfies PERF-01 through PERF-07 in the documented acceptance environment. | Final demonstration plus a short test record or exported result. |

## 11.1 Acceptance Data Set

The acceptance data set shall contain both normal and suspicious events. It shall include the event sequences needed to trigger every required rule, some events just below each threshold, at least one inactive or terminated account, at least one privileged account, at least one critical asset if that optional severity feature is kept, and enough normal activity for the dashboard and trend views to have useful data. The team shall write down the expected alerts and severities before the final demonstration so the result can be checked instead of judged only by how the dashboard looks.

Acceptance shall also include a small backup and restore test. The team shall create a backup, make an easy-to-see saved change, and then restore the backup. The restored system should match the earlier backup point. This is more realistic for a semester project than trying to prove a failure rate over several months.

# 12. Scope Boundaries and Deferred Capabilities

The following items are outside the required project unless the team finishes the required work early. These are normal features that a larger commercial SIEM might have, but they are not needed for this semester project.

- Direct production integration with Active Directory, Entra ID, Okta, commercial MFA services, commercial firewalls, or cloud-provider APIs. Representative exported or generated records are sufficient.

- Endpoint agents, kernel drivers, packet capture, malware scanning, vulnerability scanning, or full EDR behavior.

- Machine-learning models, large-scale behavioral baselining, threat-intelligence subscriptions, or automated reputation feeds.

- Automatic blocking, account disabling, quarantine, firewall modification, process termination, or other active response actions.

- Enterprise clustering, geographic redundancy, millions of events per second, long-term archival at commercial scale, or formal 24x7 service-level guarantees.

- A mobile application, complex chat system, video collaboration, or a general-purpose case-management platform. Investigation notes are sufficient for this project.

- A requirement to reproduce the visual appearance or private rule logic of any commercial SIEM product.

These features can be added later if the required system is already working. Optional features should not delay the required workflow or acceptance tests.

# Appendix A. Requirements Traceability Summary

This table helps the team match requirements to later design items and test cases. It is only a summary. The full requirement text in the earlier sections is still the main source.

| **Requirement area**   | **Requirement IDs**              | **What to test**                                                               |
|------------------------|----------------------------------|--------------------------------------------------------------------------------|
| Users and access       | USR-01 to USR-03; FR-01 to FR-03 | Authentication, role checks, session behavior                                  |
| Event intake           | FR-04 to FR-08; IN-01 to IN-03   | All in-scope sources accepted and understandable                               |
| Search/investigation   | FR-09 to FR-11                   | Filter, detail, related evidence                                               |
| Alerts                 | FR-12 to FR-16; DET-01 to DET-08 | Rule evaluation, alert queue, evidence and disposition                         |
| Incidents              | FR-17 to FR-21; COR-01 to COR-02 | Group alerts, notes, ownership, status                                         |
| Dashboard/reports      | FR-22 to FR-25; OUT-01 to OUT-06 | Operational summary, trends, drill-down/export                                 |
| Administration/audit   | FR-26 to FR-31                   | Users, context, rule settings, audit, optional notification                    |
| Persistent information | DATA-01 to DATA-04               | Create/update/delete or deactivate records while keeping relationships correct |
| Concurrency            | CON-01 to CON-03                 | Multiple users, event input during use, conflicting updates                    |
| Recovery               | REC-01 to REC-03                 | Backup, restore, visible failure handling                                      |
| Security/privacy       | SEC-01 to SEC-06                 | Protected communications, passwords, role limits, minimal employee data        |
| Performance            | PERF-01 to PERF-07               | Useful prototype data volume and response time                                 |
| Acceptance             | AC-01 to AC-12                   | Repeatable final demonstration and test evidence                               |

<span class="mark">Maximum scope we will do, anything not highlighted is effectively killed</span>

1\. Identity & Access Management (IAM)

*To track who is logging in, from where, and whether they have the right privileges.*

- <span class="mark">**Active Directory / Entra ID / Okta Logs:** Successful/failed logins, account creations, privilege escalations, and password resets.</span>

- **VPN & SASE Logs:** User remote access connections, session lengths, and source IP addresses.

- <span class="mark">**MFA Logs:** Multi-factor authentication prompts, push-notification fatigue signs (repeated denials), and bypass code usage.</span>

2\. Endpoint Telemetry (Beyond Basic OS Logs)

- **EDR / XDR Alerts & Telemetry:** Process executions, registry modifications, memory injections, and high-fidelity endpoint alerts.

- <span class="mark">**Critical Server OS Logs:** Windows Event Logs (e.g., Security, System, PowerShell operational logs) and Linux Syslog (/var/log/secure) from Tier 1 assets.</span>

3\. Network & Cloud Edge

*To spot lateral movement, data exfiltration, and external scanning.*

- <span class="mark">**Firewall & Web Gateway (SWG) Logs:** Denied traffic patterns, outbound connections to rare ports, and URL filtering blocks.</span>

- **Cloud Infrastructure Audit Logs:** AWS CloudTrail, Azure Activity Logs, or Google Cloud Audit Logs to monitor infrastructure modifications (e.g., changing security groups, spinning up unauthorized VMs).

- <span class="mark">**DNS Logs:** Requests to external domains to capture potential Command and Control (C2) communications and DNS tunneling.</span>

4\. Application & SaaS Layers

*To protect your business logic and corporate data assets.*

- **SaaS Audit Logs:** Google Workspace or Microsoft 365 logs tracking document sharing configurations, mailbox delegation changes, and admin actions.

- **Internal Core Applications:** Audit logs from major CRM or ERP databases to flag suspicious data exports or mass downloads.

5\. Contextual Enrichment Inputs

*Raw logs alone cause false positives. A medium-level SIEM feeds in contextual data to enable smart correlation rules.*

- **Threat Intelligence Feeds (TIP):** Indicators of Compromise (IOCs) like known malicious IPs, malicious URLs, and file hashes to automatically flag matches.

- **Asset Management Discovery (CMDB):** Vulnerability scan data and asset criticality tiers. This allows the SIEM to prioritize an alert if it involves an unpatched, high-value financial server versus an isolated test machine.

- <span class="mark">**HR Context / Lookups:** A list of active employees, departments, and termination lists to catch insider threats or anomalous behavior from deactivated accounts.</span>
