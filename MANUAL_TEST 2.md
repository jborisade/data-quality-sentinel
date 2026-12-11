# Data Quality Sentinel — manual frontend/security test checklist

Run these tests first with `USE_MOCK = true` to check the UI. Repeat the
security/ownership tests against the real Spring Boot backend; mock mode cannot
prove server-side security. Use synthetic test data only.

## Setup
- [ ] Extract the complete frontend package.
- [ ] Serve it over HTTP (VS Code Live Server or `py -m http.server 8000`).
- [ ] Confirm `login.html` and `register.html` load without console errors.
- [ ] Confirm `USE_MOCK = true` for mock tests.

## Authentication and navigation
- [ ] Submit empty login fields; browser validation prevents submission.
- [ ] Submit incorrect credentials; a clear error appears without exposing details.
- [ ] Register with mismatched passwords; submission is blocked.
- [ ] Register with valid synthetic credentials and follow the login link.
- [ ] Confirm logout returns to login.
- [ ] Against the real backend, confirm an unauthenticated `/api/me` returns 401.
- [ ] Against the real backend, confirm protected page/API requests require a session.
- [ ] Confirm session cookies are HttpOnly and are not stored in localStorage/sessionStorage.
- [ ] Confirm CSRF-protected POST/DELETE requests fail without a valid token and succeed with it.

## Upload validation
- [ ] Upload a valid small `.csv` file.
- [ ] Try a `.txt`, `.xlsx`, `.html`, or renamed non-CSV file; frontend rejects wrong extension.
- [ ] Try a file larger than 5 MB; frontend rejects it with a useful message.
- [ ] Try a zero-byte CSV; frontend rejects it.
- [ ] Against the backend, bypass browser validation and submit oversized/wrong-content files; server rejects them.
- [ ] Confirm server multipart limits are configured to 5 MB (both file and request limits).
- [ ] Confirm filename/path input cannot write outside the upload/storage area.

## XSS and untrusted values
- [ ] Use a synthetic CSV cell containing `<script>alert(1)</script>`.
- [ ] Also test a column name such as `<img src=x onerror=alert(1)>`.
- [ ] Run profiling/rules and inspect dashboard, profile, report and rejected rows.
- [ ] Confirm the strings display as literal text and do not execute.
- [ ] Test quotes, ampersands, angle brackets and long error messages.
- [ ] Confirm no page uses `innerHTML`, `outerHTML`, `insertAdjacentHTML`, `document.write`, `eval`, or `new Function`.
- [ ] Confirm no CSV values, passwords, tokens, session identifiers or arbitrary exception messages are written to console logs.
- [ ] Force a validation/database failure and confirm server logs retain stack frames but redact exception messages that could contain CSV or SQL values.

## Authorization / IDOR (real backend required)
- [ ] Create user A and upload a dataset.
- [ ] Create user B in a separate browser session/private window.
- [ ] As user B, request user A's dataset profile by changing the numeric ID.
- [ ] Repeat for rules, runs, individual reports and rejected rows.
- [ ] Confirm B cannot read, change or delete A's data.
- [ ] Confirm forbidden and nonexistent records have indistinguishable user-facing messages.
- [ ] Try a foreign-key rule referencing a dataset owned by user A; server rejects it.

## Rules, report and history
- [ ] Create NOT_NULL, UNIQUE, RANGE, DATE_RANGE, FORMAT/EMAIL, FORMAT/DATE and FOREIGN_KEY rules.
- [ ] Try invalid range bounds and invalid/missing foreign-key references.
- [ ] Delete a rule and confirm it disappears.
- [ ] Run rules and confirm report shows the API score without recalculating it.
- [ ] Confirm per-rule passed/failed values and failed share are sensible.
- [ ] Confirm rejected-row pagination works at first, middle and final page.
- [ ] Confirm empty rule, rejected-row and history states are understandable.
- [ ] Confirm run history chart and accessible data table contain matching values.

