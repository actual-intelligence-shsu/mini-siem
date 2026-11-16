# Final integration and release checklist :3

This is our plan for the final acceptance session and course submission. Run it after the frontend, backend, HTTPS deployment, and recovery workflow are integrated.

## Before the demonstration

1. Pull the release candidate and record the Git commit SHA, date, demo computer specifications, Java, PostgreSQL, and Node versions.
2. Follow the installation guide to start PostgreSQL, backend, frontend, and trusted HTTPS.
3. Check the actual Login, Dashboard, Events, Alerts, Incidents, Reports, and Admin pages. Include the 404 page and role-aware navigation. Use [the frontend API wiring guide](frontend-api-ui-map.md) for endpoint details.
4. Prepare separate Admin and Analyst accounts, five signed-in test sessions, and a known set of fictional input records.
5. Keep backups and certificates outside Git and check the working tree for untracked sensitive files.

## Walk through the acceptance criteria

- **AC-01:** Anonymous access blocked, both roles can log in, Analyst denied an Admin action.
- **AC-02:** Import and locate all six event categories plus account context.
- **AC-03:** Trigger DET-01 through DET-08 with known positive cases and run corresponding normal controls.
- **AC-04:** Open an alert and evidence, search events, create/link an incident, add notes, assign, update, and close with a resolution.
- **AC-05:** Import inactive/terminated account context, verify detection and higher severity for successful authentication.
- **AC-06:** Compare dashboard trends across periods and export a readable alert/incident report.
- **AC-07:** Admin create/update/deactivate operations survive an application restart.
- **AC-08:** Five authenticated sessions perform mixed work; conflicting edits preserve accepted changes.
- **AC-09:** Trusted browser HTTPS, hashed passwords, session/CSRF protection, and role checks.
- **AC-10:** Confirm important actions appear in the Admin audit view.
- **AC-11:** Create backup, change data, restore, and verify earlier event/alert/incident relationships. Confirm backup-job/audit visibility and a safe maintenance restore procedure.
- **AC-12:** Verify PERF-01 through PERF-07, including a real 60-minute stable run.

Check deliberate 404 and 429 cases as described in System Design section 9.1. Check that the Admin backup action works in the actual deployment before including it in the walkthrough. Inspect raw log rendering and CSV values for unsafe text handling.

## Gather the results once the checks are finished

Create a final acceptance results document with the demonstrated outcomes, relevant screenshots, console output, dataset hashes, timing files, and any remaining issues. Use the URS AC-01 through AC-12 wording for the final summary.

Review the README, installation guide, design and URS against the implemented application. Confirm a teammate can set it up from the committed repository and repeat the main workflow. Finish with a full demo rehearsal and the required course submission materials.

Then we get to stop adding features and celebrate!! :3
