# Administration essentials - users, sources, and account context :3

okie!! this is the little guide for our new admin endpoints. i wanted to make it so u don't need to be an expert on the whole database or Hudson's access code just to use em. its basically the setup tools the SIEM was missing after we got ingestion/detection/audit working.

**tiny disclaimer bc i am human and things change:** plz take this as a guide to what this *branch actually implements*, not a promise that every admin feature in the System Design is done. if anything looks wrong or confusing lmk and we can go look at the code together. the URS and System Design are still the real requirements, not my questionable late-night explanations lol :3

## what is being managed? (three different things!)

| Thing | Table | Why do we need it? |
| --- | --- | --- |
| **App users** | `app_user` + `user_credential` | People who log into Mini-SIEM as an `ADMIN` or `ANALYST`. Passwords are stored as BCrypt hashes, never plaintext. |
| **Log sources** | `source` | A label/category for logs we import. An event upload needs an **enabled** source ID that matches its JSONL format. |
| **Account context** | `account` + `account_context_revision` | Information about identities appearing *inside the logs*, like `bbee` being `TERMINATED`. These are **not** necessarily app users!! |

For example, an admin named `demo_admin` might sign into Mini-SIEM and import logs mentioning employee `bbee`. These are TWO entirely separate kinds of accounts. `demo_admin` has a login/password, while `bbee` has a status/department/history that detection can reference. Easy to mix up at first ngl.

**What this branch provides:** admin-only REST APIs to list/create/edit/deactivate users, manage sources, create/revise context, and upload Brady's account-context CSV. Important changes are recorded by William's existing audit service.

**What it does not provide yet:** an actual React admin page, browser-facing backup/restore controls, automated user registration, or the initial one-time admin bootstrap. The rest of the project is still in progress, mhm mhm.

## 1. before using the admin APIs

You need Docker Desktop/PostgreSQL running, the backend running, and **one existing active administrator**. The system intentionally does not make a default admin with a publicly known password. For *only the first* admin on a new local database, follow the existing seed instructions in [access-development.md](access-development.md). After that, admins can create other app users using the new API.

From the main repo folder in Git Bash:

```bash
# Initial setup is in docs/database-quickstart.md if u haven't done it already.
docker compose up -d db
bash scripts/run-backend.sh
```

You must log in using `POST /api/v1/session/login`, keep the session cookie, and send the current `X-XSRF-TOKEN` for requests that **change** things. The frontend will do this later. If using curl manually, the sequence is:

1. GET `/api/v1/session/csrf` and save the cookies/token.
2. POST `/api/v1/session/login` with the cookie + token and username/password.
3. GET `/api/v1/session/csrf` **again** (login rotates the token).
4. Send that new token and the session cookie with your admin POST/PATCH/DELETE requests.

Please don't commit local cookie files, `.env`, certificates, or real passwords. If you're just checking whether the route is protected, unauthenticated requests should get **401** and an analyst trying admin routes should get **403**. The login/curl walk-through in [access-development.md](access-development.md) has an example with cookies.

## 2. managing users (admin only)

| Route | What it does |
| --- | --- |
| `GET /api/v1/admin/users?page=0&size=25` | Lists SIEM users and their role/active flag. |
| `GET /api/v1/admin/users/{id}` | Shows one user. **Never includes a password/hash.** |
| `POST /api/v1/admin/users` | Makes a new user with a password (stored as a BCrypt hash). |
| `PATCH /api/v1/admin/users/{id}` | Changes role, active status, or password. Requires `expectedVersion`. |
| `DELETE /api/v1/admin/users/{id}?expectedVersion=1` | Only deletes a user without historical references. Otherwise deactivate them. |

New user example (POST body):

```json
{"username":"new_analyst","role":"ANALYST","password":"demo-only-passphrase"}
```

You can then change the new user or deactivate them with PATCH:

```json
{"expectedVersion":1,"active":false}
```

