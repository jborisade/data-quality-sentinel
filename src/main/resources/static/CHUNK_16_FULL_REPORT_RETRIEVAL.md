# Chunk 16 — Full individual report retrieval

## Purpose

A user can now open an earlier validation run from the History page and load
its saved report without executing the rules again.

## Endpoint

`GET /api/runs/{runId}`

The response matches the completed validation response produced by
`POST /api/datasets/{datasetId}/runs`:

- run and dataset IDs;
- start and completion timestamps;
- status;
- saved quality score;
- total, passed and failed source-row counts;
- one pass/fail summary for every rule evaluated by the run.

The score and rule counts are read from MySQL. The browser does not recalculate
them.

## Status and access behaviour

| Situation | Response |
|---|---|
| Signed-in owner, completed run | HTTP 200 with the full report |
| Unauthenticated request | HTTP 401 |
| Missing or another user's run | Generic HTTP 404 |
| Invalid/non-positive run ID | HTTP 400 |
| Owned run still RUNNING | HTTP 409; no partial report |
| Owned run with FAILED status | HTTP 409; no partial report |

The current user ID comes from `CurrentUserHelper`. Repository queries repeat
the ownership join for both the run header and the rule-result rows.

## Historical rule handling

The report query deliberately does not filter out inactive rules. Chunk 7
changed rule deletion to soft deletion, so a rule archived after a run remains
available for that run's historical breakdown.

The report's rule type and column label are loaded from the stored rule and
column records, while passed/failed counts are loaded from `rule_results`.
There is no need to recalculate the old validation result.

## Frontend

The existing `report.js` already calls `getRun(runId)` when the URL contains
both `datasetId` and `runId`. The History table already creates links with
those query parameters. Implementing the backend endpoint completes that
path; no frontend page changes or new JavaScript API helper were required.

## Database changes

No schema migration is required. The implementation reads the existing
`runs`, `rule_results`, `rules` and `dataset_columns` tables.

## Verification and limitations

- JavaScript syntax checks: all frontend JavaScript files passed `node --check`.
- POM XML validation: passed.
- Changed repository, service, controller and test sources: compiled
  independently against minimal Spring/Jackson/JUnit stubs.
- Focused service harness: five checks passed for completed, RUNNING, FAILED,
  missing/non-owned and invalid-ID cases.
- Full Maven build/JUnit run: not completed. The Maven wrapper could not
  download Maven 3.10.2 from Maven Central in this environment.
- MySQL: the SQL has not been exercised against the user's local database.

Manual checks are listed in `MANUAL_TEST.md` under Chunk 16.
