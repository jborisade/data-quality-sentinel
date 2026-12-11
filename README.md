# Data Quality Sentinel

This project combines the team's Spring Boot/MySQL backend submission with the
Phase A–D frontend.

## Frontend

The frontend is in `src/main/resources/static`.

- Open `http://localhost:8080/index.html` when Spring Boot is running.
- The frontend is set to use the live backend (`USE_MOCK = false` in
  `static/js/config.js`).
- Login uses Spring Security form login: the frontend submits URL-encoded
  `email` and `password` fields to `POST /login`.
- Registration submits URL-encoded `email` and `password` fields to
  `POST /register`.
- Spring Security protects registration, login and logout with CSRF. `GET /csrf`
  issues an `XSRF-TOKEN` cookie; the frontend sends it as `X-XSRF-TOKEN` on
  state-changing requests. New and duplicate valid registration requests use
  the same public response, so the registration page does not disclose whether
  An address already exists.
- Spring Security sends an enforcing Content-Security-Policy header. Scripts,
  styles and API connections are same-origin. A separate `style-src-attr`
  exception permits the chart's validated numeric width values; inline scripts,
  objects and framing are blocked.
- Passwords are stored as BCrypt hashes (new hashes use strength 12). The server
  enforces a minimum of 8 characters and the BCrypt 72-byte input limit.
- Sessions are server-side, use an HttpOnly `JSESSIONID` cookie, rotate the
  session ID after login, and use SameSite=Lax. The CSRF cookie is readable by
  same-origin JavaScript by design.
- Set `APP_COOKIE_SECURE=true` when deployed over HTTPS. Leave it unset for
  local `http://localhost` development.
- `GET /api/me` returns the signed-in email address for the page header.
- Dataset listing (`GET /api/datasets`) and dataset profiling
  (`GET /api/datasets/{datasetId}/profile`) are connected to the live backend.
  Profiling reports null/distinct counts, numeric/text/unknown type detection
  and numeric min/max values. The rules page creates, lists and archives rules
  of all 12 rule types (see "Quality rules (Chunk 18)" below). Validation runs,
  rejected entries, run history, saved reports, the clean-data preview and the
  CSV and PDF downloads are all connected to the live backend.
- For frontend-only testing, set `USE_MOCK = true` in `static/js/config.js`
  and use VS Code Live Server. Mock mode does not test real authentication.

## Backend

The backend uses Spring Boot, Spring Security, JDBC and MySQL.

Before starting it:

1. Install Java 17 or newer.
2. Create a MySQL database named `data_quality_sentinel`.
3. Set the `DB_PASSWORD` environment variable.
4. The normal application database defaults to `localhost:3306` with username
   `root`. You can override these connection details with `DB_HOST`, `DB_PORT`,
   and `DB_USERNAME`; confirm the active URL in
   `src/main/resources/application.properties`.

On Windows:

```powershell
$env:DB_PASSWORD = "your-mysql-password"
.\mvnw.cmd spring-boot:run
```

On macOS/Linux:

```bash
export DB_PASSWORD="your-mysql-password"
./mvnw spring-boot:run
```

On macOS, use `./mvnw` (not `mvnw.cmd`) and put no spaces around `=` in the
`export` line. If you get "permission denied", run `chmod +x mvnw` once. Start
the app from Terminal rather than VS Code's Run button.

When the app is ready, Terminal prints:

```text
App running at: http://localhost:8080
```

Cmd+click (Mac) or Ctrl+click (Windows) the link to open the app (Chunk 22).

## Datasets dashboard

`index.html` is the home page after login. It shows:

