# Integration status — authentication update

This project contains the merged Spring Boot/MySQL backend and the Phase A–D
frontend. The frontend authentication flow has now been changed to match the
team's Spring Security form-login implementation.

## Authentication changes

- Login now uses an email address rather than a username.
- The frontend submits `application/x-www-form-urlencoded` fields named
  `email` and `password` to `POST /login`.
- Registration submits the same field names to `POST /register`.
- Spring Security's success/failure redirects are followed by the frontend:
  success goes to `/index.html`; failure returns to `/login.html?error` or
  `/login.html?locked`. The form-processing URL is explicitly configured as
  `POST /login` (separate from the static `GET /login.html` page).
- Passwords are BCrypt-hashed with a per-password salt (strength 12); registration
  validates email and password length, including BCrypt's 72 UTF-8 byte limit.
- The session ID is rotated after authentication. `JSESSIONID` is HttpOnly and
  SameSite=Lax; the CSRF cookie is SameSite=Lax and intentionally readable by
  same-origin JavaScript.
- The five-attempt/five-minute demo lockout no longer extends when a locked
  account is retried, and its in-memory map is bounded. It resets on app restart
  and is not a distributed production rate limiter.
- Logout now posts to `/logout`.
- `GET /api/me` was added to return `{ "email": "..." }` for the signed-in user.
- `GET /csrf` materializes the CSRF token cookie. The security configuration
  uses `CookieCsrfTokenRepository` and accepts the token in the `X-XSRF-TOKEN`
  header. CSRF protection remains enabled for login, registration, logout and
  all other state-changing requests.
- All routes other than login/register/static assets/CSRF require authentication;
  `/api/**` returns HTTP 401 to an unauthenticated API client.
- `CurrentUserHelper` derives the database user ID from the server-side session.
  CSV upload and dataset listing use it. The P3 profile endpoint also gets the
  current user ID from this helper and includes ownership in its dataset query;
  P4/P5 endpoints must follow the same pattern when added.
- Registration redirects retain explicit invalid-email and weak-password messages.
  Valid new and duplicate addresses receive the same neutral registration-requested
  message so the page does not disclose whether an account already exists.
- The shared header displays the authenticated email address.

## Current live API coverage

| Feature | Current backend state |
|---|---|
| Register/login/logout | Form-based Spring Security; email login at `POST /login`, registration at `POST /register`, logout at `POST /logout` |
| Current user / CSRF | `GET /api/me`; `GET /csrf` issues the CSRF cookie |
| CSV upload | `POST /api/datasets`, scoped to the authenticated user |
| Dataset list | `GET /api/datasets`, returns only the signed-in user's datasets and latest completed-run score (null before a completed run) |
| Dataset profile | `GET /api/datasets/{datasetId}/profile`, owner-checked; returns row/column metadata, null/distinct counts and numeric/text/unknown detection with numeric bounds |
| Quality rules | Authenticated create/list endpoints; DELETE now archives (`is_active = FALSE`) and the list returns active rules only. Historical rule rows are preserved. |
| Validation runs | `POST /api/datasets/{datasetId}/runs` checks source ownership and synchronously executes active `NOT_NULL`, `UNIQUE`, `RANGE`, `FORMAT` (`EMAIL`) and `FOREIGN_KEY` rules. Foreign-key references must be different datasets owned by the same user; target columns are resolved exactly and unambiguously. The engine writes per-rule counts, one rejected-row parent per failed source row, per-rule detail records, and completes the run with a row-based score. |
| Rejected-entry retrieval | `GET /api/runs/{runId}/rejected` is implemented with owner-scoped pagination for completed runs. |
| Run history | `GET /api/datasets/{datasetId}/runs` returns owner-scoped completed run summaries, newest first; an owned dataset without completed runs returns `[]`. |
| Full report retrieval | `GET /api/runs/{runId}` returns the saved run summary and per-rule counts for a completed run owned by the current user. RUNNING/FAILED attempts return HTTP 409 without partial results. |

