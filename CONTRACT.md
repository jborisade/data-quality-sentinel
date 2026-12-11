# Data Quality Sentinel — frontend/API contract

**Status:** Draft for team agreement. This describes what the current frontend
calls; it is not proof that the backend already implements these routes.

All API routes are relative to the application origin and return JSON unless
noted. The frontend sends `Accept: application/json`. JSON request bodies use
`Content-Type: application/json`. Errors should use `{ "error": "message" }`
with an appropriate HTTP status. A 403 and a 404 are shown to the user with the
same generic message.

## Ownership

| Owner | Responsibility | Routes |
|---|---|---|
| P1 | Authentication, sessions, CSRF, security | `POST /register`, `POST /login`, `POST /logout`, `GET /api/me`, `GET /csrf` |
| P2 | CSV upload and dataset storage | `POST /api/datasets`, `GET /api/datasets` |
| P3 | Dataset profiling | `GET /api/datasets/{datasetId}/profile` |
| P4 | Rule CRUD and rule validation | `GET/POST /api/datasets/{datasetId}/rules`, `DELETE /api/rules/{ruleId}` |
| P5 | Rule execution and rejected rows | `POST /api/datasets/{datasetId}/runs`, `GET /api/runs/{runId}/rejected` |
| P6 | Frontend/report integration | `GET /api/datasets/{datasetId}/runs`, `GET /api/runs/{runId}` |

P5/P6 ownership of run endpoints must be agreed explicitly. The split above is
suggested to make execution and report retrieval responsibilities visible.

## Authentication (P1 — implemented as Spring Security form login)

The live backend uses form-encoded requests rather than the JSON API shape in
the original frontend draft.

### `POST /register`

Content type: `application/x-www-form-urlencoded`

Fields: `email`, `password`. The server validates the email, requires a password of at least eight
characters and no more than 72 UTF-8 bytes, hashes it with BCrypt and stores
the new account. Success redirects to `/login.html?registered=1`. Validation
failures redirect to `/register.html?error=...`.

### `POST /login`

Content type: `application/x-www-form-urlencoded`

Fields: `email`, `password`. Spring Security processes this request at the
explicit login-processing URL `/login` (the login page itself is the separate
static page `/login.html`) and establishes the session cookie.
Successful login redirects to `/index.html`; invalid credentials redirect to
`/login.html?error`; a locked account redirects to `/login.html?locked`.

### `POST /logout`

Spring Security invalidates the session, clears authentication and redirects
to `/login.html?loggedOut=1`.

### `GET /api/me`

Success:

```json
{ "email": "person@example.com" }
```

Unauthenticated requests return HTTP 401.

### `GET /api/me/activity`

Returns the signed-in user's own last 50 audit log lines, newest first.
401 when not logged in. There is no way to read another user's lines.

```json
[
  { "id": 41, "action": "RUN_COMPLETED", "datasetId": 3, "details": "run 12, score 78.98, 6000 rows", "createdAt": "2026-12-09T18:10:00Z" },
  { "id": 40, "action": "RULE_CREATED", "datasetId": 3, "details": "rule 7: RANGE on age", "createdAt": "2026-12-09T18:09:12Z" }
]
```

`details` is untrusted text (it can contain a file name) and must be rendered as text.

### CSRF

`GET /csrf` materializes the `XSRF-TOKEN` cookie. For POST/PUT/PATCH/DELETE requests the frontend sends that cookie value in
the `X-XSRF-TOKEN` header. CSRF protection remains enabled on the server.
The session cookie is HttpOnly and both cookies use SameSite=Lax. Enable the
Secure flag with `APP_COOKIE_SECURE=true` when serving the application over HTTPS.

## Datasets (P2)

### `POST /api/datasets`

Multipart form data with one field named `file`. The browser sets the multipart
content type and boundary; frontend code must not set this header manually.

Success should return the created dataset, including a positive integer `id`:

