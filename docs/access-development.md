# Access and sign-in - team guide :3

**Big docs update (Nov 16):** This guide was originally written while access integration was in progress. The current repo **does** audit login/logout, run DET-01 through DET-08 after ingestion, provide Admin user-management APIs, and support the local HTTPS Compose deployment. The historical "still separate" bullets below describe that older branch, not today's merged backend. For first-time setup use [Whole App From Scratch](first-time-setup.md); for frontend wiring use [Frontend Integration Notes](frontend-integration-notes.md). ty!

**First, an extremely important Hudson appreciation moment:** Hudson did the main work on Mini-SIEM's access system!! He built the core login/logout, session, password-checking, permission-checking, and rate-limiting logic. That is a LOT of work, and we are very appreciative. Very epic and good, mhm mhm. :3

I wrote this guide and made some follow-up changes so Hudson's work could connect to our newer PostgreSQL database and ingestion feature. Those follow-up changes include mapping fixes, integration code, a couple extra browser-facing endpoints, tests, and documentation. **Credit for the core access module belongs to Hudson.** Please do not read my documentation commit as me claiming otherwise!!<3

**A friendly grain-of-salt warning:** I may have misunderstood a detail while writing this, and this guide is a simplified explanation of code that may keep changing. If something sounds confusing, incomplete, or questionable, please ask Hudson or me! Hudson knows his access implementation, and I'm happy to help with the integration side. I'll review and fix any mismatches with the other modules myself. Nobody needs to unexpectedly inherit a mystery debugging quest because of something I wrote here. :3

If you're completely new to the backend, you're welcome here! You don't need to understand all of Java, Spring Security, or databases to follow along.

## The big picture

Mini-SIEM needs to know *who is using our application* before it lets someone do certain things. For example, an administrator should be able to upload security logs, but someone who is not logged in should not be able to upload them.

Hudson's access code handles that decision. Here's the simple flow:

1. Someone enters a **username and password**.
2. The backend looks for that user in **PostgreSQL**, our project's database.
3. If the user is active and the password is correct, the backend starts a **session**, which is how it remembers that the person signed in.
4. On later requests, the backend checks the person's **role** to decide which features they can use.
5. When they log out, their session is ended.

For example, if an `ADMIN` signs in and uploads a JSONL file, Hudson's access checks let the existing ingestion code accept the request. If an `ANALYST` tries the same administrator-only endpoint, the backend blocks it.

**Hudson shout-out #2:** The access module is doing the important job of deciding who gets through the door. I just helped connect that door to the rest of our little security-log castle. :3

### Two types of "accounts" you might see

This can be confusing, so it's worth separating them:

| Database table | Who or what it describes | Example |
| --- | --- | --- |
| `app_user` | A person who signs into the **Mini-SIEM application** itself | A student testing the application with an `ADMIN` role |
| `user_credential` | The password **hash** used to verify an `app_user`'s login | The stored BCrypt hash for that student |
| `account` | An account **mentioned in imported security logs** | An employee account called `bbee` |
| `account_context_revision` | Information about a log-related account at a given time | Whether `bbee` was active or terminated on a certain date |

An `app_user` is an application operator. An `account` is something Mini-SIEM is investigating in security data. They serve different purposes, even though both involve usernames. Brady's sample employee accounts relate to the second category.

## What the main pieces do

The Java files live in:

`backend/src/main/java/edu/shsu/minisiem/access/`

| File | Plain-English job |
| --- | --- |
| `AuthController.java` | Receives requests such as "log me in," "who am I?," and "log me out." |
| `AuthService.java` | Finds the username, checks that the account is active, and verifies the password. |
| `AppUser.java` and `UserCredential.java` | Tell Java how the application-user and password-hash database records are shaped. |
| `AppUserStorage.java` and `UserCredentialStorage.java` | Look up those records in the database. |
| `UserPrincipal.java` | Holds the signed-in user's ID, username, and role for the session. |
| `SessionService.java` | Starts and ends login sessions. |
| `AccessPolicy.java` | Checks whether the account is still active and is allowed to use a feature. |
| `Config.java` | Tells Spring Security which URLs need a logged-in person or an administrator. |
| `PasswordConfig.java` | Sets up BCrypt password checking. |
| `RateLimiting.java` | Limits repeated API requests so one client cannot endlessly spam the backend. |