`USE_MOCK` is currently `false`, so the frontend uses the live authentication
flow. The dashboard, profile, rules, run history and basic run flow can use the live backend.
The report page's run button is enabled for active rules and displays the
score plus per-rule counts from the completed POST response. The run endpoint
now supports the full fixed rule set, including DATE_RANGE and FOREIGN_KEY references to another
dataset owned by the same user. Paginated rejected-entry retrieval is connected
to the report page. The dashboard and History page retrieve completed run summaries through
`GET /api/datasets/{datasetId}/runs`. The History page's report links now open
saved reports through `GET /api/runs/{runId}`; the report page uses the same
response shape for a newly completed run and an older saved run.

## Chunk 16 — Full individual report retrieval

`GET /api/runs/{runId}` now reloads a completed report from MySQL. It returns
the run timestamps, status, score, row counts and persisted per-rule counts.
The endpoint uses the authenticated user's ID in both the run and result
queries. Archived rules remain visible in historical reports. An owned
RUNNING or FAILED attempt returns HTTP 409 without partial data; missing and
non-owned IDs share a generic 404 response. The Report page already called
`getRun()` and the History table already linked to `report.html?datasetId=…&runId=…`,
so the live endpoint completes that existing frontend path. No database
migration or frontend JavaScript change is needed. See
`CHUNK_16_FULL_REPORT_RETRIEVAL.md`.

## Important testing limitation

The JavaScript files pass `node --check`. The Chunk 12 evaluator was previously
compiled and tested in isolation. For Chunk 13, the changed evaluator passed
isolated checks for reference membership, case sensitivity, orphaned values,
missing values and empty reference sets. For Chunk 14, the changed repository,
service and controller compile independently against minimal Spring API stubs;
a focused harness passed pagination, ownership and page-size checks. Chunk 15
adds focused service tests for history ownership and empty results. For Chunk
16, the changed repository, service, controller and test sources compiled
independently against minimal Spring/Jackson/JUnit stubs, and a focused harness
passed five checks covering completed, RUNNING, FAILED, missing/non-owned and
invalid-ID cases. This does not replace the real Maven build or JUnit runner.
Full Maven compilation could not be completed because the wrapper could not
fetch Maven 3.10.2 from Maven Central in this environment. The backend was not
run against live MySQL, so SQL execution and full end-to-end behaviour still
require local verification.

## Run on Windows

1. Create the `data_quality_sentinel` MySQL database.
2. Set `DB_PASSWORD` in the terminal.
3. Run `mvnw.cmd spring-boot:run`.
4. Open `http://localhost:8080/login.html` or
   `http://localhost:8080/register.html`.

Use the same Spring Boot origin for frontend and API. Running the frontend on
Live Server while the backend is on port 8080 is a different origin and needs
separate CORS and cookie configuration; it is not the recommended way to test
real authentication.


## Security testing and remaining boundary

See `SECURITY_TEST_PLAN.md` for registration, login, lockout, session fixation,
CSRF and two-user ownership tests. Dataset profile, rule, run-start, full
run-report and rejected-entry read endpoints use the server-side
`CurrentUserHelper`. Set
`APP_COOKIE_SECURE=true` when deploying behind HTTPS; leave it unset for local
HTTP development.


## Chunk 2 — Basic profile statistics

`GET /api/datasets/{datasetId}/profile` calculates missing-value counts and case-sensitive distinct-value counts in an aggregate query. See `CHUNK_2_PROFILE_STATISTICS.md` for the earlier stage.

## Chunk 3 — Numeric and text profile types

The same endpoint now classifies columns as `numeric`, `text` or `unknown` and calculates exact numeric minimum/maximum values for numeric columns. Text and all-missing columns return null bounds. Counts use one aggregate query, followed by one ordered scan for type and numeric-bound detection. Raw table/column identifiers are generated from the numeric dataset ID and stored column positions, never from CSV headers. See `CHUNK_3_PROFILE_TYPES.md`.

