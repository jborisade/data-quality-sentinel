# Chunk 4 — Profiling verification and regression checks

## Purpose

Chunk 4 does not add another profile feature. It adds repeatable checks for the
profiling behaviour built in Chunks 1–3, including a 50,000-row CSV that can be
uploaded through the real application and checked against known results.

## What is included

- Additional automated tests for exact large-integer precision, decimal edge
  forms, unsupported numeric formats, and processing 50,000 values.
- `PROFILE_CHUNK4_50000.csv`, a 50,000-row / six-column manual integration
  fixture (about 1.35 MB, below the application's 5 MB upload limit).
- `tools/generate_profile_chunk4_sample.py`, which recreates that CSV.
- This guide, with the expected values and security/performance checks.

No production Java or database schema changes are required for this chunk.

## Automated test commands (Windows PowerShell)

Run these from the project root, in a terminal where Java 17+ is available.

### 1. Run the profiling utility tests

```powershell
.\mvnw.cmd -Dtest=ColumnValueProfilerTests test
```

This targeted test class exercises the `BigDecimal` column accumulator. It does
not connect to MySQL. Maven still needs to resolve the project's dependencies.

### 2. Run the full test suite

```powershell
$env:DB_PASSWORD = 'YOUR_ACTUAL_MYSQL_PASSWORD'
.\mvnw.cmd test
```

The project contains a Spring Boot context-load test, so the full suite needs
the local MySQL service and `data_quality_sentinel` database to be available.
Use the password only in your own terminal; do not paste it into chat.

## End-to-end 50,000-row test

1. Start MySQL and make sure the `data_quality_sentinel` database exists.
2. Start the application:

   ```powershell
   $env:DB_PASSWORD = 'YOUR_ACTUAL_MYSQL_PASSWORD'
   .\mvnw.cmd spring-boot:run
   ```

3. Open `http://localhost:8080/login.html` and sign in.
4. Open the Upload CSV page and upload `PROFILE_CHUNK4_50000.csv`.
5. Use the upload success link to open the profile, or use the Profile link
   beside the uploaded dataset on the dashboard.
6. Check the profile values against the table below.
7. Open the browser's Network tab and note the duration of the request to
   `/api/datasets/{datasetId}/profile`. There is no hard-coded time threshold;
   record the result on the actual development machine.

## Expected profile results

The sample contains exactly 50,000 data rows and six columns.

| Column | Type | Null count | Distinct count | Minimum | Maximum |
|---|---:|---:|---:|---:|---:|
| `id` | numeric | 0 | 50,000 | `1` | `50000` |
| `metric` | numeric | 0 | 2,001 | `-1000` | `1000` |
| `category` | text | 5,000 | 4 | null | null |
| `mixed` | text | 0 | 50,000 | null | null |
| `blank` | unknown | 50,000 | 0 | null | null |
| ``customer`); DROP TABLE users; --`` | text | 0 | 1 | null | null |

The last header deliberately resembles SQL injection. It must appear as a
column name in the profile, and the upload/profile request must still succeed.
This checks that user-supplied header text is treated as data, not used as an
SQL table or column identifier.

## Two-account ownership check

1. Sign in as Account A and upload the sample.
2. Copy the numeric dataset ID from the profile page URL or the dashboard link.
3. Sign out, then sign in as Account B.
4. Open this URL, replacing `123` with Account A's dataset ID:

   `http://localhost:8080/profile.html?datasetId=123`

5. Account B must not see the profile. The backend should return HTTP 404 with
   the generic message `Dataset not found or you do not have access to it.`
6. Confirm Account B can still open a profile for a dataset that Account B owns.

Do not test cross-account privacy by changing user IDs in the browser request;
the API must derive the user ID from the authenticated server-side session.

## What to record

| Check | Result on your machine |
|---|---|
| Maven/JUnit `ColumnValueProfilerTests` | Not run; run locally |
| Same 11 test methods via local assertion harness | Passed (not a Maven/JUnit run) |
| Full Maven test suite | Not run here; requires local MySQL |
| 50,000-row CSV upload | Not run here; requires local MySQL |
| 50,000-row profile response time | Record from browser Network tab |
| SQL-looking CSV header accepted safely | Not run here; verify locally |
| Account B blocked from Account A's profile | Not run here; verify locally |

A successful source-level check is not the same as a successful live MySQL
integration test. Complete the local checks above before marking Person 3
profiling fully verified.