Some of the code may look more complicated than our regular Java code. **Spring Boot, Spring Security, and Spring Data JPA provide a lot of that machinery for us.** Annotations such as `@RestController`, `@Service`, `@Entity`, and `@Bean` are normal framework features. JPA/Hibernate handles object-to-database mapping; we did not create that entire system from scratch.

Hudson chose the basic access design and implemented its main parts. My integration changes mainly make sure it works with the database tables we already had and with the ingestion endpoint. Yet another Hudson W. Very powerful little login wizard.

## Passwords, roles, and sessions without the scary terminology

**Password hash:** The database stores a special one-way representation of a password instead of the original password. We use **BCrypt**. During login, the backend checks the entered password against the stored hash. A successful login does not send the password or its hash back to the browser.

**Roles:** Mini-SIEM currently has two application roles:

- `ADMIN` - Can use administrator endpoints, including uploading security-log files.
- `ANALYST` - Can use ordinary protected API features, but cannot use administrator-only uploads.

**Active status:** The `app_user.active` field indicates whether that application user is allowed to sign in and use protected features. The access policy checks the database again for protected API requests, so disabling an account can block further protected requests even if an older session still exists.

**Session:** After login, the server remembers the authenticated user and the browser holds a cookie named `JSESSIONID`. The cookie lets the browser use the same session on later requests. Logging out invalidates it. The browser needs to keep sending its cookies for this to work.

**CSRF token:** This is a separate security value used to protect requests that change things, especially when browsers automatically send session cookies. First the browser asks the backend for a token, then it includes that token in the `X-XSRF-TOKEN` header on POST requests. **Get a new token after logging in**, since the login process refreshes it. It isn't an extra password you invent yourself.

**Rate limit:** Hudson also added a basic "please don't spam us" check. In the current code, login and logout requests have a limit of **20 per minute** per client IP/path, and other `/api/v1/` requests use **45 per minute**; signed-in requests also have a per-user check. It uses a small in-memory list, which is suitable for our local project demo. The counts reset when the server restarts. It is not designed as a large multi-server production rate limiter, and that's okay for our current scope.

Please take those descriptions with the promised grain of salt! They're meant to make the moving parts understandable. If a particular security detail matters to your feature, ask Hudson or me and we can check the exact code together. :3

## The API routes we'll use

An **API endpoint** is just a URL the frontend or a test tool can send a request to. `GET` usually asks for information; `POST` sends information or requests a change.

| Request | Who can use it? | What happens? |
| --- | --- | --- |
| `GET /api/v1/session/csrf` | Anyone | Gives the browser its current CSRF token. |
| `POST /api/v1/session/login` | Anyone with a valid CSRF token | Tries the username/password and starts a session if correct. |
| `GET /api/v1/session/me` | Signed-in user | Tells the frontend who is currently signed in, including their role. |
| `POST /api/v1/session/logout` | Signed-in user with a valid CSRF token | Ends the session. |
| `POST /api/v1/admin/ingest` | Active `ADMIN` with a valid CSRF token | Sends a JSONL security-log file to the ingestion code. |

A login request has a small JSON body:

```json
{"username":"demo_admin","password":"your-local-demo-password"}
```

The backend responds with the user's ID, username, and role if the login succeeds. It does not return the password. For normal browser development, React can call `/api/v1/...` URLs. Our `frontend/vite.config.ts` uses **Vite's built-in development proxy** to forward `/api` requests to Spring Boot at `http://localhost:8080`. That's a feature Vite provides, not a fancy networking system we made ourselves.

For React `fetch` requests that need the login cookies, use `credentials: "include"`. POST requests also need the CSRF header. The frontend login page still has to implement the actual on-screen form and request flow.

## What is already done, and what's still being connected

**Already present in the integrated access branch:**

- Hudson's core username/password login, BCrypt checks, logout, sessions, role restrictions, and basic rate limiting.
- Database mapping adjustments so the access code matches Flyway's existing `app_user` and `user_credential` tables.
- The session identity used by the ingestion controller to recognize a signed-in administrator.
- A way to request a CSRF token and ask who is currently logged in.
- Access tests, database-mapping tests, and HTTP tests that exercise administrator login, ingestion upload, analyst restrictions, and logout.

