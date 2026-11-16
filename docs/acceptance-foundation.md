# Acceptance evidence and reproducible fixtures :3

Hi guys!! This guide covers the repeatable sample data and rule checks for Mini-SIEM. The User Requirements Specification (URS) lists the expected outcomes in AC-01 through AC-12. The [requirements crosswalk](required-requirements-crosswalk.md) helps us find the appropriate test for each requirement.

## 1. What we have

- Six sample event categories in `sample-data/events/`: IAM, MFA, Windows, Linux, firewall, and DNS.
- Positive and control JSONL sequences for DET-01 through DET-08 in `sample-data/detections/`.
- The manifest `sample-data/acceptance/rule-cases.json` describing expected rule outcomes and minimum severities.
- `sample-data/acceptance/context-det03.csv` and `det03-inactive-failure.jsonl` for testing activity from inactive accounts.
- A repeatable batch generator in `scripts/acceptance/generate-ingest-batch.py`.

## 2. Check the sample files

Run these in the repository root using Python 3:

```bash
python scripts/acceptance/verify-fixtures.py
python scripts/acceptance/test-tools.py
```

The first command checks the JSONL shape, timestamps, category fields, and known fixture row counts. The second checks the Python tools and reproducibility. You can use `python3` instead of `python` if that is how Python 3 is installed on your machine. For me its just python tho!

## 3. Test the detection rules with PostgreSQL

Use a fresh, disposable database for the rule verification runs. Here's the basic flow:

1. Start the test database and backend using the [database quickstart](database-quickstart.md).
2. Create a source for the fixture category. Use a fresh source/database for each independent rule case so unrelated events won't affect thresholds.
3. For DET-03, import the context CSV first and ensure its effective dates cover the event timestamps. Then import the example login records.
4. Import the positive JSONL file through the existing ingestion API, and inspect the generated alert's rule ID, severity, reason, and evidence events.
5. Repeat with the corresponding control JSONL on a clean test source/database. Compare the output with the manifest.
6. Repeat for DET-01 through DET-08, including the additional inactive-account failed login for DET-03.

The positive files exercise their known rule thresholds and the control files provide normal/below-threshold comparisons. DET-08 depends on its six baseline periods, so preserve its full sequence. Check the exact rule behavior in the URS if you adjust a fixture.

## 4. Make a repeatable 10,000-row batch

```bash
python scripts/acceptance/generate-ingest-batch.py \
  --category IAM --count 10000 --seed 4319 \
  --output tmp/acceptance-10k-iam.jsonl
```

Running the command again with the same options produces identical file contents. The output goes into ignored `tmp/` so it won't get committed by accident (plz dont commit it on purpose either</3)

For the URS ingestion timing test, import the file through `/api/v1/admin/ingest` using a new source on a disposable database. The performance guide explains how to time the request and collect counts for accepted, rejected, and duplicate rows, plus generated alerts.

## 5. Other acceptance checks

The final application walkthrough should include all twelve customer acceptance criteria. These are the main groups to prepare:

- **AC-01, AC-09:** login, Admin/Analyst permissions, HTTPS, password protection, and CSRF.
- **AC-02, AC-03, AC-05:** all six source types, context revisions, and DET-01 through DET-08 positive/control outcomes.
- **AC-04, AC-06, AC-07:** incident investigation, dashboard/reporting, and persistent administration changes in the browser.
- **AC-08, AC-12:** five active sessions, conflict protection, ingestion/search timing, and the continuous stability run.
- **AC-10, AC-11:** audit visibility and the full backup/change/restore demonstration.

System Design section 9 also calls for deliberate HTTP 404 and 429 cases and those are just gonna be in the final browser/API test run that ima work on in the future<3