## Error handling
- [ ] Simulate network unavailable; a clear retryable error appears.
- [ ] Return HTTP 401 from a protected API; user is redirected to login.
- [ ] Return HTTP 403 and HTTP 404; both show the same generic not-found/not-yours message.
- [ ] Return HTTP 400/413/500 with `{ "error": "test message" }`; safe message is displayed.
- [ ] Return malformed/non-JSON success body; page shows a controlled error rather than crashing.

## Accessibility and responsive layout
- [ ] Navigate every page using keyboard only.
- [ ] Confirm visible focus indicators on links, buttons and form controls.
- [ ] Confirm form labels and validation messages are announced by assistive technology.
- [ ] Confirm SVG chart has a title/description and a data-table alternative.
- [ ] Test at phone width (approximately 320–375 CSS pixels).
- [ ] Confirm wide tables scroll within their containers rather than breaking the page.
- [ ] Test light and dark system appearance.
- [ ] Enable reduced motion and confirm animations/transitions are reduced.
- [ ] Check text and status contrast, including amber failure indicators.

## Supply chain and CSP
- [ ] Confirm there are no framework/CDN/third-party runtime dependencies.
- [ ] Confirm all scripts are ES modules loaded from the same origin.
- [ ] Confirm the response has a CSP with `script-src 'self'`, `connect-src 'self'`, `form-action 'self'`, `frame-ancestors 'none'` and `object-src 'none'`.
- [ ] Test every page under that CSP; chart widths may use the `style-src-attr` exception for validated numeric values, but inline scripts and external script origins must remain blocked.
- [ ] Confirm no inline script, inline event handler, or HTML `style` attribute exists.
- [ ] Confirm no style is injected through HTML attributes; dynamic style properties are set from validated numeric values only.

## Validation runs (Chunks 10–13)

- Add a NOT_NULL rule to a column containing blank and whitespace-only values.
- Run the rules and confirm the result is COMPLETED and shows the score plus
  the per-rule passed/failed counts.
- Add a UNIQUE rule to a column with a repeated value. Confirm every row in
  that repeated group is rejected, including the first occurrence.
- Confirm comparisons are case-sensitive (`ABC` and `abc` are different).
- Confirm blank values are ignored by UNIQUE. Add a separate NOT_NULL rule to
  reject them when required.
- Confirm a row failing two rules counts once in `runs.failed_rows` but gets
  two `rejected_row_details` records.
- Confirm `rule_results` contains one entry per evaluated rule and
  `rejected_rows` contains one parent per distinct failed row.
- Add a valid RANGE rule and confirm inclusive numeric bounds are applied as
  described in the Chunk 11 section below.
- Add a FOREIGN_KEY rule referencing a second dataset owned by the same user.
  Confirm populated values found in the reference column pass and orphaned
  values fail.
- Run the same dataset again and confirm each run gets its own result records.
- Sign in as another account and confirm it cannot start a run on this dataset.


## Chunk 11 — RANGE rule execution

1. Create a dataset with an age column containing `0`, `18`, `120`, `-1`,
   `120.01`, `18.5`, `eighteen`, an empty value and a whitespace-only value.
2. Add a RANGE rule with `min = 0` and `max = 120`, then run validation.
3. Confirm `0`, `18`, `120` and `18.5` pass. Confirm `-1` and `120.01` fail
   with the relevant minimum/maximum reason, and `eighteen` fails as non-numeric.
4. Confirm the empty and whitespace-only cells pass RANGE. Add a NOT_NULL rule
   to the same column and confirm those rows then fail NOT_NULL.
5. Test decimal bounds such as `0.25` to `10.50`; values exactly equal to
   either bound must pass. Test a scientific-notation value such as `1.05e1`.
6. Confirm failed RANGE values appear in the rejected-row details and the
   per-rule failed count; each distinct source row is counted only once in the
   overall failed-row total and score.
7. Add a FOREIGN_KEY rule only after uploading a separate reference dataset.
   Confirm self-references and references to another user's dataset are refused.

## Chunk 12 — FORMAT / EMAIL rule execution

1. Create a CSV column containing `person@example.com`,
   `first.last+tag@sub.example.co.uk`, `a_b@my-domain.io` and a blank value.
2. Add a FORMAT rule to that column and select EMAIL. Run validation; the three
   non-empty addresses should pass and the blank value should be skipped.