```json
{
  "id": 3,
  "name": "customers.csv",
  "rowCount": 1000,
  "createdAt": "2026-12-01T10:00:00Z",
  "latestScore": null
}
```

The browser checks `.csv` and 5 MB for usability only. The server must repeat
validation, enforce the 5 MB multipart limit, parse/validate CSV content, and
store the file/data safely. Do not trust the filename, extension, MIME type,
column names, or cell values.

### `GET /api/datasets`

Success: array of datasets belonging only to the authenticated user.

```json
[
  {
    "id": 3,
    "name": "customers.csv",
    "rowCount": 1000,
    "createdAt": "2026-12-01T10:00:00Z",
    "latestScore": 87.5
  }
]
```

`latestScore` may be `null` before the first completed run. The backend uses
the most recent run with `status = 'COMPLETED'` and a non-null `completed_at`;
runs still in progress or marked failed are not used as the latest score.

## Profile (P3)

### `GET /api/datasets/{datasetId}/profile`

```json
{
  "datasetId": 3,
  "name": "customers.csv",
  "rowCount": 1000,
  "columns": [
    {
      "name": "email",
      "type": "text",
      "nullCount": 12,
      "distinctCount": 950,
      "min": "a@example.test",
      "max": "z@example.test"
    }
  ]
}
```

The frontend displays `min` and `max` as text; return `null` where a statistic
is not meaningful. `datasetId` must be a JSON number, not a string.

Current profile behaviour:

- `nullCount` counts SQL NULL, empty strings and strings containing only
  ordinary spaces.
- `distinctCount` excludes missing values and compares the remaining cell
  values case-sensitively.
- `type` is `numeric` when every non-missing value can be parsed as a supported
  decimal number, `text` when at least one non-missing value is not numeric,
  and `unknown` when the column contains only missing values.
- Numeric `min` and `max` use exact decimal comparisons. Text and unknown
  columns return `null` for both bounds.
- Numeric parsing accepts signed decimal and scientific notation after
  ordinary spaces at the start/end are removed. Values longer than 1,000
  characters, precision above 1,000 digits or absolute scale above 1,000 are
  treated as text as a defensive limit.

The current profile implementation uses an aggregate SQL query for counts and
one ordered scan of raw values for type detection and numeric bounds. SQL table
and column identifiers are generated only from the validated dataset ID and
stored column positions, never from uploaded CSV headers or cell values.

## Rules (P4)

**Implementation status:** Chunks 5 and 6 add the fixed Java rule model,
strict parameter validation, and the authenticated GET/POST endpoints. Rule
deletion is reserved for Chunk 7. The existing database `rules` table stores
these definitions without a schema change.


### `GET /api/datasets/{datasetId}/rules`

Returns an array:

```json
[
  { "id": 1, "type": "NOT_NULL", "column": "email", "params": {} },
  { "id": 2, "type": "RANGE", "column": "age", "params": { "min": 0, "max": 120 } },
  { "id": 3, "type": "FORMAT", "column": "email", "params": { "format": "EMAIL" } },
  { "id": 4, "type": "UNIQUE", "column": "customer_id", "params": {} },
  { "id": 5, "type": "FOREIGN_KEY", "column": "account_id", "params": { "refDatasetId": 2, "refColumn": "id" } }
]
```

### `POST /api/datasets/{datasetId}/rules`

Request body:

```json
{ "type": "RANGE", "column": "age", "params": { "min": 0, "max": 120 } }
```

Supported types and parameters:

| Type | Required parameters |
|---|---|
| `NOT_NULL` | `{}` |
| `UNIQUE` | `{}` |
| `RANGE` | numeric `min`, numeric `max`; min must not exceed max |
| `DATE_RANGE` | ISO `minDate`, ISO `maxDate`; both must be real Gregorian `YYYY-MM-DD` dates (year `0001` or later) and minDate must not exceed maxDate |
| `FORMAT` | `format`: fixed `EMAIL` or `DATE` |
| `FOREIGN_KEY` | positive integer `refDatasetId`, string `refColumn` |

