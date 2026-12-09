# Chunk 9 — Validation run foundation

## What this chunk implements

Chunk 9 prepares a run record but deliberately does not evaluate the rules.
That keeps this stage small and avoids returning a made-up score.

### 1. Rule deletion is now soft deletion

The `rules` table has a new `is_active BOOLEAN NOT NULL DEFAULT TRUE` field.
The application adds it automatically to an existing MySQL database if it is
missing. The migration checks `information_schema.COLUMNS` first, so restarting
the app does not try to add the column twice. Existing rules become active by
default.

`DELETE /api/rules/{ruleId}` now sets `is_active = FALSE`. The rules list only
returns active rules. The Rules page calls the action **Archive** and explains
that past reports are retained. The database record is not physically deleted,
so `rule_results` foreign keys remain valid.

### 2. Starting a run

`POST /api/datasets/{datasetId}/runs` now:

1. Gets the authenticated user ID from `CurrentUserHelper`.
2. Checks that the dataset belongs to that user.
3. Loads the dataset's active rules as an in-memory snapshot, including the stable numeric source-column positions.
4. Rejects the request if no active rules exist.
5. Counts the actual records in the generated raw table.
6. Rejects a missing raw table or a dataset with zero records.
7. Inserts one `runs` row with status `RUNNING`.

The dataset owner check happens before the raw table is accessed. Raw table
names are built only from the positive numeric dataset ID; uploaded CSV headers
and cell values are not used as SQL identifiers.

### 3. Temporary response for this stage

Until the executor is connected in Chunk 10, the endpoint returns HTTP 202:

```json
{
  "runId": 91,
  "datasetId": 12,
  "startedAt": "2026-12-07T16:00:00Z",
  "status": "RUNNING",
  "totalRows": 25,
  "activeRuleCount": 2
}
```

This is intentionally not the completed report format. The report page's
**Run rules now** button is disabled for this interim stage. It will be enabled
when Chunk 10 evaluates the rules and returns the completed-run response
expected in `CONTRACT.md`.

### 4. Run status transitions

`ValidationRunRepository` and `ValidationRunService` now support guarded
transitions from `RUNNING` to either `COMPLETED` or `FAILED`. A run can only be
changed while it is still `RUNNING`, and status updates are owner-scoped.
Completion checks that `passedRows + failedRows = totalRows`, validates the
score range and rounds the score to two decimal places. A failed run clears
partial counts and the score. Chunk 10 will call these methods around rule
evaluation.

No `rule_results`, `rejected_rows` or `rejected_row_details` records are written
in this chunk.

## Main files changed

- `config/RuleSoftDeleteSchemaMigration.java` — idempotent existing-database migration.
- `schema.sql` — adds `rules.is_active` for fresh databases.
- `repository/QualityRuleRepository.java` — archive operation and active-only listing.
- `repository/RawDatasetRepository.java` — safely counts raw records.
- `model/RunStatus.java`, `RunStartResponse.java`, `ValidationRunPreparation.java`, `ActiveRuleSnapshot.java`.
- `repository/ValidationRunRepository.java` — owner checks, run insert and status transitions.
- `service/ValidationRunService.java` — validation guards and run orchestration.
- `controller/ValidationRunController.java` — authenticated POST endpoint.
- `static/js/pages/rules.js` — archive wording.
- `static/js/pages/report.js` — disables run action until execution exists.
- `ValidationRunServiceTests.java` — service tests for ownership, guards and status handling.

## Manual tests

1. Back up the `data_quality_sentinel` database before starting the updated app.
2. Start Spring Boot. On an existing database, confirm startup adds `rules.is_active`; on a new database, confirm `schema.sql` creates it.
3. Check that existing rules have `is_active = 1`.
4. Log in and archive one rule. Confirm it disappears from the active Rules list but its row remains in `rules` with `is_active = 0`.
5. Confirm the rule's historical `rule_results` would not be cascaded away by that archive operation.
6. Attempt `POST /api/datasets/{datasetId}/runs` with no active rules: expect HTTP 400 and no inserted run.
7. Attempt it for a dataset with no raw rows: expect HTTP 400 and no inserted run.
8. As a second account, attempt to start a run for another user's dataset: expect the same generic HTTP 404 as a missing dataset.
9. For an owned dataset with active rules and data rows, expect HTTP 202 and a `RUNNING` record. Do not expect a report or score yet.
10. Check the database `runs` row has the right `dataset_id`, `total_rows`, `status = 'RUNNING'`, zero passed/failed counts and a null score.

## Automated tests

Run the targeted tests:

```powershell
.\mvnw.cmd -Dtest=ValidationRunServiceTests,QualityRuleServiceTests test
```

Then run the full suite:

```powershell
.\mvnw.cmd test
```

The service tests cover successful preparation, ownership rejection before
reading data, the no-active-rules guard, the zero-row guard, count consistency,
score rounding and failure-state delegation. A live MySQL check is still
required for the schema migration, SQL statements and raw-table count.

## Known temporary limitation

The endpoint creates a `RUNNING` row but does not execute rules. This is an
intentional intermediate state, not a complete validation feature. Do not use
the endpoint for a final demo until Chunk 10 is complete. The frontend run
button is disabled so users cannot accidentally create unfinished runs from
the report page.