**As of the November 11, 2026 local test run:** The combined branch had **27 passing Java tests**, zero failures, and zero errors; the database smoke test also passed. That's good evidence for our current Windows/PostgreSQL setup. It doesn't replace testing the finished React page or running the whole project on another computer.

**Still separate or unfinished in the current repo:**

- **React login page:** the backend routes exist and Vite can proxy requests, but the completed Login UI and browser acceptance test are not present in this `main` snapshot.
- **Audit service:** login/logout now call the shared audit service. William's audit foundation is integrated with the newer backend modules.
- **Detection:** accepted uploads now run DET-01 through DET-08 and can create linked alerts. The positive/normal acceptance fixtures still need their documented final results.
- **Account creation screen/API:** the Admin user-management API now exists, but there is no self-registration feature or automatic first-Admin bootstrap. Use the local setup steps below for the first test Admin.
- **Final deployment checks:** the local Caddy HTTPS entry point now exists. Browser login, cookie, authorization and other final integrated checks still require real frontend pages.

**A very important teammate note:** If some other branch uses different names, fields, roles, URLs, or assumptions, please do not panic or feel you need to fix it on Hudson's behalf. I will go through the integrations and adjust what needs adjusting. I may have misunderstood a design detail in this guide, so ask Hudson or me before treating any ambiguous sentence as an assignment :3

## Testing it locally (Git Bash on Windows)

If you've never run this project before, start with [Database Quickstart](database-quickstart.md). It explains the `.env` file, PostgreSQL in Docker, and the locally generated database certificates. `.env` contains local passwords and **must stay out of GitHub**. So must `local-certs/`, especially private `.key` files.

From the **repository root** (the folder with `compose.yaml`), make sure Docker Desktop is running and then use:

```bash
docker compose up -d db
docker compose ps
```

Wait until PostgreSQL shows **healthy**. For a fresh setup, follow the database quickstart to generate the TLS certificates. If `local-certs/` already has private keys but missing certificates, do **not** overwrite those keys without checking the database setup instructions or asking first.

Run the automated tests while the database is healthy. If an old backend terminal is still running, stop it with `Ctrl+C` before `clean test` to avoid Windows file-lock issues.

```bash
set -a
source .env
set +a
(cd backend && ./mvnw clean test)
bash scripts/db-smoke-test.sh
```

What we're looking for:

```text
Tests run: 27, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
PASS: Smoke test rolled back all sample records
```

That is what passed on the November 11 local run. If the test count changes later because teammates add tests, that's perfectly fine! Focus on `BUILD SUCCESS` and no unexpected failures.

To start the backend afterward, run:

```bash
bash scripts/run-backend.sh
```

Leave that terminal open while you're using the backend. For the React development server, a separate terminal inside `frontend/` can run `npm ci` (first setup) and `npm run dev`. You'll still need the frontend pages themselves to be wired to the API.

## Optional: actually log in and upload a file by hand

The automated tests are the easiest way to verify the feature. This longer example is here for anyone curious about seeing a real request go through. It's **for local development only** and uses a **throwaway password**. Don't use a real account password; commands containing passwords can be saved in terminal history.

**Before starting:** The database does not create a default admin login or seed a demo ingestion source. We have to insert our own local example records. You don't need to add a registration feature to do this.

### 1. Create a local demo administrator and sample source

Keep PostgreSQL running. From the repository root in Git Bash:

```bash
set -a
source .env
set +a
docker compose exec db psql -U "$DB_ADMIN_USER" -d "$DB_NAME"
```

Inside the PostgreSQL (`psql`) prompt, paste:

```sql
CREATE EXTENSION IF NOT EXISTS pgcrypto;

INSERT INTO app_user(username, role, active)
VALUES ('demo_admin', 'ADMIN', true)
ON CONFLICT (username) DO NOTHING;

INSERT INTO user_credential(user_id, password_hash)
SELECT user_id, crypt('change-this-demo-password', gen_salt('bf'))
FROM app_user WHERE username = 'demo_admin'
ON CONFLICT (user_id) DO NOTHING;

INSERT INTO source(name, category, enabled)
VALUES ('Demo IAM', 'IAM', true)
ON CONFLICT (name) DO UPDATE SET enabled = true
RETURNING source_id;
```

