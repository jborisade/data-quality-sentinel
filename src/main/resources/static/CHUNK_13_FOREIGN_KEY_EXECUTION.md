# Chunk 13 — FOREIGN_KEY rule execution

## Purpose

Chunk 13 completes the initial rule types. A `FOREIGN_KEY` rule now checks that a
non-missing value in the source dataset exists in a selected column of a
second dataset owned by the same signed-in user.

## Behaviour

| Source value | Reference column | Result |
|---|---|---|
| `A100` | `A100`, `B200` | Pass |
| `B200` | `A100`, `B200` | Pass |
| `C300` | `A100`, `B200` | Fail |
| `a100` | `A100`, `B200` | Fail (case-sensitive) |
| Empty or whitespace-only | Any | Pass (skipped) |

Rules:

- `refDatasetId` must be a positive integer and must not equal the source
  dataset ID.
- The referenced dataset must belong to the current authenticated user.
- `refColumn` must match exactly one original CSV header in the reference
  dataset. Missing or duplicate matching headers are rejected.
- Both dataset ownership and reference-column metadata are rechecked when the
  run executes. A value stored in `rules.rule_config` is not treated as proof
  of permission.
- Matching is exact, case-sensitive string equality. Values are not trimmed,
  reformatted, case-folded or converted to numbers.
- Reference-column duplicates are allowed. One matching value is sufficient.
- Missing reference values are ignored. If the reference dataset is empty or
  its selected column contains no non-missing values, every populated source
  value fails.
- Missing source values pass FOREIGN_KEY; combine it with `NOT_NULL` when
  the source value is mandatory.

## Implementation

- `RawDatasetRepository.findColumnRowsAfter` reads one generated `cN` column
  in batches using the numeric 1-based column position. It returns row numbers
  so paging remains correct even if row numbers are not contiguous.
- `ValidationRunService.resolveForeignKeyColumns` rechecks that each reference
  dataset belongs to the signed-in user, confirms the exact reference header
  exists once, and confirms its raw table is available before a run is created.
- During execution, the same ownership and metadata checks are repeated.
  Each distinct `(reference dataset, column)` pair is scanned once in batches
  of 1,000. Non-missing reference keys are held in a `HashSet`; multiple rules
  targeting the same pair share the set.
- `BasicRuleEvaluator.foreignKeyFailureReason` skips missing source values and
  otherwise checks exact membership. A non-match produces:
  `Value does not exist in the referenced dataset`.
- Every failure flows through the existing result pipeline: one rejected-row
  parent per failed source row, one detail per failed rule, per-rule counts,
  and the row-based quality score. No schema migration is required.
- Reference ownership failures use a generic response that does not disclose
  whether another user's dataset exists. Invalid reference columns are rejected
  before creating a RUNNING run.

## Manual test

1. Upload a reference dataset with an `id` column containing `A100`, `B200`,
   a duplicate `A100`, and a blank value.
2. Upload a source dataset with an `account_id` column containing `A100`,
   `B200`, `C300`, blank, whitespace-only and `a100` values.
3. Create a FOREIGN_KEY rule on `account_id`, choosing the reference dataset
   and `id` column. Run validation.
4. Confirm `A100` and `B200` pass. Confirm `C300` and `a100` fail. The duplicate
   reference value does not cause an error.
5. Confirm blank and whitespace-only source values pass FOREIGN_KEY. Add a
   NOT_NULL rule to the same source column and verify those rows then fail.
6. Attempt to reference the source dataset itself, a dataset owned by another
   account, a missing dataset, a missing reference header and a duplicate
   reference header. Requests should be rejected without exposing another
   user's dataset existence, and no RUNNING run should be created.
7. Test an empty reference dataset and a reference column containing only
   blank values. Populated source values should fail; missing source values
   should still be skipped.
8. Confirm failed rows are saved once in `rejected_rows`, with a FOREIGN_KEY
   detail for each failing row. A row failing multiple rules counts once in
   the overall failed-row score.
9. Re-run the same dataset and confirm each run has isolated results.

## Verification status

- Foreign-key evaluator test cases were added for exact membership, case
  sensitivity, missing values, empty reference sets and missing lookup data.
- Run-preparation tests were added for valid same-user references, inaccessible
  reference datasets and missing reference columns. These are project JUnit
  tests and have not yet been executed through Maven.
- `RawDatasetRepository` and the service use positive numeric dataset IDs and
  validated numeric column positions to build SQL identifiers. Uploaded header
  names and cell values remain bound/read as data.
- JavaScript syntax checks and ZIP integrity checks are performed for this
  chunk. Full Maven compilation, full JUnit execution and live MySQL testing
  were not available in this environment, so end-to-end database behaviour
  still needs local verification.

## Files changed

- `src/main/java/com/hackcamp/data_quality_sentinel/repository/RawDatasetRepository.java`
- `src/main/java/com/hackcamp/data_quality_sentinel/service/BasicRuleEvaluator.java`
- `src/main/java/com/hackcamp/data_quality_sentinel/service/ValidationRunService.java`
- `src/main/java/com/hackcamp/data_quality_sentinel/controller/ValidationRunController.java`
- `src/test/java/com/hackcamp/data_quality_sentinel/BasicRuleEvaluatorTests.java`
- `src/test/java/com/hackcamp/data_quality_sentinel/ValidationRunServiceTests.java`
- `CONTRACT.md`, `INTEGRATION.md`, `INTEGRATION_STATUS.md`, `MANUAL_TEST.md`
  and `README.md`