Success returns HTTP 201 and the created rule with a positive integer `id` and the
same shape as the GET response. The backend validates the column against the source dataset.
For `FOREIGN_KEY`, independently verify ownership of the referenced dataset
and existence of the referenced column. Never rely on the frontend's dropdown.

### `DELETE /api/rules/{ruleId}`

Success: 2xx; an empty 204 response is acceptable. Confirm that the rule belongs
to a dataset owned by the current user.

## Runs and reports (P5/P6)

### `POST /api/datasets/{datasetId}/runs`

Starts and synchronously completes a validation run for the selected dataset.
The executor supports the fixed rule types `NOT_NULL`, `UNIQUE`, numeric
`RANGE`, `DATE_RANGE`, `FORMAT` (`EMAIL` and `DATE`) and `FOREIGN_KEY`.
Foreign-key rules check that a populated
source value exists exactly (case-sensitively) in the selected column of another
dataset owned by the same authenticated user. The backend rechecks reference
dataset ownership and the exact, unambiguous reference column before run
creation and again during execution. The response is the completed run object
below, and the report page displays its score and per-rule counts.

```json
{
  "runId": 12,
  "datasetId": 3,
  "startedAt": "2026-12-08T10:00:00Z",
  "completedAt": "2026-12-08T10:00:02Z",
  "status": "COMPLETED",
  "score": 87.5,
  "totalRows": 1000,
  "passedRows": 875,
  "failedRows": 125,
  "rules": [
    { "ruleId": 1, "type": "NOT_NULL", "column": "email", "passed": 988, "failed": 12 }
  ]
}
```

The server calculates a row-based score: `passedRows / totalRows * 100`,
rounded to two decimal places using decimal arithmetic (`HALF_UP`). A row passes
only when it passes every active rule. `failedRows` is the number of **distinct
source rows** failing one or more rules. If a row fails several rules, it counts
once in `failedRows` but creates one rejected entry for each failed rule.
`passedRows + failedRows = totalRows`. The frontend displays the server score
and does not calculate or modify it. A run is rejected with HTTP 400 if there
are no active rules or no data rows.

Missing values are SQL NULL, empty strings, or whitespace-only strings.
`NOT_NULL` fails missing values. Missing values are skipped by `UNIQUE`,
`RANGE`, `DATE_RANGE`, `FORMAT`, and `FOREIGN_KEY`; use a separate `NOT_NULL`
rule when presence is also required. `RANGE` uses inclusive bounds and exact
`BigDecimal` parsing. Leading and trailing ordinary spaces are ignored for
numeric parsing; signed decimals and
scientific notation are accepted. Non-empty non-numeric values fail, and
numbers outside the inclusive minimum/maximum fail with a bound-specific
reason. Numeric text longer than 1,000 characters, precision above 1,000 digits
or absolute scale above 1,000 is rejected as non-numeric. `UNIQUE` compares
exact, case-sensitive, non-missing values and marks every row in a duplicate
group as failed. `FORMAT` supports the server-defined `EMAIL` and `DATE`
formats. EMAIL is a practical ASCII syntax subset with a single `@`, a local
part up to 64 characters, dot-separated domain labels, and an alphabetic
top-level domain between 2 and 63 characters. Leading/trailing whitespace,
quoted local-parts, comments and internationalised addresses are not
supported; this is not a complete RFC validator. DATE accepts only strict,
real Gregorian calendar dates in `YYYY-MM-DD` form (years `0001` and later). `DATE_RANGE` accepts real ISO date
bounds and applies them inclusively. Malformed or impossible dates fail these
date checks. The raw CSV value is checked as entered; it is not trimmed or
rewritten. `FOREIGN_KEY` uses exact, case-sensitive equality against at least one
non-missing value in the selected reference column. Repeated values in the
reference column are allowed. A reference dataset with no rows (or no
non-missing values in the selected column) causes every populated source value
to fail; missing source values are still skipped. The rule must reference a
different dataset owned by the same user. Missing/unowned reference datasets and
missing or duplicate reference headers are rejected before a run record is
created. The reference keys are scanned in batches of 1,000 and retained as a
set in memory; this is appropriate for the project's 50,000-row test target.