- **Summary cards:** Total datasets, Total rows, Average quality score (the
  average of each dataset's latest score; `N/A` when nothing is scored yet), and
  Not yet scored (datasets with no completed run).
- **Quality filter:** a dropdown with All datasets, Good quality (latest score
  80% or higher), Needs attention (below 80%) and has not yet scored. The 80%
  threshold is `SCORE_WARN_BELOW` in `static/js/config.js`.
- **Sort Z-A / Sort A-Z:** sorts the table by dataset name; the button label
  switches each time it is pressed.
- **Upload CSV:** opens the upload page.
- **Datasets table:** name (links to the profile), rows, latest score, a trend
  sparkline of the last 8 runs, and actions.

The latest score comes from `GET /api/datasets` (`latestScore`, read from the
newest completed run in `DatasetRepository`). Filtering and sorting run in the
browser on data the user already owns, so they add no new endpoint.

## Integration documents

- `CONTRACT.md` — shared frontend/backend API contract.
- `INTEGRATION.md` — integration guidance from the frontend phase.
- `INTEGRATION_STATUS.md` — what has been merged and what is still missing.
- `MANUAL_TEST.md` — frontend manual test checklist.
- `SECURITY_TEST_PLAN.md` — Person 1 authentication, session, CSRF and ownership tests.
- `PEER_TEST_LOG.md` — Thursday peer-testing triage, brief-category mapping,
  fixes, known limitations and retest status.
- `CHUNK_10_BASIC_RULE_EXECUTION.md` — NOT_NULL and UNIQUE execution.
- `CHUNK_11_RANGE_RULE_EXECUTION.md` — inclusive numeric RANGE execution.
- `CHUNK_12_FORMAT_EMAIL.md` — practical FORMAT/EMAIL validation.
- `CHUNK_13_FOREIGN_KEY_EXECUTION.md` — same-user reference lookup and FOREIGN_KEY execution.
- `CHUNK_5_RULE_MODEL.md` — the fixed quality-rule types, parameter shapes, storage mapping and validation decisions.
- `CHUNK_6_RULE_CRUD.md` — authenticated rule creation/retrieval, ownership checks and manual test cases.
- `CHUNK_7_RULE_DELETION.md` — the original delete action and the Chunk 9 soft-delete correction.
- `CHUNK_8_VALIDATION_DESIGN.md` — scoring, rule semantics, rejected-entry storage and validation-engine contract.
- `CHUNK_9_RUN_FOUNDATION.md` — run creation, active-rule snapshots, status transitions and the soft-delete migration.
- `CHUNK_14_REJECTED_ROW_RETRIEVAL.md` to `CHUNK_17_FINAL_INTEGRATION.md` — rejected entries, run history, saved reports and final integration.
- `CHUNK_18_QUALITY_RULES.md` — the expanded rule set: one class per rule, `RuleFactory`, `RuleSettings` and the security evidence table.
- `CHUNK_20_CLEAN_DATA_PREVIEW_AND_CSV.md` — clean-row preview and clean CSV download.
- `CHUNK_21_PDF_REPORT_DOWNLOAD.md` — PDF report download (OpenPDF).
- `CHUNK_22_STARTUP_LINK.md` — the clickable "App running at" link in Terminal.

Read `INTEGRATION_STATUS.md` before setting `USE_MOCK = false`.

## Profiling verification (Chunk 4)

`CHUNK_4_PROFILE_VERIFICATION.md` documents automated regression checks and a
50,000-row CSV fixture for end-to-end MySQL/profile testing. The fixture can be
regenerated with `py .\\tools\\generate_profile_chunk4_sample.py`.


## Quality rules (Chunks 5–9)

Chunks 5–9 started with six fixed rule types (`NOT_NULL`, `UNIQUE`, `RANGE`,
`DATE_RANGE`, `FORMAT` and `FOREIGN_KEY`). Chunk 18 expanded this to 12 types;
See the next section. Users still cannot submit SQL. The live rules API can
create and list active rules. Its DELETE route archives a rule (`is_active =
FALSE`) Rather than physically deleting it, historical results are retained.

## Quality rules (Chunk 18)

The rule engine in the `rules` package has one final class per rule, built by
`RuleFactory` from the saved settings. Each rule checks one row
(`String check(List<String> row)`) and returns a failure message or nothing;
Rules contain no SQL (repositories hold the JdbcTemplate code). Values are
trimmed first, so extra spaces in messy CSVs don't cause false failures.

| Rule type | What it checks | Settings |
|---|---|---|
| `NOT_NULL` | Value is not empty | none |
| `UNIQUE` | No duplicates in the column | none |
| `DATA_TYPE` | Value is a NUMBER, INTEGER, DATE or BOOLEAN | `dataType` |
| `RANGE` | Number is between min and max (inclusive, `BigDecimal`) | `min`, `max` |
| `LENGTH` | Text length is between limits | `minLength`, `maxLength` |
| `FORMAT` | Fixed formats such as EMAIL and ISO DATE | `format` |
| `PATTERN` | Value matches a pattern | `pattern` or `regex` |
| `ALLOWED_VALUES` | Value is in a fixed list | `values` |
| `DATE` | Value is a real date, optionally not in the future | `format`, `notInFuture` |
| `DATE_RANGE` | Date is between two dates | `minDate`, `maxDate` |
| `CROSS_COLUMN` | Compares two columns (e.g. end date after start date) | `otherColumn`, `operator` |
| `FOREIGN_KEY` | Value exists in a column of another dataset you own | `refDatasetId`, `refColumn` |

`RuleSettings` rejects missing or unexpected settings before a rule is saved.
A custom regex is limited to 200 characters and a step limit, so a bad pattern
cannot freeze the server (ReDoS). Blank values are skipped by every rule except
`NOT_NULL`. See `CHUNK_18_QUALITY_RULES.md`.

## Validation design and run foundation (Chunks 8–9)

Chunk 8 defines the row-based score and rejected-entry semantics. Chunk 9 adds
owner-checked run creation, active-rule snapshots, the RUNNING/COMPLETED/FAILED
state foundation, an actual raw-row-count guard, and the soft-delete migration.
Chunk 10 adds NOT_NULL and UNIQUE execution, Chunk 11 adds RANGE execution,
and Chunk 12 adds FORMAT/EMAIL execution. Chunk 13 adds ownership-checked,
case-sensitive FOREIGN_KEY execution against another same-user dataset. The
endpoint synchronously returns the completed report.


## Range validation (Chunk 11)

The validation engine now supports `RANGE` rules alongside `NOT_NULL` and
`UNIQUE`. Bounds are inclusive and comparisons use `BigDecimal`, not floating
point. Non-empty non-numeric values fail; missing values are skipped unless a
separate `NOT_NULL` rule is active. See `CHUNK_11_RANGE_RULE_EXECUTION.md` for
examples and the manual test checklist.


## Email format validation (Chunk 12)

The validation engine supports `FORMAT` with the fixed `EMAIL` and `DATE`
formats. EMAIL accepts a practical ASCII email syntax subset and does not claim
complete RFC compliance. DATE accepts strict real calendar dates in
`YYYY-MM-DD` form. Both skip missing values; use `NOT_NULL` when a value is
required. `DATE_RANGE` adds inclusive, typed ISO date bounds. See
`CHUNK_12_FORMAT_EMAIL.md` and the date-rule checks in `MANUAL_TEST.md`.


## Foreign-key validation (Chunk 13)

The engine now supports `FOREIGN_KEY` rules. A populated source value must
match a non-missing value in the configured column of a different dataset
owned by the same user. Matching is exact and case-sensitive; reference
duplicates are allowed, and missing source values are skipped. The backend
rechecks ownership and reference-column existence before run creation and
during execution, then loads reference keys in 1,000-row batches. See
`CHUNK_13_FOREIGN_KEY_EXECUTION.md` for the behaviour and manual test steps.


## Rejected entries (Chunk 14)

The report now retrieves rejected row/rule failures through the authenticated,
paginated `GET /api/runs/{runId}/rejected` endpoint. Results are limited to
completed runs owned by the current user. See `CHUNK_14_REJECTED_ROW_RETRIEVAL.md`
for the response shape and manual test steps.


## Chunk 15 — Run history

`GET /api/datasets/{datasetId}/runs` now returns the current user's completed
run summaries, newest first. The history page's existing API integration now
uses this endpoint for its trend chart and run table. Owned datasets with no
completed runs return an empty list; missing or non-owned datasets return a
generic 404. No schema migration is needed. See `CHUNK_15_RUN_HISTORY.md`.
## Chunk 16 — Reopening saved reports

The History page's existing report links now work with the live
`GET /api/runs/{runId}` endpoint. It returns the persisted report summary and
per-rule counts for completed runs owned by the signed-in user. Archived rules
are kept in historical reports. Owned RUNNING/FAILED attempts return HTTP 409
without partial data; missing or non-owned runs return a generic 404. No schema
migration is required. See `CHUNK_16_FULL_REPORT_RETRIEVAL.md`.


## Final integration (Chunk 17)

The Report page now opens the latest completed report when it receives only a
`datasetId`, and preserves the selected `runId` in the URL so refreshing the
page reopens the same saved report. The project now has the planned endpoint
and page implementations for upload, profiling, the fixed quality-rule set, validation,
rejected entries, run history and saved reports. See
`CHUNK_17_FINAL_INTEGRATION.md` for the final smoke test and the remaining
local verification steps. On Windows, rerun the JavaScript/static checks with
`powershell -ExecutionPolicy Bypass -File .\tools\check-frontend.ps1`.


## Clean data preview and CSV download (Chunk 20)

After a completed run, the Report page shows a paginated preview of the clean
rows (rows with no rejected entry) and a **Download clean CSV** button
(`GET /api/runs/{runId}/clean` and `/clean.csv`). The CSV keeps the original
headers and protects against CSV/formula injection. See
`CHUNK_20_CLEAN_DATA_PREVIEW_AND_CSV.md`.

## PDF report download (Chunk 21)

**Download PDF report** (`GET /api/runs/{runId}/report.pdf`) saves the run's
score, totals, per-rule results and the first 200 rejected entries as a PDF,
built with OpenPDF 2.0.5 from the saved run, so it always matches the
on-screen report. See `CHUNK_21_PDF_REPORT_DOWNLOAD.md`.

## Startup link (Chunk 22)

`config/StartupLink` prints `App running at: http://localhost:<port>` once the
app is ready, using the port the server really opened. See
`CHUNK_22_STARTUP_LINK.md`.

## Automated tests and isolated MySQL test database

Spring context tests use the `test` profile and connect to a separate database
called `data_quality_sentinel_test`. The test JDBC URL fixes that database name
so setting the connection environment variables cannot redirect these tests to
the normal `data_quality_sentinel` database. Pure service/model unit tests do not
load the Spring application context and do not need MySQL.

### 1. Create the test database

Start your local MySQL server, then create the dedicated test database once:

```sql
CREATE DATABASE IF NOT EXISTS data_quality_sentinel_test
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;
```

The MySQL account used by the tests must have permission to create, alter, and
read/write tables in `data_quality_sentinel_test`. For example, an administrator
can grant privileges to the account you intend to use:

```sql
GRANT ALL PRIVILEGES ON data_quality_sentinel_test.* TO 'root'@'localhost';
FLUSH PRIVILEGES;
```

Adjust the account and host in the GRANT statement to match your MySQL setup.
Do not grant test permissions on the production database merely to run tests.

### 2. Set database connection environment variables

The test profile uses the same connection variables as the normal application:

- `DB_HOST` (default: `localhost`)
- `DB_PORT` (default: `3306`)
- `DB_USERNAME` (default: `root`)
- `DB_PASSWORD` (required; the password for that MySQL account)

On Windows PowerShell:

```powershell
$env:DB_HOST = "localhost"
$env:DB_PORT = "3306"
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = "your-mysql-password"
.\mvnw.cmd test
```

On macOS/Linux:

```bash
export DB_HOST="localhost"
export DB_PORT="3306"
export DB_USERNAME="root"
export DB_PASSWORD="your-mysql-password"
./mvnw test
```

### 3. How the isolation works

- `src/test/resources/application-test.properties` points to
  `data_quality_sentinel_test`; it does not inherit the production database name.
- `@ActiveProfiles("test")` is applied to Spring context-loading test classes,
  including the full `@SpringBootTest` and the `@WebMvcTest` slice.
- `schema.sql` contains only idempotent `CREATE TABLE IF NOT EXISTS` statements.
  It no longer contains a hardcoded `USE` statement; MySQL selects the database
  from the profile's JDBC URL.
- `spring.sql.init.mode=always` runs the schema script against the selected test
  database. The application's idempotent JDBC startup schema checks then run
  against that same database.
- Tests that do not load a Spring context remain ordinary fast unit tests and
  are not forced to connect to MySQL.

For an extra safety check, the test profile URL should resolve to
`jdbc:mysql://<host>:<port>/data_quality_sentinel_test` before running tests.
Do not change the fixed database name in `application-test.properties` to
`data_quality_sentinel`.


## Thursday peer-testing triage

`PEER_TEST_LOG.md` records each finding or review observation against the six
security categories in the brief, the fix or known limitation, and the retest
status. The supplied peer-testing material contained checklists rather than
named peer observations; the log labels source-review discoveries separately
and does not attribute them to an unnamed reviewer.


## Starter data pack evaluation — customers and orders

### Data availability and evidence boundary

**The original `customers.csv` and `orders.csv` starter files were not present in the supplied workspace or project archive when this section was prepared.** A recursive file check found only the profiling test fixtures (`PROFILE_CHUNK2_SAMPLE.csv`, `PROFILE_CHUNK3_SAMPLE.csv`, and `PROFILE_CHUNK4_50000.csv`); these are not the requested customer/order starter pack.

The frontend's `src/main/resources/static/js/mock-data.js` does contain a **synthetic demonstration model** named `customers.csv` and `orders.csv`, with example column profiles and mock rule definitions. The file explicitly states that all its data are synthetic and its scores are invented. Its example row counts, rejected counts, sample values and runs must therefore **not** be reported as results from the real starter pack. The rule candidates below are transcribed from that synthetic model only; confirm the actual CSV headers and the coursework/answer-key business constraints before creating them.

To complete the real evaluation, place the provided files in a local folder such as `starter-data/` (do not commit sensitive real-world data unless permitted), then upload the original files through the live application. Record the actual dataset IDs, row counts, headers and run IDs in the table below. No upload or validation run has been claimed as completed in this workspace because the source CSVs and a live MySQL-backed application instance were not available here.

### Provisional rule plan

The target column names and bounds in this table are **provisional candidates from the synthetic UI model**. First upload each real CSV and check its dataset profile. Only configure a row where the target header exists exactly as written and the stated range is appropriate to the starter pack's brief. Rule result counts intentionally remain blank until real runs have executed.

| Dataset | Candidate rule | Target column | Parameters | Intended planted fault to detect | Rejected rows (live run) | Caught / Missed (vs Error Log) |
|---|---|---|---|---|---:|---|
| customers | `NOT_NULL` | `email` | `{}` | Missing, empty or whitespace-only email | Pending real run | Pending answer-key error log |
| customers | `FORMAT` | `email` | `{"format":"EMAIL"}` | Malformed email syntax | Pending real run | Pending answer-key error log |
| customers | `RANGE` | `age` | `{"min":0,"max":120}` | Negative or above-range age values; confirm the upper bound is appropriate for this dataset | Pending real run | Pending answer-key error log |
| customers | `UNIQUE` | `customer_id` | `{}` | Duplicate customer identifiers | Pending real run | Pending answer-key error log |
| customers | `FORMAT` | `signup_date` | `{"format":"DATE"}` | Invalid or impossible ISO calendar dates | Pending real run | Pending answer-key error log |
| customers | `DATE_RANGE` | `signup_date` | `{"minDate":"<approved earliest YYYY-MM-DD>","maxDate":"<approved latest YYYY-MM-DD>"}` | Dates outside the approved customer signup period, including future dates if the maximum is set appropriately | Pending real run | Pending answer-key error log |
| orders | `NOT_NULL` | `order_id` | `{}` | Missing, empty or whitespace-only order identifiers | Pending real run | Pending answer-key error log |
| orders | `RANGE` | `amount` | `{"min":0,"max":10000}` | Negative or above-range amounts; confirm the 10,000 upper bound against the brief | Pending real run | Pending answer-key error log |
| orders | `FORMAT` | `order_date` | `{"format":"DATE"}` | Invalid or impossible ISO calendar dates | Pending real run | Pending answer-key error log |
| orders | `DATE_RANGE` | `order_date` | `{"minDate":"<approved earliest YYYY-MM-DD>","maxDate":"<approved latest YYYY-MM-DD>"}` | Dates outside the approved order period, including future dates if the maximum is set appropriately | Pending real run | Pending answer-key error log |
| orders | `FOREIGN_KEY` | `customer_id` | `{"refDatasetId":"<customers dataset ID>","refColumn":"customer_id"}` | Order rows referencing a customer ID absent from the uploaded customers dataset | Pending real run | Pending answer-key error log |

**Important counting rule:** the report's per-rule `failed` value counts rows rejected by that individual rule. A source row failing two rules is counted once in the run's overall `failedRows`, but contributes to both per-rule counts and has two rejected-row detail entries. Do not add per-rule failures and call that the overall number of rejected rows.

### Rule support and fault gaps

The backend rule model is fixed to six rule types: `NOT_NULL`, `UNIQUE`, numeric `RANGE`, `DATE_RANGE`, `FORMAT` (`EMAIL` or `DATE`) and `FOREIGN_KEY`. The date support was added because the synthetic profile model includes `signup_date` and `order_date`, while the original rule set could not distinguish impossible calendar dates or dates outside an approved period. The actual starter CSV files are still absent, so confirm these headers and date constraints before applying the provisional rules. Their behaviour matters when comparing against the answer key:

- `NOT_NULL` rejects null, empty and whitespace-only values.
- `UNIQUE` compares exact, case-sensitive values. Missing values are ignored by `UNIQUE`, so pair it with `NOT_NULL` when the key must be present. Every occurrence in a duplicated group is rejected.
- `RANGE` is an inclusive numeric range using decimal-safe comparisons. Missing values are skipped; non-empty non-numeric values fail. It remains numeric-only.
- `FORMAT` supports the practical ASCII `EMAIL` syntax subset and strict `DATE` values in `YYYY-MM-DD` form. Date parsing uses calendar validation, so impossible dates such as `2023-02-29`, month 13, day 31 in April and year `0000` fail. Missing values are skipped; pair with `NOT_NULL` when presence is required. EMAIL does not verify mailbox existence or deliverability and is not a complete RFC parser.
- `DATE_RANGE` accepts two required `minDate` and `maxDate` string parameters in strict `YYYY-MM-DD` form. Bounds are inclusive and must be real Gregorian calendar dates from year `0001` onwards, in ascending order. Populated malformed dates and valid dates outside the inclusive bounds fail; missing values are skipped, so pair with `NOT_NULL` where required. This is the supported way to flag future dates: choose an approved maximum date based on the dataset's business rules rather than silently assuming today's date.
- `FOREIGN_KEY` checks one source column against one column in another dataset owned by the same user. Matching is exact and case-sensitive. Missing source values are skipped unless a separate `NOT_NULL` rule is added.

Fault types that the present rule model still cannot directly express include arbitrary pattern checks for telephone numbers or postcodes, allowed-value/category lists, case-insensitive or whitespace-normalised uniqueness, composite/multi-column keys, and cross-field/business calculations (for example, comparing two dates or checking an order total against quantity and unit price). Record any such answer-key errors as **Missed — rule type unavailable** rather than implying that a supported rule should catch them. They may require a future fixed rule type or preprocessing step. No user-supplied regex or SQL is accepted.

### Live upload and validation procedure

1. **Use the real backend.** Confirm `USE_MOCK = false` in `src/main/resources/static/js/config.js` (it is currently `false`). Mock mode is not suitable for evidence because it generates synthetic profiles, rows and results.
2. **Start MySQL and the application.** Create/use the normal `data_quality_sentinel` database as described earlier in this README, set `DB_PASSWORD` (and `DB_HOST`, `DB_PORT`, `DB_USERNAME` if needed), then run `./mvnw spring-boot:run` or `\.\mvnw.cmd spring-boot:run` on Windows.
3. **Sign in** at `http://localhost:8080/login.html` using the test/demo account you are authorised to use. Use one account for both datasets so the foreign-key rule can reference the customers dataset; cross-user references are deliberately rejected.
4. **Upload `customers.csv` first** from `upload.html`. Record the dataset ID, displayed row count and exact headers. Open its profile and confirm the candidate columns and types before adding rules.
5. **Upload `orders.csv` second.** Record its dataset ID, row count and headers. Check that `customer_id` is present in both files before configuring the foreign-key rule.
6. **Create only applicable rules** from the Rules page. The underlying API is `POST /api/datasets/{datasetId}/rules`; the request bodies are the `type`, `column` and `params` shown above. The UI sends the required CSRF token. For `FOREIGN_KEY`, replace `<customers dataset ID>` with the actual ID returned by the customers upload.
7. **Run customers and orders separately** from the Rules/Report page. The synchronous endpoint is `POST /api/datasets/{datasetId}/runs`. Save each returned `runId`, `totalRows`, `failedRows`, `score` and the per-rule `rules[].failed` counts. Check that each run reports `status: COMPLETED` before using its results.
8. **Inspect the saved report and rejected rows.** Use `GET /api/runs/{runId}` for the report and `GET /api/runs/{runId}/rejected?page=1&pageSize=50` for rejected row/rule details. Further pages can be retrieved by increasing `page`. Run history is available at `GET /api/datasets/{datasetId}/runs`.
9. **Compare with the answer key only when it is supplied.** Match each answer-key fault by row, column and fault type. Mark `Caught` only when the applicable rule's rejection evidence corresponds to the answer-key item; mark `Missed` when no configured rule catches it; use `Partial` when only some instances are caught. Add an explanation for every miss.

### Results to fill after live runs

| Dataset | Actual filename / dataset ID | Actual rows / columns | Run ID | Overall failed rows | Quality score | Screenshot evidence path |
|---|---|---:|---:|---:|---:|---|
| customers | Pending upload | Pending upload | Pending run | Pending run | Pending run | `docs/screenshots/starter-data-pack/customers-profile.png` and `customers-report.png` |
| orders | Pending upload | Pending upload | Pending run | Pending run | Pending run | `docs/screenshots/starter-data-pack/orders-profile.png` and `orders-report.png` |

**Answer-key comparison log (complete when the answer-key error log arrives):**

| Error-log reference / row | Dataset | Column | Expected fault | Matching rule | Observed rejection / reason | Caught / Missed / Partial | Notes |
|---|---|---|---|---|---|---|---|
| Pending answer-key error log | Pending | Pending | Pending | Pending | Pending live run | Pending | Pending |

**Screenshot placeholders:** create `docs/screenshots/starter-data-pack/` and add the actual screenshots after the live run. Capture (1) each dataset profile showing headers and row count, (2) the configured rules for each dataset, (3) each completed run report showing total/per-rule counts and score, and (4) at least one rejected-row page for each dataset. Add a further screenshot if the foreign-key rejection needs to be shown separately. No screenshot is included yet because no real starter pack has been uploaded or run in this workspace.

### Application implementation notes

- `RuleDefinitionValidator` and `RuleParameters` validate the fixed rule contract and accepted parameters.
- `QualityRuleService` checks that the source dataset, reference dataset and referenced column belong to / exist for the authenticated user before saving a rule.
- `ValidationRunService` rechecks reference ownership and configuration before creating a run and again during execution. It executes all 12 rule types described above.
- The repository does not contain a separate `RunReportService.java`: saved report retrieval is implemented by `ValidationRunService.getRunReportForUser(...)` and exposed by `RunReportController`.
- `RejectedRowService` returns paginated rejected row/rule details only for completed runs owned by the signed-in user.
# Data Quality Sentinel

This project combines the team's Spring Boot/MySQL backend submission with the
Phase A–D frontend.

## Frontend

The frontend is in `src/main/resources/static`.

- Open `http://localhost:8080/index.html` when Spring Boot is running.
- The frontend is set to use the live backend (`USE_MOCK = false` in
  `static/js/config.js`).
- Login uses Spring Security form login: the frontend submits URL-encoded
  `email` and `password` fields to `POST /login`.
- Registration submits URL-encoded `email` and `password` fields to
  `POST /register`.
- Spring Security protects registration, login and logout with CSRF. `GET /csrf`
  issues an `XSRF-TOKEN` cookie; the frontend sends it as `X-XSRF-TOKEN` on
  state-changing requests. New and duplicate valid registration requests use
  the same public response so the registration page does not disclose whether
  an address already exists.
- Spring Security sends an enforcing Content-Security-Policy header. Scripts,
  styles and API connections are same-origin. A separate `style-src-attr`
  exception permits the chart's validated numeric width values; inline scripts,
  objects and framing are blocked.
- Passwords are stored as BCrypt hashes (new hashes use strength 12). The server
  enforces a minimum of 8 characters and the BCrypt 72-byte input limit.
- Sessions are server-side, use an HttpOnly `JSESSIONID` cookie, rotate the
  session ID after login, and use SameSite=Lax. The CSRF cookie is readable by
  same-origin JavaScript by design.
- Set `APP_COOKIE_SECURE=true` when deployed over HTTPS. Leave it unset for
  local `http://localhost` development.
- `GET /api/me` returns the signed-in email address for the page header.
- Dataset listing (`GET /api/datasets`) and dataset profiling
  (`GET /api/datasets/{datasetId}/profile`) are connected to the live backend.
  Profiling reports null/distinct counts, numeric/text/unknown type detection
  and numeric min/max values. The rules page creates, lists and archives rules
  of all 12 rule types (see "Quality rules (Chunk 18)" below). Validation runs,
  rejected entries, run history, saved reports, the clean-data preview and the
  CSV and PDF downloads are all connected to the live backend.
- For frontend-only testing, set `USE_MOCK = true` in `static/js/config.js`
  and use VS Code Live Server. Mock mode does not test real authentication.

## Backend

The backend uses Spring Boot, Spring Security, JDBC and MySQL.

Before starting it:

1. Install Java 17 or newer.
2. Create a MySQL database named `data_quality_sentinel`.
3. Set the `DB_PASSWORD` environment variable.
4. The normal application database defaults to `localhost:3306` with username
   `root`. You can override these connection details with `DB_HOST`, `DB_PORT`,
   and `DB_USERNAME`; confirm the active URL in
   `src/main/resources/application.properties`.

On Windows:

```powershell
$env:DB_PASSWORD = "your-mysql-password"
.\mvnw.cmd spring-boot:run
```

On macOS/Linux:

```bash
export DB_PASSWORD="your-mysql-password"
./mvnw spring-boot:run
```

On macOS, use `./mvnw` (not `mvnw.cmd`) and put no spaces around `=` in the
`export` line. If you get "permission denied", run `chmod +x mvnw` once. Start
the app from Terminal rather than VS Code's Run button.

When the app is ready, Terminal prints:

```text
App running at: http://localhost:8080
```

Cmd+click (Mac) or Ctrl+click (Windows) the link to open the app (Chunk 22).

## Datasets dashboard

`index.html` is the home page after login. It shows:

- **Summary cards:** Total datasets, Total rows, Average quality score (the
  average of each dataset's latest score; `N/A` when nothing is scored yet) and
  Not yet scored (datasets with no completed run).
- **Quality filter:** a dropdown with All datasets, Good quality (latest score
  80% or higher), Needs attention (below 80%) and Not yet scored. The 80%
  threshold is `SCORE_WARN_BELOW` in `static/js/config.js`.
- **Sort Z-A / Sort A-Z:** sorts the table by dataset name; the button label
  switches each time it is pressed.
- **Upload CSV:** opens the upload page.
- **Datasets table:** name (links to the profile), rows, latest score, a trend
  sparkline of the last 8 runs, and actions.

The latest score comes from `GET /api/datasets` (`latestScore`, read from the
newest completed run in `DatasetRepository`). Filtering and sorting run in the
browser on data the user already owns, so they add no new endpoint.

## Integration documents

- `CONTRACT.md` — shared frontend/backend API contract.
- `INTEGRATION.md` — integration guidance from the frontend phase.
- `INTEGRATION_STATUS.md` — what has been merged and what is still missing.
- `MANUAL_TEST.md` — frontend manual test checklist.
- `SECURITY_TEST_PLAN.md` — Person 1 authentication, session, CSRF and ownership tests.
- `PEER_TEST_LOG.md` — Thursday peer-testing triage, brief-category mapping,
  fixes, known limitations and retest status.
- `CHUNK_10_BASIC_RULE_EXECUTION.md` — NOT_NULL and UNIQUE execution.
- `CHUNK_11_RANGE_RULE_EXECUTION.md` — inclusive numeric RANGE execution.
- `CHUNK_12_FORMAT_EMAIL.md` — practical FORMAT/EMAIL validation.
- `CHUNK_13_FOREIGN_KEY_EXECUTION.md` — same-user reference lookup and FOREIGN_KEY execution.
- `CHUNK_5_RULE_MODEL.md` — the fixed quality-rule types, parameter shapes, storage mapping and validation decisions.
- `CHUNK_6_RULE_CRUD.md` — authenticated rule creation/retrieval, ownership checks and manual test cases.
- `CHUNK_7_RULE_DELETION.md` — the original delete action and the Chunk 9 soft-delete correction.
- `CHUNK_8_VALIDATION_DESIGN.md` — scoring, rule semantics, rejected-entry storage and validation-engine contract.
- `CHUNK_9_RUN_FOUNDATION.md` — run creation, active-rule snapshots, status transitions and the soft-delete migration.
- `CHUNK_14_REJECTED_ROW_RETRIEVAL.md` to `CHUNK_17_FINAL_INTEGRATION.md` — rejected entries, run history, saved reports and final integration.
- `CHUNK_18_QUALITY_RULES.md` — the expanded rule set: one class per rule, `RuleFactory`, `RuleSettings` and the security evidence table.
- `CHUNK_20_CLEAN_DATA_PREVIEW_AND_CSV.md` — clean-row preview and clean CSV download.
- `CHUNK_21_PDF_REPORT_DOWNLOAD.md` — PDF report download (OpenPDF).
- `CHUNK_22_STARTUP_LINK.md` — the clickable "App running at" link in Terminal.

Read `INTEGRATION_STATUS.md` before setting `USE_MOCK = false`.

## Profiling verification (Chunk 4)

`CHUNK_4_PROFILE_VERIFICATION.md` documents automated regression checks and a
50,000-row CSV fixture for end-to-end MySQL/profile testing. The fixture can be
regenerated with `py .\\tools\\generate_profile_chunk4_sample.py`.


## Quality rules (Chunks 5–9)

Chunks 5–9 started with six fixed rule types (`NOT_NULL`, `UNIQUE`, `RANGE`,
`DATE_RANGE`, `FORMAT` and `FOREIGN_KEY`). Chunk 18 expanded this to 12 types;
see the next section. Users still cannot submit SQL. The live rules API can
create and list active rules. Its DELETE route archives a rule (`is_active =
FALSE`) rather than physically deleting it, so historical results are retained.

## Quality rules (Chunk 18)

The rule engine in the `rules` package has one final class per rule, built by
`RuleFactory` from the saved settings. Each rule checks one row
(`String check(List<String> row)`) and returns a failure message or nothing;
rules contain no SQL (repositories hold the JdbcTemplate code). Values are
trimmed first, so extra spaces in messy CSVs don't cause false failures.

| Rule type | What it checks | Settings |
|---|---|---|
| `NOT_NULL` | Value is not empty | none |
| `UNIQUE` | No duplicates in the column | none |
| `DATA_TYPE` | Value is a NUMBER, INTEGER, DATE or BOOLEAN | `dataType` |
| `RANGE` | Number is between min and max (inclusive, `BigDecimal`) | `min`, `max` |
| `LENGTH` | Text length is between limits | `minLength`, `maxLength` |
| `FORMAT` | Fixed formats such as EMAIL and ISO DATE | `format` |
| `PATTERN` | Value matches a pattern | `pattern` or `regex` |
| `ALLOWED_VALUES` | Value is in a fixed list | `values` |
| `DATE` | Value is a real date, optionally not in the future | `format`, `notInFuture` |
| `DATE_RANGE` | Date is between two dates | `minDate`, `maxDate` |
| `CROSS_COLUMN` | Compares two columns (e.g. end date after start date) | `otherColumn`, `operator` |
| `FOREIGN_KEY` | Value exists in a column of another dataset you own | `refDatasetId`, `refColumn` |

`RuleSettings` rejects missing or unexpected settings before a rule is saved.
A custom regex is limited to 200 characters and a step limit, so a bad pattern
cannot freeze the server (ReDoS). Blank values are skipped by every rule except
`NOT_NULL`. See `CHUNK_18_QUALITY_RULES.md`.

## Validation design and run foundation (Chunks 8–9)

Chunk 8 defines the row-based score and rejected-entry semantics. Chunk 9 adds
owner-checked run creation, active-rule snapshots, the RUNNING/COMPLETED/FAILED
state foundation, an actual raw-row-count guard, and the soft-delete migration.
Chunk 10 adds NOT_NULL and UNIQUE execution, Chunk 11 adds RANGE execution,
and Chunk 12 adds FORMAT/EMAIL execution. Chunk 13 adds ownership-checked,
case-sensitive FOREIGN_KEY execution against another same-user dataset. The
endpoint synchronously returns the completed report.


## Range validation (Chunk 11)

The validation engine now supports `RANGE` rules alongside `NOT_NULL` and
`UNIQUE`. Bounds are inclusive and comparisons use `BigDecimal`, not floating
point. Non-empty non-numeric values fail; missing values are skipped unless a
separate `NOT_NULL` rule is active. See `CHUNK_11_RANGE_RULE_EXECUTION.md` for
examples and the manual test checklist.


## Email format validation (Chunk 12)

The validation engine supports `FORMAT` with the fixed `EMAIL` and `DATE`
formats. EMAIL accepts a practical ASCII email syntax subset and does not claim
complete RFC compliance. DATE accepts strict real calendar dates in
`YYYY-MM-DD` form. Both skip missing values; use `NOT_NULL` when a value is
required. `DATE_RANGE` adds inclusive, typed ISO date bounds. See
`CHUNK_12_FORMAT_EMAIL.md` and the date-rule checks in `MANUAL_TEST.md`.


## Foreign-key validation (Chunk 13)

The engine now supports `FOREIGN_KEY` rules. A populated source value must
match a non-missing value in the configured column of a different dataset
owned by the same user. Matching is exact and case-sensitive; reference
duplicates are allowed, and missing source values are skipped. The backend
rechecks ownership and reference-column existence before run creation and
during execution, then loads reference keys in 1,000-row batches. See
`CHUNK_13_FOREIGN_KEY_EXECUTION.md` for the behaviour and manual test steps.


## Rejected entries (Chunk 14)

The report now retrieves rejected row/rule failures through the authenticated,
paginated `GET /api/runs/{runId}/rejected` endpoint. Results are limited to
completed runs owned by the current user. See `CHUNK_14_REJECTED_ROW_RETRIEVAL.md`
for the response shape and manual test steps.


## Chunk 15 — Run history

`GET /api/datasets/{datasetId}/runs` now returns the current user's completed
run summaries, newest first. The history page's existing API integration now
uses this endpoint for its trend chart and run table. Owned datasets with no
completed runs return an empty list; missing or non-owned datasets return a
generic 404. No schema migration is needed. See `CHUNK_15_RUN_HISTORY.md`.
## Chunk 16 — Reopening saved reports

The History page's existing report links now work with the live
`GET /api/runs/{runId}` endpoint. It returns the persisted report summary and
per-rule counts for completed runs owned by the signed-in user. Archived rules
are kept in historical reports. Owned RUNNING/FAILED attempts return HTTP 409
without partial data; missing or non-owned runs return a generic 404. No schema
migration is required. See `CHUNK_16_FULL_REPORT_RETRIEVAL.md`.


## Final integration (Chunk 17)

The Report page now opens the latest completed report when it receives only a
`datasetId`, and preserves the selected `runId` in the URL so refreshing the
page reopens the same saved report. The project now has the planned endpoint
and page implementations for upload, profiling, the fixed quality-rule set, validation,
rejected entries, run history and saved reports. See
`CHUNK_17_FINAL_INTEGRATION.md` for the final smoke test and the remaining
local verification steps. On Windows, rerun the JavaScript/static checks with
`powershell -ExecutionPolicy Bypass -File .\tools\check-frontend.ps1`.


## Clean data preview and CSV download (Chunk 20)

After a completed run, the Report page shows a paginated preview of the clean
rows (rows with no rejected entry) and a **Download clean CSV** button
(`GET /api/runs/{runId}/clean` and `/clean.csv`). The CSV keeps the original
headers and protects against CSV/formula injection. See
`CHUNK_20_CLEAN_DATA_PREVIEW_AND_CSV.md`.

## PDF report download (Chunk 21)

**Download PDF report** (`GET /api/runs/{runId}/report.pdf`) saves the run's
score, totals, per-rule results and the first 200 rejected entries as a PDF,
built with OpenPDF 2.0.5 from the saved run, so it always matches the
on-screen report. See `CHUNK_21_PDF_REPORT_DOWNLOAD.md`.

## Startup link (Chunk 22)

`config/StartupLink` prints `App running at: http://localhost:<port>` once the
app is ready, using the port the server really opened. See
`CHUNK_22_STARTUP_LINK.md`.

## Automated tests and isolated MySQL test database

Spring context tests use the `test` profile and connect to a separate database
called `data_quality_sentinel_test`. The test JDBC URL fixes that database name
so setting the connection environment variables cannot redirect these tests to
the normal `data_quality_sentinel` database. Pure service/model unit tests do not
load the Spring application context and do not need MySQL.

### 1. Create the test database

Start your local MySQL server, then create the dedicated test database once:

```sql
CREATE DATABASE IF NOT EXISTS data_quality_sentinel_test
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;
```

The MySQL account used by the tests must have permission to create, alter, and
read/write tables in `data_quality_sentinel_test`. For example, an administrator
can grant privileges to the account you intend to use:

```sql
GRANT ALL PRIVILEGES ON data_quality_sentinel_test.* TO 'root'@'localhost';
FLUSH PRIVILEGES;
```

Adjust the account and host in the GRANT statement to match your MySQL setup.
Do not grant test permissions on the production database merely to run tests.

### 2. Set database connection environment variables

The test profile uses the same connection variables as the normal application:

- `DB_HOST` (default: `localhost`)
- `DB_PORT` (default: `3306`)
- `DB_USERNAME` (default: `root`)
- `DB_PASSWORD` (required; the password for that MySQL account)

On Windows PowerShell:

```powershell
$env:DB_HOST = "localhost"
$env:DB_PORT = "3306"
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = "your-mysql-password"
.\mvnw.cmd test
```

On macOS/Linux:

```bash
export DB_HOST="localhost"
export DB_PORT="3306"
export DB_USERNAME="root"
export DB_PASSWORD="your-mysql-password"
./mvnw test
```

### 3. How the isolation works

- `src/test/resources/application-test.properties` points to
  `data_quality_sentinel_test`; it does not inherit the production database name.
- `@ActiveProfiles("test")` is applied to Spring context-loading test classes,
  including the full `@SpringBootTest` and the `@WebMvcTest` slice.
- `schema.sql` contains only idempotent `CREATE TABLE IF NOT EXISTS` statements.
  It no longer contains a hardcoded `USE` statement; MySQL selects the database
  from the profile's JDBC URL.
- `spring.sql.init.mode=always` runs the schema script against the selected test
  database. The application's idempotent JDBC startup schema checks then run
  against that same database.
- Tests that do not load a Spring context remain ordinary fast unit tests and
  are not forced to connect to MySQL.

For an extra safety check, the test profile URL should resolve to
`jdbc:mysql://<host>:<port>/data_quality_sentinel_test` before running tests.
Do not change the fixed database name in `application-test.properties` to
`data_quality_sentinel`.


## Thursday peer-testing triage

`PEER_TEST_LOG.md` records each finding or review observation against the six
security categories in the brief, the fix or known limitation, and the retest
status. The supplied peer-testing material contained checklists rather than
named peer observations; the log labels source-review discoveries separately
and does not attribute them to an unnamed reviewer.


## Starter data pack evaluation — customers and orders

### Data availability and evidence boundary

**The original `customers.csv` and `orders.csv` starter files were not present in the supplied workspace or project archive when this section was prepared.** A recursive file check found only the profiling test fixtures (`PROFILE_CHUNK2_SAMPLE.csv`, `PROFILE_CHUNK3_SAMPLE.csv`, and `PROFILE_CHUNK4_50000.csv`); these are not the requested customer/order starter pack.

The frontend's `src/main/resources/static/js/mock-data.js` does contain a **synthetic demonstration model** named `customers.csv` and `orders.csv`, with example column profiles and mock rule definitions. The file explicitly states that all its data are synthetic and its scores are invented. Its example row counts, rejected counts, sample values and runs must therefore **not** be reported as results from the real starter pack. The rule candidates below are transcribed from that synthetic model only; confirm the actual CSV headers and the coursework/answer-key business constraints before creating them.

To complete the real evaluation, place the provided files in a local folder such as `starter-data/` (do not commit sensitive real-world data unless permitted), then upload the original files through the live application. Record the actual dataset IDs, row counts, headers and run IDs in the table below. No upload or validation run has been claimed as completed in this workspace because the source CSVs and a live MySQL-backed application instance were not available here.

### Provisional rule plan

The target column names and bounds in this table are **provisional candidates from the synthetic UI model**. First upload each real CSV and check its dataset profile. Only configure a row where the target header exists exactly as written and the stated range is appropriate to the starter pack's brief. Rule result counts intentionally remain blank until real runs have executed.

| Dataset | Candidate rule | Target column | Parameters | Intended planted fault to detect | Rejected rows (live run) | Caught / Missed (vs Error Log) |
|---|---|---|---|---|---:|---|
| customers | `NOT_NULL` | `email` | `{}` | Missing, empty or whitespace-only email | Pending real run | Pending answer-key error log |
| customers | `FORMAT` | `email` | `{"format":"EMAIL"}` | Malformed email syntax | Pending real run | Pending answer-key error log |
| customers | `RANGE` | `age` | `{"min":0,"max":120}` | Negative or above-range age values; confirm the upper bound is appropriate for this dataset | Pending real run | Pending answer-key error log |
| customers | `UNIQUE` | `customer_id` | `{}` | Duplicate customer identifiers | Pending real run | Pending answer-key error log |
| customers | `FORMAT` | `signup_date` | `{"format":"DATE"}` | Invalid or impossible ISO calendar dates | Pending real run | Pending answer-key error log |
| customers | `DATE_RANGE` | `signup_date` | `{"minDate":"<approved earliest YYYY-MM-DD>","maxDate":"<approved latest YYYY-MM-DD>"}` | Dates outside the approved customer signup period, including future dates if the maximum is set appropriately | Pending real run | Pending answer-key error log |
| orders | `NOT_NULL` | `order_id` | `{}` | Missing, empty or whitespace-only order identifiers | Pending real run | Pending answer-key error log |
| orders | `RANGE` | `amount` | `{"min":0,"max":10000}` | Negative or above-range amounts; confirm the 10,000 upper bound against the brief | Pending real run | Pending answer-key error log |
| orders | `FORMAT` | `order_date` | `{"format":"DATE"}` | Invalid or impossible ISO calendar dates | Pending real run | Pending answer-key error log |
| orders | `DATE_RANGE` | `order_date` | `{"minDate":"<approved earliest YYYY-MM-DD>","maxDate":"<approved latest YYYY-MM-DD>"}` | Dates outside the approved order period, including future dates if the maximum is set appropriately | Pending real run | Pending answer-key error log |
| orders | `FOREIGN_KEY` | `customer_id` | `{"refDatasetId":"<customers dataset ID>","refColumn":"customer_id"}` | Order rows referencing a customer ID absent from the uploaded customers dataset | Pending real run | Pending answer-key error log |

**Important counting rule:** the report's per-rule `failed` value counts rows rejected by that individual rule. A source row failing two rules is counted once in the run's overall `failedRows`, but contributes to both per-rule counts and has two rejected-row detail entries. Do not add per-rule failures and call that the overall number of rejected rows.

### Rule support and fault gaps

The backend rule model is fixed to six rule types: `NOT_NULL`, `UNIQUE`, numeric `RANGE`, `DATE_RANGE`, `FORMAT` (`EMAIL` or `DATE`) and `FOREIGN_KEY`. The date support was added because the synthetic profile model includes `signup_date` and `order_date`, while the original rule set could not distinguish impossible calendar dates or dates outside an approved period. The actual starter CSV files are still absent, so confirm these headers and date constraints before applying the provisional rules. Their behaviour matters when comparing against the answer key:

- `NOT_NULL` rejects null, empty and whitespace-only values.
- `UNIQUE` compares exact, case-sensitive values. Missing values are ignored by `UNIQUE`, so pair it with `NOT_NULL` when the key must be present. Every occurrence in a duplicated group is rejected.
- `RANGE` is an inclusive numeric range using decimal-safe comparisons. Missing values are skipped; non-empty non-numeric values fail. It remains numeric-only.
- `FORMAT` supports the practical ASCII `EMAIL` syntax subset and strict `DATE` values in `YYYY-MM-DD` form. Date parsing uses calendar validation, so impossible dates such as `2023-02-29`, month 13, day 31 in April and year `0000` fail. Missing values are skipped; pair with `NOT_NULL` when presence is required. EMAIL does not verify mailbox existence or deliverability and is not a complete RFC parser.
- `DATE_RANGE` accepts two required `minDate` and `maxDate` string parameters in strict `YYYY-MM-DD` form. Bounds are inclusive and must be real Gregorian calendar dates from year `0001` onwards, in ascending order. Populated malformed dates and valid dates outside the inclusive bounds fail; missing values are skipped, so pair with `NOT_NULL` where required. This is the supported way to flag future dates: choose an approved maximum date based on the dataset's business rules rather than silently assuming today's date.
- `FOREIGN_KEY` checks one source column against one column in another dataset owned by the same user. Matching is exact and case-sensitive. Missing source values are skipped unless a separate `NOT_NULL` rule is added.

Fault types that the present rule model still cannot directly express include arbitrary pattern checks for telephone numbers or postcodes, allowed-value/category lists, case-insensitive or whitespace-normalised uniqueness, composite/multi-column keys, and cross-field/business calculations (for example, comparing two dates or checking an order total against quantity and unit price). Record any such answer-key errors as **Missed — rule type unavailable** rather than implying that a supported rule should catch them. They may require a future fixed rule type or preprocessing step. No user-supplied regex or SQL is accepted.

### Live upload and validation procedure

1. **Use the real backend.** Confirm `USE_MOCK = false` in `src/main/resources/static/js/config.js` (it is currently `false`). Mock mode is not suitable for evidence because it generates synthetic profiles, rows and results.
2. **Start MySQL and the application.** Create/use the normal `data_quality_sentinel` database as described earlier in this README, set `DB_PASSWORD` (and `DB_HOST`, `DB_PORT`, `DB_USERNAME` if needed), then run `./mvnw spring-boot:run` or `\.\mvnw.cmd spring-boot:run` on Windows.
3. **Sign in** at `http://localhost:8080/login.html` using the test/demo account you are authorised to use. Use one account for both datasets so the foreign-key rule can reference the customers dataset; cross-user references are deliberately rejected.
4. **Upload `customers.csv` first** from `upload.html`. Record the dataset ID, displayed row count and exact headers. Open its profile and confirm the candidate columns and types before adding rules.
5. **Upload `orders.csv` second.** Record its dataset ID, row count and headers. Check that `customer_id` is present in both files before configuring the foreign-key rule.
6. **Create only applicable rules** from the Rules page. The underlying API is `POST /api/datasets/{datasetId}/rules`; the request bodies are the `type`, `column` and `params` shown above. The UI sends the required CSRF token. For `FOREIGN_KEY`, replace `<customers dataset ID>` with the actual ID returned by the customers upload.
7. **Run customers and orders separately** from the Rules/Report page. The synchronous endpoint is `POST /api/datasets/{datasetId}/runs`. Save each returned `runId`, `totalRows`, `failedRows`, `score` and the per-rule `rules[].failed` counts. Check that each run reports `status: COMPLETED` before using its results.
8. **Inspect the saved report and rejected rows.** Use `GET /api/runs/{runId}` for the report and `GET /api/runs/{runId}/rejected?page=1&pageSize=50` for rejected row/rule details. Further pages can be retrieved by increasing `page`. Run history is available at `GET /api/datasets/{datasetId}/runs`.
9. **Compare with the answer key only when it is supplied.** Match each answer-key fault by row, column and fault type. Mark `Caught` only when the applicable rule's rejection evidence corresponds to the answer-key item; mark `Missed` when no configured rule catches it; use `Partial` when only some instances are caught. Add an explanation for every miss.

### Results to fill after live runs

| Dataset | Actual filename / dataset ID | Actual rows / columns | Run ID | Overall failed rows | Quality score | Screenshot evidence path |
|---|---|---:|---:|---:|---:|---|
| customers | Pending upload | Pending upload | Pending run | Pending run | Pending run | `docs/screenshots/starter-data-pack/customers-profile.png` and `customers-report.png` |
| orders | Pending upload | Pending upload | Pending run | Pending run | Pending run | `docs/screenshots/starter-data-pack/orders-profile.png` and `orders-report.png` |

**Answer-key comparison log (complete when the answer-key error log arrives):**

| Error-log reference / row | Dataset | Column | Expected fault | Matching rule | Observed rejection / reason | Caught / Missed / Partial | Notes |
|---|---|---|---|---|---|---|---|
| Pending answer-key error log | Pending | Pending | Pending | Pending | Pending live run | Pending | Pending |

**Screenshot placeholders:** create `docs/screenshots/starter-data-pack/` and add the actual screenshots after the live run. Capture (1) each dataset profile showing headers and row count, (2) the configured rules for each dataset, (3) each completed run report showing total/per-rule counts and score, and (4) at least one rejected-row page for each dataset. Add a further screenshot if the foreign-key rejection needs to be shown separately. No screenshot is included yet because no real starter pack has been uploaded or run in this workspace.

### Application implementation notes

- `RuleDefinitionValidator` and `RuleParameters` validate the fixed rule contract and accepted parameters.
- `QualityRuleService` checks that the source dataset, reference dataset and referenced column belong to / exist for the authenticated user before saving a rule.
- `ValidationRunService` rechecks reference ownership and configuration before creating a run and again during execution. It executes all 12 rule types described above.
- The repository does not contain a separate `RunReportService.java`: saved report retrieval is implemented by `ValidationRunService.getRunReportForUser(...)` and exposed by `RunReportController`.
- `RejectedRowService` returns paginated rejected row/rule details only for completed runs owned by the signed-in user.