## Chunk 4 — Profiling verification assets

Chunk 4 adds additional `ColumnValueProfiler` regression tests and a 50,000-row
CSV fixture with known expected profile results. It does not change production
behaviour or the database schema. Follow `CHUNK_4_PROFILE_VERIFICATION.md` to
run the targeted test class, full test suite, live MySQL profile check, and
cross-account ownership check. These live checks have not been run in this
build environment.


## Chunk 5 — Quality rule data model

Chunk 5 defines the fixed `RuleType` and `RuleFormat` allow-lists, request and
response models, typed rule parameters, and `RuleDefinitionValidator` for
`NOT_NULL`, `UNIQUE`, numeric `RANGE`, `DATE_RANGE`, `FORMAT` (EMAIL and
strict ISO DATE), and `FOREIGN_KEY`. It does
not change the database schema. See `CHUNK_5_RULE_MODEL.md`.

## Chunk 6 — Create and retrieve quality rules

Chunk 6 adds `GET /api/datasets/{datasetId}/rules` and
`POST /api/datasets/{datasetId}/rules`. Both operations are scoped to the
current authenticated user. Creation resolves the selected source column to
`dataset_columns.id`; a foreign-key rule also verifies that its reference
dataset belongs to the same user and that the reference column exists. Rule
configuration is stored as JSON in the existing `rules` table. The Rules page
can create and list definitions. There is no database migration. See
`CHUNK_6_RULE_CRUD.md`.

## Chunk 7 / Chunk 9 — Rule archiving

Chunk 7 introduced `DELETE /api/rules/{ruleId}`. Chunk 9 changes its database
behaviour to soft deletion: `is_active` is set to FALSE. The list endpoint
excludes archived rules, but the stored rule row remains so historical results
are not removed by the `ON DELETE CASCADE` relationship. The migration is
automatic and idempotent through `RuleSoftDeleteSchemaMigration`. See
`CHUNK_7_RULE_DELETION.md` and `CHUNK_9_RUN_FOUNDATION.md`.

## Chunk 8 — Validation and scoring design

Chunk 8 fixes the run-scoring and result-storage contract but does not add run
execution or change the schema. It defines a row-based score, counts a source
row once even if several rules fail, and stores a separate rejected-entry
detail for each failed row-rule pair. It also defines missing-value handling,
exact comparison semantics, ownership checks, batched 50,000-row processing,
and the soft-delete change required before implementing execution. See
`CHUNK_8_VALIDATION_DESIGN.md` and the updated `CONTRACT.md`.



## Chunk 9 — Validation run foundation

Chunk 9 added the authenticated run-start flow, soft rule archiving and guarded
run-state transitions. It creates a `RUNNING` record only after checking
ownership, active rules and non-empty raw data. The idempotent migration adds
`rules.is_active` to existing databases. See `CHUNK_9_RUN_FOUNDATION.md`.

## Chunk 10 — Basic rule execution

Chunk 10 connects `POST /api/datasets/{datasetId}/runs` to a synchronous
executor for `NOT_NULL` and `UNIQUE`. The engine uses batches of 1,000 rows,
first identifies all exact duplicate values for UNIQUE columns, then checks
rows and writes the results in one database transaction. Missing values are
SQL NULL, empty strings or whitespace-only strings. Every row in a duplicate
value group fails; missing values are ignored by UNIQUE and fail NOT_NULL.

Completed runs persist one `rule_results` record per rule, one
`rejected_rows` record per distinct failed source row, and one
`rejected_row_details` record per failed row-rule pair. The score is calculated
server-side as passed rows divided by total rows, multiplied by 100 and rounded
to two decimal places. The report page displays the completed score and
per-rule counts returned by the POST response. Paginated rejected-entry and full individual-run retrieval were left for later
chunks at this stage. Run-history retrieval is implemented in Chunk 15. See
`CHUNK_10_BASIC_RULE_EXECUTION.md`.


