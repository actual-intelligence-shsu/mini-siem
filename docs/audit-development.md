# Audit trail development guide :3

This guide explains **the audit service William built**, how it fits into the Mini-SIEM, and the small integration changes made so it can be used by the existing backend. William built the original `AuditEntry`, `AuditRepository`, `AuditService`, and first integration test. The subsequent integration work corrected some mappings and attached the service to existing access and ingestion endpoints. Thank you, William!!

Please take this as a friendly development guide, not a claim that every planned page or module already exists (WORKING ON EM STILL I PROMISE). If something sounds confusing, ask William or Erik! We can straighten it out together, no mysterious homework required :3

## What is an audit trail?

Security **events** are things reported *by the systems Mini-SIEM monitors* (such as a failed Windows login). **Audit entries** record important actions *inside the Mini-SIEM application* (such as an administrator signing in, uploading data, or changing a rule).

Keeping these separate matters: investigators should be able to look back and understand **who did what, when, to what item, and whether it succeeded**. An audit record is historical evidence, so our database doesn't permit changing existing audit entries after they're written.

## What exists now

- William's `AuditService.logAction(...)` saves a record in PostgreSQL using Spring Data JPA.
- The table `audit_entry` was already created by Flyway V1. Flyway V3 adds indexes for reading audit history; V4 blocks **UPDATE** on existing audit records. No new migration is needed for this integration.
- Successful application login writes `LOGIN` / `SUCCESS`.
- Rejected credentials write `LOGIN` / `FAILURE`, even when the attempted username isn't a known user. **Passwords and password hashes are never included** in those audit entries.
- Successful logout writes `LOGOUT` / `SUCCESS`.
- Successful JSONL uploads write `IMPORT_EVENTS` / `SUCCESS`, with the import batch ID, accepted/rejected/duplicate counts, new alerts count, and detection status. This means the **upload and detection pass completed** with the new detection integration; see `docs/detection-development.md`. (In the earlier audit-only branch detection was still pending.)
- An administrator can read the saved entries through `GET /api/v1/admin/audit`, with paging and optional filters. Analysts cannot use this admin-only route.
- Audit writing uses a separate transaction (`REQUIRES_NEW`) so a later rollback of a business action doesn't automatically erase an audit entry that has already been recorded. Call it with an existing, committed user ID when available.

## What one audit row looks like

| Field | Simple meaning | Example |
| --- | --- | --- |
| `audit_id` | Automatic database ID | `42` |
| `actor_user_id` | Application user ID, **if we know it** | `3` or `null` |
| `actor_name_at_time` | Who the action was attributed to, *as named then* | `admin_user` |
| `action` | What was attempted | `LOGIN` |
| `target_type` / `target_id` | Which kind of thing was affected | `SESSION` / `login` |
| `occurred_at` | When it happened (timestamp with timezone) | `2026-11-12T19:00:00Z` |
| `outcome` | Result | `SUCCESS` or `FAILURE` |
| `details_json` | Optional extra information as a **JSON object** | `{"accepted":3}` |

An unknown username on a failed login has no trustworthy app-user ID, so `actor_user_id = null` is **correct**, not missing data. The attempted username is preserved in `actor_name_at_time` when available. The `app_user` table holds people who sign into Mini-SIEM; the separate `account` table represents identities *inside ingested security logs*. They aren't interchangeable.

## View the entries (admin only)

After logging in as an administrator (see `docs/access-development.md` for the CSRF and session-cookie flow), request:

```http
GET /api/v1/admin/audit?page=0&size=25
```

Optional exact-match filters: `actor`, `action`, `targetType`, `targetId`. Optional inclusive ISO-8601 timezone-aware filters: `from`, `to`. Example:

```http
GET /api/v1/admin/audit?actor=admin_user&action=LOGIN&size=10
```

The response is a paged JSON result with `content` (audit rows) plus pagination metadata. Maximum page size is 100. The `detailsJson` property is a string containing JSON, or `null`; a frontend can parse that string when rendering details. The route is **read-only**. There is intentionally no endpoint for editing or deleting an audit row.

If you request that URL without signing in, expect a 401 response. If you sign in as an analyst, expect 403. That's a permission check working, not a server bug.

## Calling William's service from future modules

For a future approved admin action, inject `AuditService` and call the same method after the action succeeds:

```java
// Example only: this isn't a currently implemented rule-edit endpoint.
auditService.logAction(userId, username, "RULE_SETTING_CHANGE", "RULE_SETTING",
        Long.toString(settingId), null, "SUCCESS", "{\"newThreshold\":5}");
```

For failed attempts, use `FAILURE`. Avoid including passwords, access tokens, credential hashes, or sensitive secrets in `detailsJson`. It must be either `null` or a valid JSON **object** (`{...}`), not a list, raw string, or malformed JSON. The database limits action/target fields to 100 characters.

**Big docs update:** user administration, account-context changes, incident status/notes, retention, login/logout, detection-rule changes and alert dispositions now write audit records; William's original audit-service work remains the foundation. The Admin backup API also audits its attempt when run in a supported host environment. Restore auditing and full containerized backup/restore administration still need separate verification :3

## Running the tests

From the repo root in Git Bash, with `.env` configured and local certificates already generated:

```bash

docker compose up -d db
set -a
source .env
set +a
(cd backend && ./mvnw clean test)
bash scripts/db-smoke-test.sh
```

The new integration tests exercise a real PostgreSQL database, including a committed audit row, JSONB details, and a failed-login row without a user ID. Existing HTTP tests also verify automatic sign-in/ingestion logging and that an analyst cannot view audit history. Use **`BUILD SUCCESS`**, zero test errors, and the smoke-test pass as the go/no-go checks; don't infer success from compilation alone.

Pretty pretty plz do not commit `.env`, `local-certs/`, database backups, or local passwords. The audit branch previously changed `application.properties` to use a hard-coded administrator credential; that change has been reverted to the normal `.env` application-user configuration. If ur real password was exposed through published Git history, **u gotta rotate that password**; just deleting it from a new commit does not erase the older commit.

## Known limitations and future work

- Only the application routes listed above currently **call** the audit writer. The remaining FR-29 action categories require their own future services/endpoints.
- Upload audit entries are written **after** the import transaction completes. A successful import with a subsequent audit-storage failure can result in an error response even though the batch was saved; inspect the batch before retrying. This is a known integration tradeoff, not a claim of fully atomic import + audit.
- Requests blocked by rate limiting or CSRF protection before reaching the login controller are not yet logged as rejected login attempts. Normal rejected credentials **are** logged.
- Audit entries are immutable against updates; the database still permits controlled deletion for approved retention operations when those are implemented.
- There is no standalone frontend audit page in this branch. The route is ready for the frontend team to connect later (or I can do it, we'll cross that road when we get there).

William's big core idea here is **one shared service recording an actor, action, target, timestamp, result, and details**~ Very epic and good again, mhm mhm :3 big help