The `rowVersion` is just a small number that changes every time we edit that user. If two admins open the same record, the second admin shouldn't accidentally overwrite the first admin's work with an outdated form. So the old version gives an HTTP **409 Conflict**, and the frontend should reload the user and try again. **Fixed a possible bug here where stale updates could otherwise quietly win.**

Other guardrails: passwords must be 12+ characters and no more than 72 UTF-8 bytes (BCrypt's input limit); `ADMIN` and `ANALYST` are the two supported roles; you cannot remove your own admin access or delete yourself; and the last active administrator must be kept. Historical records reference user IDs, so once a user has history, trying to physically delete them returns 409. **Deactivation is usually the correct choice** and blocks future authorized requests/sign-ins without erasing history.

Admins resetting a user's password should tell that person out-of-band; the response never sends the password back.

## 3. managing sources (admin only)

| Route | What it does |
| --- | --- |
| `GET /api/v1/admin/sources` | Lists sources (optional `page` and `size`, just like users). |
| `GET /api/v1/admin/sources/{id}` | Shows a particular source. |
| `POST /api/v1/admin/sources` | Creates a source. |
| `PATCH /api/v1/admin/sources/{id}` | Renames it or enables/disables it. |

Example (POST body):

```json
{"name":"brady-iam-demo","category":"IAM","enabled":true}
```

That gives you a real `sourceId` to use when uploading `sample-data/events/brady-auth.jsonl` to `POST /api/v1/admin/ingest`! For the other Brady files, create an `FIREWALL` source and a `WINDOWS` source. The categories accepted by the adapters are `IAM`, `MFA`, `WINDOWS`, `LINUX`, `FIREWALL`, `WEB_GATEWAY`, `NETWORK`, and `DNS`.

To disable a source:

```json
{"enabled":false}
```

The category intentionally cannot be changed later: old events already identify their original source. Make another source if u need a different category. Existing imports still remain saved when u disable their source.

## 4. importing Brady's account context (FINALLY) :3

Brady's file is still exactly where it was: [`sample-data/Test Account Records.csv`](../sample-data/Test%20Account%20Records.csv). We have **not changed his original records**! It's 25 made-up employee/service account records, with this header:

```csv
account_key,status,department,privileged,effective_at
bbee,TERMINATED,Engineering,FALSE,2025-10-01T17:00:00Z
```

`account_key` = the identifier in security logs; `status` = `ACTIVE`, `INACTIVE`, `TERMINATED`, or `UNKNOWN`; `department` = optional label; `privileged` = `TRUE`/`FALSE`; `effective_at` = the date/time when those facts took effect, with a time zone (`Z` is UTC).

**Upload** a CSV file as the multipart `file` field to:

`POST /api/v1/admin/context/import`

The result includes `added` (new accounts), `updated` (new revisions for existing accounts), `unchanged` (same context as already stored), `rejected`, and a list of rejected row numbers/reasons (first 50 max). One bad row doesn't throw away the other good rows. If you upload the same 25 rows again, it skips unchanged ones instead of duplicating their history. Any invalid header or broken UTF-8 rejects the whole upload; very large uploads are also blocked (2 MB / 10,000 rows). This is a simple line-by-line CSV parser: quoted commas work but multi-line quoted fields do not. Brady's file doesn't need that feature anyway.

**Order matters for a clean demo:** import account context **before** uploading the security-event JSONL. The current event importer attaches matching account context when it saves each *new* event. Reuploading an identical event later is treated as a duplicate; it won't rewrite an old event's context link. So if you already uploaded Brady's logs before context existed, use a clean demo database or a separate legitimate sample source for a fresh import after the context CSV. Don't edit old security events directly.

For DET-03, `bbee` and `rree` from Brady's file are useful terminated-account examples. The detection engine needs matching event names and timestamps. Not every Brady event triggers an alert; other rules also have specific thresholds.

## 5. looking at/editing account context manually

| Route | What it does |
| --- | --- |
| `GET /api/v1/admin/context` | Lists accounts and their newest context (page/size optional). |
| `GET /api/v1/admin/context/{id}` | Shows one account's newest context. |
| `GET /api/v1/admin/context/{id}/revisions` | Shows its full history, newest first. |
| `POST /api/v1/admin/context` | Creates a **new** account + first context revision. |
| `PATCH /api/v1/admin/context/{id}` | Appends the next revision. Requires `expectedVersion`. |

Example create body:

```json
{"accountKey":"example_employee","status":"ACTIVE","department":"IT","privileged":false,"effectiveAt":"2025-01-01T00:00:00Z"}
```

Example edit body (all the context values are required since each revision describes the complete state):

```json
{"expectedVersion":1,"status":"TERMINATED","department":"IT","privileged":false,"effectiveAt":"2026-11-01T00:00:00Z"}
```

We **never UPDATE an old `account_context_revision`**. Instead we INSERT revision 2, then 3, etc., and increment `account.row_version` for optimistic locking. That preserves history for previous events. A new revision must have a *later* effective time than the last one; trying to rewrite/backdate history gives a conflict. If u want to remove somebody from active context, make a new `INACTIVE` or `TERMINATED` revision, not a destructive SQL delete. This is professional-grade code our database constraints would approve of, mhm mhm. We rly rly wanna avoid bad practices and killing history, always just favor a new change instead removing an old one.

## 6. audit trail and permissions

The three new admin controllers live under `/api/v1/admin/**`, so Hudson's access policy protects them. They also call `AccessPolicy.requireAdmin(...)` before doing work. Successful edits log actions via William's `AuditService`:

- `CREATE_USER`, `UPDATE_USER`, `DELETE_USER`
- `CREATE_SOURCE`, `UPDATE_SOURCE`
- `CREATE_ACCOUNT_CONTEXT`, `UPDATE_ACCOUNT_CONTEXT`, `IMPORT_ACCOUNT_CONTEXT`

If you need to see them, GET `/api/v1/admin/audit` as an admin. Password values and hashes are **not** logged. Imported CSV records are not duplicated into the audit trail; we only record summary counts for the import. This audit behavior is on top of the code William already wrote, so shout-out to William and Hudson!! :3

## 7. how to test before merging

With Docker/Desktop DB running and `.env` loaded (from the repository root in Git Bash):

```bash
docker compose up -d db
set -a
source .env
set +a
(cd backend && ./mvnw clean test) && bash scripts/db-smoke-test.sh

git diff --check
git status --short
```

Look for `BUILD SUCCESS`, `Failures: 0, Errors: 0`, and `PASS: Smoke test rolled back all sample records`. The new tests check real PostgreSQL insert/update behavior, idempotent CSV reuploads, timestamps, stale version 409s, role enforcement, CSRF and audit activity. These tests haven't been run on your laptop by this document's author; plz wait for the actual green test output before calling this branch done!! I plan on doing this rn tho!

**Little warning:** unit/integration tests usually roll back their data on purpose. Uploading the CSV through the running API, on the other hand, *persists* the sample accounts in your local database. That's expected; it's a real admin action.

## 8. future work / limitations

- A React/Barbie-themed admin UI still needs to call these APIs; until then curl/Postman work fine. curl is the goat<3
- No public account registration by design: admins create users after the **first** local admin is bootstrapped. And this also means we dont need the login page's "create account" button but ill dm yall that in discord instead of leaving just this msg as the source of truth for that lol
- New account-context changes do not retroactively rewrite old imported events or reopen previously decided alerts.
- Source metadata is currently updated under a DB row lock, but the `source` table doesn't have a row-version field. User/context edits **do** have version checks.
- Backups, restores, retention controls, and bulk user management are separate future admin work! And i dont even remember if its in our system design so maybe we wont need to implement it at all!

If anything in here makes no sense, ping someone on the team and we'll figure it out together. plz don't suffer alone lol :3