## Chunk 11 — RANGE rule execution

Chunk 11 adds inclusive numeric range validation to the existing run executor.
The rule accepts exact decimal values and scientific notation using
`BigDecimal`; numbers below `min`, above `max`, or non-empty values that cannot
be parsed fail. Missing values are skipped by RANGE and can be checked with a
separate NOT_NULL rule. Saved bounds are checked before a run is created, so
malformed rule configuration cannot leave a RUNNING run behind. `FORMAT` and
`FOREIGN_KEY` remain pending. See `CHUNK_11_RANGE_RULE_EXECUTION.md`.


## Chunk 12 — FORMAT / EMAIL rule execution, later DATE extension

Chunk 12 added the server-defined FORMAT/EMAIL check to the validation executor.
It skips missing values, rejects malformed non-empty email values, and uses a
fixed practical ASCII syntax subset rather than a user-supplied regular
expression or a claim of full RFC validation. A later extension adds the fixed
FORMAT/DATE option for strict, real Gregorian `YYYY-MM-DD` calendar dates (years `0001` and later) and the typed
`DATE_RANGE` rule for inclusive ISO date bounds. Both date rule definitions are
validated before a run starts. See `CHUNK_12_FORMAT_EMAIL.md` for the original
email behaviour and `MANUAL_TEST.md` for date-rule tests.

## Chunk 13 — FOREIGN_KEY rule execution

Chunk 13 completed the initial rule types. FOREIGN_KEY checks exact, case-sensitive
matches against a non-missing value in a selected column of another dataset
owned by the same user. It skips missing source values, allows duplicates in
the reference column, rejects self/missing/unowned references and ambiguous
reference headers, and scans reference values in batches of 1,000. Reference
ownership and column metadata are rechecked during execution. See
`CHUNK_13_FOREIGN_KEY_EXECUTION.md`.


## Chunk 14 — Rejected-entry retrieval

Chunk 14 adds `GET /api/runs/{runId}/rejected?page=1&pageSize=50`. It returns
one row per failed row/rule pair with the source row number, rule ID, column,
rejected value and reason. The total is the number of row/rule failures (which
can be greater than the distinct failed-row count). The endpoint checks that
the run is completed and belongs to the authenticated user; the count and page
queries repeat the ownership condition. Page size is limited to 100. The Report
page now loads the first page after a run and supports Previous/Next paging.
See `CHUNK_14_REJECTED_ROW_RETRIEVAL.md`.


## Chunk 15 — Run history

Chunk 15 implements `GET /api/datasets/{datasetId}/runs`. It uses
`CurrentUserHelper`, verifies dataset ownership, and returns completed run
summaries containing `runId`, `startedAt` and `score`, newest first. An owned
dataset without completed runs returns an empty array; missing and non-owned
datasets share the generic 404 response. No database migration is required.
See `CHUNK_15_RUN_HISTORY.md`.


## Chunk 17 — Final integration

The Report page now handles both `report.html?datasetId=…&runId=…` and the
shorter `report.html?datasetId=…` form. When no run ID is supplied it loads the
owned dataset's completed run history, selects the newest run, then loads that
saved report and its rejected-entry page. It shows "No quality runs yet" only
when the owned dataset has no completed runs. After a report is loaded or a
new validation succeeds, `history.replaceState` stores the selected run ID in
the URL so refresh reopens that exact report without starting another run.
No API or database changes are introduced. See
`CHUNK_17_FINAL_INTEGRATION.md` for the final manual smoke-test sequence.

## Final verification status

Frontend JavaScript syntax and static source checks have been run for this
package. The Windows PowerShell repeatable check is `tools/check-frontend.ps1`. The complete Maven build, full JUnit suite, and live MySQL end-to-end
checks remain to be run locally. This environment has no installed Maven
executable and cannot retrieve the configured Maven 3.10.2 wrapper distribution
from Maven Central. Do not treat isolated source checks as a successful full
backend build.