3. Test malformed values such as `person@`, `@example.com`, `person@example`,
   `person..name@example.com`, `person@example..com`, `person@@example.com` and
   values with leading/trailing spaces. Each should fail with
   `Value is not a valid email address`.
4. Confirm an EMAIL failure appears in the rejected-row detail and increments
   that rule's failed count. A row failing both FORMAT and NOT_NULL should be
   counted once in the overall failed-row total.
5. Confirm a blank email passes FORMAT by itself. Add NOT_NULL to the same
   column and confirm the blank row fails NOT_NULL.
6. Try a saved FORMAT configuration with a missing format or a value other than
   EMAIL. The server should reject it before creating a RUNNING record.
7. Confirm a FOREIGN_KEY rule is supported when it references a separate
   same-user dataset and an existing unambiguous column.


## Chunk 13 — FOREIGN_KEY rule execution

1. Upload a reference dataset with an `id` column containing `A100`, `B200`,
   a duplicate `A100`, and a blank value. Upload a source dataset with an
   `account_id` column containing `A100`, `B200`, `C300`, a blank and `a100`.
2. On the source dataset, create a FOREIGN_KEY rule with `refDatasetId` set
   to the reference dataset's ID and `refColumn` set to `id`. Run validation.
3. Confirm `A100` and `B200` pass. Confirm `C300` and `a100` fail; the match
   is exact and case-sensitive. Duplicate reference values do not cause errors.
4. Confirm blank and whitespace-only source values are skipped by FOREIGN_KEY.
   Add NOT_NULL to the source column if those values must be required.
5. Upload a reference dataset with no rows (or only missing values) and confirm
   populated source values fail while missing source values still pass.
6. Attempt to create a rule referencing the source dataset itself, another
   user's dataset, a missing dataset, a missing header and an ambiguous
   duplicate header. These configurations must be rejected without exposing
   another user's dataset existence.
7. Confirm every failed source row is stored once in `rejected_rows`, with a
   FOREIGN_KEY detail for each failed row. A source row that also fails
   another rule must still count once in the overall failed-row score.
8. Confirm the same reference dataset/column can be reused by multiple rules
   without changing the results, and repeat a run to verify results are isolated
   by run ID.


## Chunk 14 — Rejected-entry retrieval

1. Run a dataset where at least one source row fails two different rules.
2. Open its report and confirm the rejected-entry table loads automatically.
3. Confirm the same source row appears once per failed rule, with the correct
   rule ID, column, rejected value and reason. Confirm the displayed total is
   the number of row/rule entries, not distinct rejected source rows.
4. Create more than 50 row/rule failures. Confirm Previous/Next changes the
   page, disables at the first/last page and does not repeat entries.
5. Request `page=0`, `pageSize=0` and `pageSize=101`; each should return HTTP 400.
6. Request a page beyond the last page; it should return an empty `rows` list
   and preserve the actual `total`.
7. Sign in as another user and request the run ID directly. Confirm the server
   returns the same generic 404 used for a missing run and does not return the
   row data or count.
8. Request a run that is still RUNNING or has FAILED. Confirm the endpoint
   does not expose partial results.
9. Put text resembling HTML or a script tag in a CSV cell. Confirm the report
   displays it as literal text and does not execute it.


## Chunk 15 — Run history endpoint

1. Sign in and open a dataset with no completed validation runs. Confirm
   `GET /api/datasets/{datasetId}/runs` returns HTTP 200 with `[]` and the
   history page displays its empty state.
2. Run validation twice on an owned dataset. Confirm the response contains
   `runId`, `startedAt` and `score` for both completed runs, newest first.
3. Confirm the history chart shows the runs in chronological order and the
   history table shows the latest run first.
4. Sign in as another user and request the first user's dataset history.
   Confirm the response is the same generic 404 used for a missing dataset.
5. Request the endpoint while signed out. Confirm HTTP 401.
6. Try dataset IDs `0` and `-1`. Confirm HTTP 400.
7. If possible, inspect a RUNNING and a FAILED run; neither should appear in
   the score history.

## Chunk 16 — Full saved report retrieval

