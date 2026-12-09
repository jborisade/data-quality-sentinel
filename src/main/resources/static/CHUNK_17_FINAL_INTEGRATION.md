# Chunk 17 — Final integration and report navigation

## Purpose

This chunk consolidates the completed upload, profiling, rules, validation,
rejected-entry, history and saved-report work. It fixes the last report-page
navigation gap discovered during integration.

## Change: report links without a run ID

Before this chunk, `report.html?datasetId=…` always displayed the "No quality
runs yet" state, even when the dataset already had completed runs. The
Dashboard usually included a run ID, but a direct Report link or a link created
by another page could contain only the dataset ID.

The Report page now:

1. Loads the signed-in user's datasets and verifies the selected dataset is
   present in that list.
2. When a run ID is supplied, retrieves that exact saved report.
3. When no run ID is supplied, retrieves the dataset's run history and selects
   the latest completed run by timestamp (run ID breaks a timestamp tie).
4. Shows the empty state only when the owned dataset has no completed runs.
5. Retrieves the report and rejected entries for the selected run without
   starting another validation.

After opening or creating a report, the page writes the selected `datasetId`
and `runId` into the address bar with `history.replaceState`. Refreshing the
page therefore reopens the same saved report instead of accidentally showing a
newer report or launching validation again.

## End-to-end behaviour covered by the project

The project now has implementation for:

- Registration, form-based login, session authentication and CSRF protection.
- Owner-scoped CSV upload, dataset listing and column profiling.
- Creating, listing and archiving quality rules.
- The fixed rule set: `NOT_NULL`, `UNIQUE`, numeric `RANGE`, `DATE_RANGE`,
  `FORMAT` / `EMAIL` / `DATE`, and `FOREIGN_KEY`.
- Run records with `RUNNING`, `COMPLETED` and `FAILED` states.
- Row-based quality scoring and per-rule result counts.
- One rejected-row parent per failed source row, plus one detail per failed
  row/rule pair.
- Paginated rejected-entry retrieval.
- Owner-scoped run history and full saved-report retrieval.
- Dashboard, report and history pages connected to the live endpoints.

## No database changes

Chunk 17 changes only the Report page JavaScript and documentation. It adds no
endpoint, table, column, index or database migration.

## Verification performed in this chunk

- `node --check` on the changed `report.js`: passed.
- `node --check` across all frontend JavaScript files: passed.
- Static source checks for network-call centralisation, unsafe DOM/dynamic-code
  APIs, inline HTML handlers and inline style attributes: passed.
- `tools/check-frontend.ps1` is included so the same frontend checks can be
  rerun from Windows PowerShell.
- Static audit for network calls outside `js/api.js`, unsafe HTML sinks and
  external runtime script/style dependencies: recorded in the final
  verification checklist.
- ZIP archive integrity: checked after packaging.

The complete Maven build, automated JUnit suite and live MySQL workflow still
require execution in the team's Windows environment. The Maven executable is
not installed in this build environment and the wrapper distribution cannot
be fetched from Maven Central here. No claim is made that a live database run
has passed.

## Final manual smoke test

1. Start MySQL and the Spring Boot application; open `/login.html` from the
   Spring Boot origin.
2. Register or sign in with a test account.
3. Upload a synthetic CSV. Confirm the dataset appears on the Dashboard and
   the Profile page shows the expected row/column information.
4. Create `NOT_NULL`, `UNIQUE`, `RANGE`, and `FORMAT` rules on suitable source
   columns. Upload a second same-user CSV and configure `FOREIGN_KEY` to use a
   column in that reference dataset.
5. Run validation. Confirm the score, total/passed/failed rows and per-rule
   counts agree with the source data.
6. Confirm a row failing multiple rules is counted once in the overall failed
   rows but appears once for each failed rule in the rejected-entry table.
7. Open `history.html?datasetId=…`, then open a previous run. Confirm the
   saved report matches the original run.
8. Open `report.html?datasetId=…` without a `runId`. Confirm the latest
   completed run opens automatically. For a dataset with no completed runs,
   confirm the empty state is shown.
9. Start another run from the Report page. Confirm the address bar gains the
   new run ID. Refresh and confirm the same report opens without creating a
   third run.
10. Archive one of the rules. Confirm it is excluded from the next run but
    remains visible in the earlier saved report.
11. Sign in as a second test account and repeat direct URL/API ID changes for
    profile, rules, history, report and rejected entries. Confirm the second
    account cannot read or change the first account's data.

Use synthetic data only. Run the security checklist in `SECURITY_TEST_PLAN.md`
and the detailed rule cases in `MANUAL_TEST.md` before the demonstration.


## Date-rule extension

The rule set was subsequently extended with `FORMAT` / `DATE` and
`DATE_RANGE`. Both use strict Gregorian ISO `YYYY-MM-DD` calendar dates (years `0001` and later). The bounds for
`DATE_RANGE` are inclusive and are validated as typed `LocalDate` parameters.