`rule_results` counts are per rule, so their failed counts can add up to more
than `runs.failed_rows`. The rejected-results page contains one entry for each
row-rule failure; its `total` is the count of those entries, while
`failedRows` remains the count of distinct source rows. The parent
`rejected_rows` record is stored once per failed source row, with a related
`rejected_row_details` record for every failed rule. See
`CHUNK_8_VALIDATION_DESIGN.md` for the full storage, transaction, security and
50,000-row performance decisions.

### `GET /api/datasets/{datasetId}/runs`

Returns an array of completed run summaries for a dataset owned by the
signed-in user:

```json
[
  { "runId": 10, "startedAt": "2026-12-06T09:00:00Z", "score": 71.0 }
]
```

The endpoint returns HTTP 200 with `[]` when the dataset is owned but has no
completed runs. Only `COMPLETED` runs with a non-null score are included;
`RUNNING` and `FAILED` attempts are not part of the score trend. Results are
ordered newest first by start time, then descending run ID. A missing or
non-owned dataset returns the generic HTTP 404 response; an unauthenticated
request returns HTTP 401. The user ID must come from the authenticated session,
not from the request.

### `GET /api/runs/{runId}`

Returns the saved full report for a completed run owned by the signed-in user.
The response has the same shape as the completed `POST /api/datasets/{datasetId}/runs`
response, so the report page can show a report immediately after a run or when
reopening it later from History.

```json
{
  "runId": 42,
  "datasetId": 12,
  "startedAt": "2026-12-07T10:00:00Z",
  "completedAt": "2026-12-07T10:00:02Z",
  "status": "COMPLETED",
  "score": 92.50,
  "totalRows": 100,
  "passedRows": 92,
  "failedRows": 8,
  "rules": [
    { "ruleId": 3, "type": "NOT_NULL", "column": "email", "passed": 96, "failed": 4 }
  ]
}
```

`rules` contains the saved per-rule pass/fail counts. Archived rules remain in
old reports; retrieval must not filter them using `rules.is_active`. The
`datasetId` is included so the report page can confirm that the run matches
the dataset in its URL. All values come from the saved run and result tables;
the browser does not recompute the score or counts.

A missing or non-owned run returns the generic HTTP 404 response. An owned
`RUNNING` or `FAILED` run returns HTTP 409 with a safe explanatory error and
never returns partial results. An unauthenticated request returns HTTP 401,
and a non-positive run ID returns HTTP 400. The user ID must come from the
authenticated session, not from the request.

### `GET /api/runs/{runId}/rejected?page=1&pageSize=50`

```json
{
  "runId": 12,
  "page": 1,
  "pageSize": 50,
  "total": 125,
  "rows": [
    { "rowNumber": 14, "ruleId": 1, "column": "email", "value": "", "reason": "Value is missing" }
  ]
}
```

`page` is 1-based. `total` is the total number of row-rule rejected entries
across all pages (not the number of distinct failed source rows), and `rows`
contains only the requested page. Values and reasons are untrusted data and
must be rendered as text. Results are ordered by source row number, then detail
ID.

The endpoint is available only for a completed run owned by the signed-in user.
Missing, unowned and non-completed runs return the same generic 404 response.
`pageSize` must be between 1 and 100 (the frontend normally requests 50). A
page beyond the final page returns an empty `rows` array and the unchanged `total`.

## Clean data and downloads (Chunks 20 and 21)

These three routes work only for a `COMPLETED` run owned by the signed-in user.
A missing run, another user's run and a `RUNNING`/`FAILED` run all return the
same generic HTTP 404. No session returns HTTP 401; a non-positive run ID returns
HTTP 400. If the dataset's raw table is gone, the answer is HTTP 409. A "clean
row" is a source row with no entry in `rejected_rows` for that run, so the
number of clean rows equals the run's `passedRows`.

