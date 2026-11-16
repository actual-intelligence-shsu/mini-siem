# Performance and concurrency testing :3

Use a separate Docker project for these checks. The generated dataset lets us test the query paths and real API behavior before the React pages are ready!

## 1. Start a disposable test project

First plz start ur Docker Desktop. From the repo root in Git Bash, stop your regular HTTPS project first to free port 8443. Its database volume is preserved!

```bash
docker compose -f compose.yaml -f compose.https.yaml down
export COMPOSE_PROJECT_NAME=siem-ac-bench
export DB_PORT=55434
docker compose -f compose.yaml -f compose.https.yaml up --build -d db backend web
docker compose -f compose.yaml -f compose.https.yaml ps
```

Wait for the backend logs to say that Spring Boot started. Flyway will create the schema in this separate database.

```bash
docker compose -f compose.yaml -f compose.https.yaml logs --tail=50 backend
```

If you have previously used the `siem-ac-bench` project, check which records you want to keep before reusing it. Never reset the regular `mini-siem` database to run this test, that's the important one

## 2. Populate the scale dataset

Once the scratch backend is running, run:

```bash
bash scripts/acceptance/seed-scale.sh --yes-disposable-db
bash scripts/db-integrity-check.sh
```

The seed adds 100,000 events, 2,000 alerts, and 100 incidents with linked evidence and notes. The seed script requires the `siem-ac-` project name, a nondefault database port, and successful Flyway migrations. It refuses a second load of the same fixture.

## 3. Test real API performance

Create a disposable Admin login and an IAM source using [the local login setup](access-development.md#1-create-a-local-demo-administrator-and-sample-source). Because `COMPOSE_PROJECT_NAME` is set, those commands will target the test project. Keep the returned `source_id`. Use a throwaway password only.

Generate 10,000 deterministic records:

```bash
python scripts/acceptance/generate-ingest-batch.py \
  --category IAM --count 10000 --seed 4319 \
  --output tmp/acceptance-10k-iam.jsonl
```

Run the measurements using the account and source you created. Replace `SOURCE_ID` with its numeric value.

```bash
python scripts/acceptance/measure-api.py \
  --username demo_admin \
  --disposable-db \
  --exercise-incident-conflict \
  --import-file tmp/acceptance-10k-iam.jsonl \
  --source-id SOURCE_ID
```

The Python tool prompts for the password without saving it. It measures dashboard, search, alerts, and incidents over trusted HTTPS, plus five simultaneous authenticated sessions. The optional incident test creates a fictional case, races two edits using the same row version, and checks the accepted edit and a saved note. The JSONL upload uses the real ingestion/detection API.

Results go to `tmp/acceptance-http-results.json`, which is ignored by Git. Reuse of the same source/file can produce duplicates, so start with a fresh test database or a fresh dataset for each import timing run.

## 4. Required acceptance targets

| Requirement | Target | Test |
|---|---|---|
| PERF-01 | 100,000 events, 2,000 alerts, 100 incidents | SQL seed, integrity report, and API queries |
| PERF-02 | 10,000 processed events within five minutes | Real JSONL upload and completed detection result |
| PERF-03 | Common filtered searches under five seconds | API timing with the scale dataset |
| PERF-04 | Dashboard usable within five seconds | API timing now, browser check after integration |
| PERF-05 | Five simultaneous sessions with no lost updates | Five-client timing and incident conflict exercise |
| PERF-06 | 60 minutes of stable operation | Full integrated demonstration after frontend |
| PERF-07 | Admin-controlled old-event removal | Retention preview and confirmed purge on disposable data |

The tool uses five separate sessions for one Admin account. For the final five-user demonstration, use separate test accounts and include the browser workflows. The account/source setup, hardware, Git commit, dataset hash, test commands, real timings, and errors belong in the final acceptance evidence.

## 5. Stop the test project

When finished:

```bash
docker compose -f compose.yaml -f compose.https.yaml down
unset COMPOSE_PROJECT_NAME DB_PORT
```

The scratch database volume remains available for another test. If you deliberately want to erase ONLY the disposable project's data after recording your results, use:

```bash
docker compose -p siem-ac-bench -f compose.yaml -f compose.https.yaml down -v
```

Use the regular project commands to restart your development services after unsetting those variables! ping me if any of this is confusing and ill reply asap