1. Sign in, open an owned dataset, add at least two rules and run validation.
   Note the returned `runId` and confirm the report page shows the score, row
   counts and individual rule pass/fail counts.
2. Navigate to Run history, then open the run you just created. Confirm the
   saved report loads with the same score, dates, row totals and per-rule counts
   without starting another validation run.
3. Repeat after archiving one of the rules used by the earlier run. Confirm the
   archived rule remains visible in that older report and is not included in a
   new run.
4. Request `GET /api/runs/{runId}` while signed out. Confirm HTTP 401.
5. Try run IDs `0` and `-1`. Confirm HTTP 400.
6. Sign in as a different user and request the original run ID. Confirm the
   response is the same generic 404 used for a missing run and contains no
   report data.
7. For a run owned by the current user with status `RUNNING`, confirm HTTP 409
   and no partial score/rule data. Repeat with a `FAILED` run and confirm HTTP
   409 with a safe message.
8. Confirm an old completed report still loads after leaving the page and
   returning through History; no new `runs` row should be created by GET.


## Chunk 17 — Final integrated report navigation

1. Open `report.html?datasetId=…` for an owned dataset that already has
   completed runs. Confirm the newest completed report opens automatically.
2. Open the same page for an owned dataset with no completed runs. Confirm the
   empty state appears and the user can navigate to Rules.
3. Open `report.html?datasetId=…&runId=…` for an older run. Confirm that exact
   saved report opens even when newer runs exist.
4. Start a run from the Report page. Confirm the URL now contains the new
   `runId`; refresh and confirm the same run is reopened without a new run
   record being created.
5. Compare Dashboard latest score, History chart/table and Report score for
   the same most recent run. All should show the API's stored score.
6. Archive a rule used by a previous completed run. Confirm its result stays
   visible in the old report and the archived rule is not used by a new run.
7. Repeat the profile, rules, history, saved-report and rejected-entry direct
   URL checks with a second account. Confirm no data belonging to the first
   account is returned.


## Repeatable frontend source check (Windows)

From the project root, run:

```powershell
powershell -ExecutionPolicy Bypass -File .\tools\check-frontend.ps1
```

This checks JavaScript syntax, confirms page modules do not call `fetch`
directly, looks for unsafe DOM/dynamic-code APIs, and checks that HTML files
do not use inline event handlers or `style` attributes. It does not test the
backend, database, cookies, or browser rendering.


## Date rule checks

1. Create a `FORMAT` rule on a date column with `DATE`; confirm `2024-02-29`
   passes and `2023-02-29`, `2024-13-01`, `2024-04-31` and `31/12/2024` fail.
2. Create a `DATE_RANGE` rule with inclusive bounds such as `2024-01-01` and
   `2024-12-31`; confirm both boundary values pass, while `2023-12-31` and
   `2025-01-01` fail.
3. Confirm impossible dates (including `0000-01-01`), malformed populated values and out-of-range values fail `DATE_RANGE`, while null/blank values
   are skipped. Add a separate `NOT_NULL` rule if date values are mandatory.
4. Attempt reversed, missing, malformed or impossible date bounds and confirm
   the rule definition is rejected before a validation run is created.
5. Submit an unsupported `format` such as `REGEX` and confirm it is rejected;
   the API must never accept caller-provided regular expressions.


## Chunks 20 and 21 — clean data and downloads

1. Upload a CSV, add a few rules, click **Run rules now**.
2. Under **Clean rows**, check the page shows "… clean rows" equal to
   "Rows checked" minus "Rejected rows", and that no row number in the clean
   table also appears in the rejected table.
3. Use **Next**/**Previous** on the clean table.
4. Click **Download clean CSV**. Open it in Excel/Numbers: the headers match the
   upload, rejected rows are missing, and a cell such as `=1+1` shows as text
   (`'=1+1`), not `2`.
5. Click **Download PDF report**. The score, totals and rule table match the
   page; rejected rows are listed.
6. Log in as a second user and open `/api/runs/<first user's runId>/clean.csv`
   and `/report.pdf`: both must return 404 (not the file).
7. Log out and open the same URLs: 401.