### `GET /api/runs/{runId}/clean?page=1&pageSize=50`

One page of clean rows, for the preview table on the Report page.

```json
{
  "runId": 12,
  "page": 1,
  "pageSize": 50,
  "total": 92,
  "columns": ["name", "email", "age"],
  "rows": [
    { "rowNumber": 1, "values": ["Ann", "ann@example.com", "34"] }
  ]
}
```

`page` is 1-based and `pageSize` must be between 1 and 100 (HTTP 400
otherwise). `columns` are the original CSV headers in order; each row's
`values` follow the same order. Headers and values are untrusted data and
must be rendered as text. A page past the end returns an empty `rows` array.

### `GET /api/runs/{runId}/clean.csv`

Downloads all clean rows as `text/csv; charset=UTF-8` with
`Content-Disposition: attachment; filename="clean_<dataset>_run<runId>.csv"`.
The file starts with a UTF-8 byte order mark (so Excel shows accents
correctly), uses the original headers and quotes values with commas, quotes or
line breaks. Any value that starts with `=`, `+`, `@`, a tab, a carriage return
or a `-` that is not a plain number gets a leading `'`, so a spreadsheet cannot
run it as a formula (CSV injection).

### `GET /api/runs/{runId}/report.pdf`

Downloads the saved report as `application/pdf` with
`filename="report_<dataset>_run<runId>.pdf"`. It holds the dataset name, run
times, score, row totals, the per-rule results and the first 200 rejected
entries (the Report page lists all of them). Long values are cut to 100
characters. All numbers come from the saved run; nothing is recalculated.

Error answers for the two download routes are JSON (`{ "error": "..." }`), so
`api.js` fetches them and only starts a download on HTTP 200. Download
responses send `Cache-Control: no-store`.

## Startup link (Chunk 22)

Not an API route. When the application is ready (`ApplicationReadyEvent`),
`config/StartupLink` prints one line to standard output:

```text
App running at: http://localhost:<port>
```

`<port>` is the port the server actually opened (`local.server.port`, default
`8080`). Terminals show it as a clickable link to the frontend. The line holds
no credentials, session data or dataset content, and it is not printed if
startup fails.

## Common status codes and security requirements

| Status | Meaning | Frontend behaviour |
|---|---|---|
| 200/201 | Success | Parse JSON where present |
| 204 | Success, no response body | Treat as success |
| 400/422 | Invalid input | Show `{ "error": "..." }` where available |
| 401 | Not authenticated / bad login | Protected pages redirect to login; login shows the error |
| 403/404 | Forbidden / missing | Same generic “not found or not yours” message |
| 413 | Upload too large | Return a useful `{ "error": "..." }` message |
| 500 | Server error | Generic message unless a safe `error` field is supplied |

Every endpoint must scope reads and writes to the authenticated user. IDs in a
URL are not authorization. Use parameterized SQL, validate all rule parameters,
limit upload size on the server, avoid logging CSV contents/passwords/session
IDs, and return generic 403/404 behaviour for records not owned by the user.

## CSRF and cookies

The current `js/api.js` expects a session cookie plus a readable `XSRF-TOKEN`
cookie and sends its value in `X-XSRF-TOKEN` for POST/PUT/PATCH/DELETE. This is
the Spring Security `CookieCsrfTokenRepository` convention. `JSESSIONID` is
HttpOnly and SameSite=Lax; `XSRF-TOKEN` is SameSite=Lax and readable by
same-origin JavaScript. Set `APP_COOKIE_SECURE=true` when deployed over HTTPS.
API requests that lack a session return HTTP 401 instead of an HTML login redirect.


### Rule archival

`DELETE /api/rules/{ruleId}` is an archive operation: the backend sets
`rules.is_active = FALSE`. Active-rule listings and future runs exclude archived
rules. The database row remains so historical run results keep their foreign-key
reference. Existing databases receive this column through the idempotent
`RuleSoftDeleteSchemaMigration` on application startup.
