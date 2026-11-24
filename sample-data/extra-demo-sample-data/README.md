# Mini-SIEM extra demo sample data

This directory contains more sample data for our demo tomorrow!
The records use the same field conventions as sample-data/events/ and sample-data/detections/

## Files

| File | Import type | Source category | Rows |
| --- | --- | --- | ---: |
| `00_account_context.csv` | Account context CSV | N/A | 5 |
| `01_iam.jsonl` | Event JSONL | IAM | 27 |
| `02_mfa.jsonl` | Event JSONL | MFA | 6 |
| `03_windows.jsonl` | Event JSONL | WINDOWS | 3 |
| `04_firewall.jsonl` | Event JSONL | FIREWALL | 13 |
| `05_dns.jsonl` | Event JSONL | DNS | 26 |

Total: 75 event records, 5 account-context records, and 5 event upload files.
All event timestamps are from 2026-11-16 through 2026-11-23 so it plays well with the frontend display.

## Use with the frontend

1. Start PostgreSQL, Spring Boot and the React frontend using docs/first-time-setup.md.
2. Sign in at http://localhost:5173/ with a local administrator account.
3. Go to Administration > Admin Tools > Account Contexts, reveal the CSV import
   controls if needed, and import `00_account_context.csv` **first**.
4. Go to Administration > Admin Tools > Sources. Create/reuse enabled sources
   for these categories (the names can be anything):

   - Demo IAM: IAM
   - Demo MFA: MFA
   - Demo Windows: WINDOWS
   - Demo Firewall: FIREWALL
   - Demo DNS: DNS

5. Go to Administration > Import Logs. Select the source with the matching
   category, choose the appropriate JSONL file, and select Import Logs.
6. Upload in filename order, from `01_iam.jsonl` through `05_dns.jsonl`.
7. Explore the Dashboard, Events, Alerts, and Reports. You can create incidents
   from alerts manually to demonstrate investigation workflows.

For a clean event database, expect all 75 events to be accepted across the five
uploads. Exact alert counts vary with prior data and detection rule settings.
Re-uploading the same file to the same source should demonstrate deduplication.

## Scenarios represented

- DET-01: Five failed IAM logins for `ebarb` on Nov 19.
- DET-02: Three MFA denials followed by approval for `ltob` on Nov 18.
- DET-03: Successful login by terminated account `bbee` on Nov 22.
- DET-04: Privileged Windows group modification by `Ui_backup` on Nov 21.
- DET-05: Ten external firewall denies across five ports on Nov 21.
- DET-06: Allowed outbound connection to port 4444 on Nov 23.
- DET-07: Twenty-five distinct DNS subdomain queries on Nov 22.
- DET-08: Six-hour IAM baseline with an elevated event count on Nov 20.