The password is a local example, and PostgreSQL stores a BCrypt **hash** of it. **Write down the returned `source_id`**: that number tells ingestion which log source an upload belongs to. If `demo_admin` already exists, `ON CONFLICT DO NOTHING` leaves the existing password unchanged, so use the password that account already has or choose a different demo username. Type `\q` to leave `psql`.

### 2. Ask for a CSRF token

In another Git Bash terminal, with the backend running, use:

```bash
curl -s -c /tmp/mini-siem-cookies.txt -b /tmp/mini-siem-cookies.txt \
  http://localhost:8080/api/v1/session/csrf
```

The response contains a `token`. Copy it. The `/tmp/mini-siem-cookies.txt` file stores the temporary cookies so the next requests belong to the same browser-like session.

### 3. Log in

Replace `PASTE_TOKEN_HERE` with the token you just copied:

```bash
curl -i -c /tmp/mini-siem-cookies.txt -b /tmp/mini-siem-cookies.txt \
  -H 'Content-Type: application/json' \
  -H 'X-XSRF-TOKEN: PASTE_TOKEN_HERE' \
  -d '{"username":"demo_admin","password":"change-this-demo-password"}' \
  http://localhost:8080/api/v1/session/login
```

A successful login should return **`200 OK`** and a response describing the signed-in user. Now **request `/api/v1/session/csrf` again** with the same cookie file and copy its *new* token. The login refreshed the token on purpose.

### 4. Upload sample IAM events

Replace `PASTE_NEW_TOKEN_HERE` and `PASTE_SOURCE_ID_HERE` with the values from the previous steps:

```bash
curl -i -c /tmp/mini-siem-cookies.txt -b /tmp/mini-siem-cookies.txt \
  -H 'X-XSRF-TOKEN: PASTE_NEW_TOKEN_HERE' \
  -F 'sourceId=PASTE_SOURCE_ID_HERE' \
  -F 'file=@sample-data/events/iam.jsonl' \
  http://localhost:8080/api/v1/admin/ingest
```

If it works, you'll see an upload summary with counts of accepted, rejected, duplicate records, new alerts and a `detectionStatus`. In the current backend, detection runs after ingestion, so a completed import normally reports `detectionStatus: "COMPLETED"` (or an error if detection fails). Repeating the same upload can report duplicates because the earlier events were already saved.

To see who is signed in, call `GET /api/v1/session/me` using the same cookies. To log out, send `POST /api/v1/session/logout` with the current CSRF token and cookies. After logout, protected requests should ask you to sign in again.

### If an HTTP request gives you an error

| Status | Usually means | What to check |
| --- | --- | --- |
| `401 Unauthorized` | No valid login session, or invalid login details | Username/password and whether cookies are being sent |
| `403 Forbidden` | Insufficient permissions or a missing/invalid CSRF token | `ADMIN` role, fresh CSRF header, and session cookies |
| `404 Not Found` | The URL/source wasn't found | Correct endpoint, currently running backend, and enabled source ID |
| `429 Too Many Requests` | The request limiter was triggered | Avoid repeated rapid requests; try again after the indicated delay |

A `401` from an upload **before logging in** is expected and good: the administrator endpoint is doing its job. If the backend won't start because it cannot read `../local-certs/ca.crt`, review the database certificate setup in [Database Quickstart](database-quickstart.md) instead of editing Hudson's login code.

## A final thank-you and a tiny disclaimer

Hudson deserves a huge thank-you for building the core access module, especially after grinding through the login and session work. It's a real contribution that we can now test together with ingestion!

I handled documentation and integration changes to help his branch fit the newer database/ingestion work. If anything in this document is incorrect, confusing, outdated, or overly confident, **please take it with a grain of salt and ask either Hudson or me**. We'll figure out the intended behavior from the code and tests, and **I'll take responsibility for fixing cross-module mismatches**. Nobody needs to decipher cryptic instructions or worry that an unfinished connection means they personally messed something up.

Related guides: [Event Ingestion](ingestion-development.md), [Database Quickstart](database-quickstart.md), and [System Design](system-design.md).

Thanks u Hudson!! :3
