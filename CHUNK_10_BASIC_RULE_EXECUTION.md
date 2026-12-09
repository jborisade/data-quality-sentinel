# Chunk 10 — Basic rule execution

## Purpose

Chunk 10 turns the run record from Chunk 9 into a working synchronous validator.
It implements `NOT_NULL` and `UNIQUE` only. The other rule types remain saved
as definitions, but a run is rejected before creating a run record while any
unsupported rule type is active. This avoids silently treating an unevaluated
rule as passing.

## What happens when a user starts a run

`POST /api/datasets/{datasetId}/runs` now:

1. Gets the user ID from the authenticated session.
2. Checks that the dataset belongs to that user.
3. Loads active rule definitions and verifies that every active rule is
   supported by this stage.
4. Checks the actual row count in the generated raw data table.
5. Creates the `RUNNING` row.
6. Reads the raw table in batches of up to 1,000 rows to identify duplicate
   values for each UNIQUE column.
7. Reads the rows in batches again and executes NOT_NULL and UNIQUE checks.
8. Saves rejected rows, per-rule counts and the completed run in one
   transaction.
9. Returns the completed report object with HTTP 200.

## Rule behaviour implemented

| Rule | Behaviour |
|---|---|
| `NOT_NULL` | Fails SQL NULL, empty string and whitespace-only values. |
| `UNIQUE` | Ignores missing values. Compares exact, case-sensitive values. Every row in a duplicated group fails, including the first occurrence. |

The raw dataset is never changed by validation. Original values are preserved
in the rejected row JSON snapshot and individual rejected-value details.

## Scoring

A source row passes only when every active rule passes. A row failing two
rules is counted once in `runs.failed_rows`, but produces two detail records.

`score = passedRows / totalRows * 100`, rounded to two decimal places using
`BigDecimal` and `HALF_UP`.

## Database changes

An idempotent startup migration creates `rejected_row_details` and ensures
unique keys on `(run_id, rule_id)` in `rule_results` and `(run_id, row_num)` in
`rejected_rows`. `schema.sql` also includes these structures for fresh setups.

- `rejected_rows`: one parent record per distinct failed source row, including
  the full row snapshot as ordered JSON values.
- `rejected_row_details`: one child record per failed row-rule pair, including
  the rule type, source column, column index, exact rejected value and reason.
- `rule_results`: one summary record per active rule and completed run.

## Transaction and failure handling

The execution writes are transactional. If an exception occurs during
validation or persistence, the execution transaction rolls back. The
controller then changes the already-created run from `RUNNING` to `FAILED` in
a separate transaction. It returns a generic error to the browser and does
not include SQL details or CSV cell contents in the response.

## Frontend changes

The report page's **Run rules now** button is enabled. After a successful run,
it displays the returned score and per-rule passed/failed counts without
calculating the score in JavaScript. The page explains that the rejected-row
records are stored; paginated retrieval is connected in a later chunk.

## Files added or changed

- `BasicRuleEvaluator.java`
- `RawDatasetRow.java`
- `RuleResultSummary.java`
- `CompletedRunResponse.java`
- `RuleFailureDetail.java`
- `RejectedRowDraft.java`
- `UnsupportedRuleTypesException.java`
- `ValidationResultSchemaMigration.java`
- Updated `RawDatasetRepository.java`
- Updated `ValidationRunRepository.java`
- Updated `ValidationRunService.java`
- Updated `ValidationRunController.java`
- Updated `schema.sql`, `CONTRACT.md`, `INTEGRATION_STATUS.md` and frontend
  report page.

## Verification

Automated tests cover the basic evaluator's missing-value rules, exact/case-
sensitive UNIQUE behaviour, and the requirement that all members of a
duplicate group fail. JavaScript syntax and ZIP integrity are checked during
packaging. Maven/JUnit and live MySQL checks must still be run locally if the
build environment cannot resolve Maven Central.

## Manual test checklist

1. Create a dataset with two or more columns.
2. Add a NOT_NULL rule to a column with a blank cell. Run it and confirm the
   run completes with one or more rejected rows.
3. Add a UNIQUE rule to a column where a value occurs twice. Confirm that both
   duplicate rows are rejected, not just the second row.
4. Add a duplicate value with different letter case and confirm it is not
   treated as a duplicate (`ABC` and `abc`).
5. Add blank and whitespace-only values to a UNIQUE column and confirm they do
   not fail UNIQUE. A separate NOT_NULL rule should reject them.
6. Confirm the score uses distinct failed source rows, not the sum of failures
   across rules.
7. Confirm `rule_results` has one row per evaluated rule, `rejected_rows` has
   one row per failed source row, and `rejected_row_details` has one row per
   failed rule on each row.
8. Add a RANGE, FORMAT or FOREIGN_KEY rule and confirm the run endpoint returns
   HTTP 400 explaining that the rule type is not implemented in this stage;
   it must not create a RUNNING record.
9. Test with a dataset containing 50,000 rows and confirm the run completes
   without a single query per cell.
10. Use a second account to try to run the first account's dataset and confirm
    it receives the generic not-found response.

## Known limitations

- `RANGE`, `FORMAT` and `FOREIGN_KEY` are deliberately not executed yet.
- The paginated rejected-row read endpoint and GET run/report endpoints are
  not included in this chunk.
- Full Maven tests and live MySQL execution were not run in the build
  environment; the SQL migration should be verified against the local MySQL
  database before relying on it for a demonstration.
