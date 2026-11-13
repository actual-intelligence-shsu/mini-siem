# Detection rule test fixtures :3

These **16 small JSONL files** are designed to (ideally) exercise the eight DET rules we got rn. Each `positive/` file is an example that should trigger its matching rule; each `control/` file sits below the relevant threshold or lacks the suspicious behavior. The file names include the **source category** to create/select in the `source` table before uploading.

| File prefix | Category | Positive example | Control example |
| --- | --- | --- | --- |
| `det01` | IAM | Five failed logins within 10 minutes | Four failed logins |
| `det02` | MFA | Three denials + later approval | Two denials |
| `det03` | IAM | Successful login for `det03-terminated` | Successful login for `det03-active` |
| `det04` | WINDOWS | Privileged group membership change | Normal successful login |
| `det05` | FIREWALL | Ten denials from external IP, five ports | Nine denials |
| `det06` | FIREWALL | Allowed outbound connection on port 4444 | Approved port 443 |
| `det07` | DNS | 25 distinct subdomains | 24 distinct subdomains |
| `det08` | IAM | 10 events in current hour vs one in each of six preceding hours | Nine events in current hour |

**Important:** These test cases are **not** independent if all loaded into the same source around the same timestamps. Detection correlates related records across uploads, and DET-08 counts every event in the same source/category/hour. For one-rule-at-a-time demo results, use a separate `source_id` and ideally a clean test database for each case; use unique account names/source IPs (already included) to avoid unrelated correlations. Re-uploading identical records to the same source will be deduplicated by ingestion AND THIS IS INTENDED, PLZ DONT REMOVE THAT :')

**DET-03 setup:** The positive account (`det03-terminated`) must already exist in `account` and have a latest effective `account_context_revision` status of `TERMINATED`. That does not happen automatically when you upload the JSONL. The negative example (`det03-active`) should be active or unmatched. Plz read `docs/detection-development.md` for details if this isnt making sense.

All fixtures are all obviously synthetic (fake names/IP addresses). The events use November 9, 2026 timestamps and the JSON field names our existing normalizer recognizes. File formats are one JSON object per line..
