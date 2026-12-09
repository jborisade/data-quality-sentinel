# Chunk 8 — Validation and Scoring Design

## Purpose and scope

This chunk settles the validation engine's behaviour before implementation. It
is a design/contract chunk: it does **not** add run endpoints, execute rules,
write run results, or change the live database schema. Chunks 9 onward will
implement this agreed behaviour in small stages.

The design uses the existing fixed rule types from Chunk 5 and the current
CSV storage model: a dataset has a generated raw table named from its numeric
ID (`ds_<datasetId>_raw`), a stable `row_num`, and generated raw columns
(`c1`, `c2`, ...). Original CSV headers are metadata in `dataset_columns`.
Uploaded headers and cell values must never be used as SQL identifiers.

## 1. Definitions and counting

There are three different counts. They must not be confused:

| Name | Definition |
|---|---|
| Rule failure | One source row fails one particular rule. |
| Rejected entry | One row-rule failure, shown as one item in the rejected-results table. |
| Failed/rejected row | One distinct source row that fails at least one rule. |

A row that fails three rules contributes **three rule failures/rejected entries**,
but contributes only **one failed row** to the run totals and score.

`runs.passed_rows + runs.failed_rows = runs.total_rows` for every completed run.
A row passes the run only when it passes every active rule. It is counted once,
regardless of the number of rules it fails.

## 2. Quality score

Use a row-based score. Every data row has equal weight; rules are not weighted
or averaged independently.

```text
passedRows = number of distinct source rows with zero rule failures
failedRows = number of distinct source rows with one or more rule failures
qualityScore = (passedRows / totalRows) * 100
```

Store and return the score to two decimal places, using decimal arithmetic and
rounding `HALF_UP`. The score is always in the inclusive range 0.00–100.00.
The frontend displays the server's score and must not recalculate it.

Example: an eight-row dataset has two distinct rows that fail at least one
rule. `passedRows = 6`, `failedRows = 2`, and the score is `75.00`.
If one of those two rows fails two rules, the failed-row count remains two;
the rejected-entry count increases by one.

A run cannot start when the dataset has no active rules. Return HTTP 400 with a
clear message and do not create a completed run. The uploader already rejects a
CSV with no data rows; the run service must nevertheless guard against
`totalRows = 0` and return a controlled error rather than divide by zero.

## 3. Meaning of missing values

A value is considered missing when it is SQL `NULL`, an empty string, or
contains only ordinary leading/trailing whitespace after trimming. This is the
same missing-value convention used by profiling.

The rule behaviours are deliberately independent:

| Rule type | Missing value behaviour | Non-missing behaviour |
|---|---|---|
| `NOT_NULL` | Fail | Pass |
| `UNIQUE` | Pass; missing values are excluded from duplicate checking | Fail every row whose exact value occurs more than once |
| `RANGE` | Pass; use `NOT_NULL` when presence is also required | Pass when a valid number is within the inclusive bounds; fail when non-numeric or outside the bounds |
| `FORMAT` (`EMAIL`) | Pass; use `NOT_NULL` when presence is also required | Pass only when it matches the application's fixed email-format check |
| `FOREIGN_KEY` | Pass; use `NOT_NULL` when presence is also required | Pass when the exact value exists in the selected reference column; otherwise fail |

This means that a missing value does not automatically create failures for
`RANGE`, `FORMAT`, `UNIQUE`, or `FOREIGN_KEY`. If a field must be present as
well as valid, create a separate `NOT_NULL` rule for that column.

### Comparison details

- `RANGE` bounds are inclusive: `min <= value <= max`.
- Numeric values are parsed using `BigDecimal`, not floating-point conversion.
  A non-empty value that cannot be parsed as a number fails a `RANGE` rule.
- `UNIQUE` compares exact non-missing cell values. It is case-sensitive and
  does not silently trim non-empty values. Every member of a duplicated group
  fails, including the first occurrence; this avoids an arbitrary “winner”.
- `FOREIGN_KEY` uses exact, case-sensitive value equality. It checks whether
  at least one non-missing matching value exists in the referenced column; the
  referenced column does not have to be unique.
- `FORMAT` accepts only the existing `EMAIL` format value. The validator must
  be fixed in server code; rule configuration must never contain a user-supplied
  regular expression or executable expression. The implementation should use
  a documented practical email syntax check and must not claim full RFC
  validation.

The exact raw value is retained for reporting. Missing detection can trim for
the purpose of deciding whether a value is blank, but the system must not
rewrite the source value stored in the dataset.

## 4. Row numbering

`rowNumber` is the 1-based data-record number after the CSV header. The header
is not row 1. The value corresponds to `row_num` in the generated raw table.
It is a CSV record ordinal, not a physical text-file line number; quoted CSV
fields may contain line breaks.

## 5. Persisting run results

The existing schema is a starting point, but one additional table is required
to represent the frontend's per-rule rejected entries without duplicating full
row JSON for every failure.

### `runs` — one record per run

Use the existing columns:

- `dataset_id`
- `started_at`, `completed_at`, `status`
- `total_rows`, `passed_rows`, `failed_rows`
- `quality_score`

A successful run ends with `status = 'COMPLETED'` and a non-null
`completed_at`. `RUNNING` is the in-progress state. `FAILED` is reserved for a
run that was started but could not finish; failed runs must not expose partial
rule counts or rejected rows as if they were a completed result.

### `rule_results` — one record per active rule per completed run

Use the existing columns:

- `run_id`, `rule_id`
- `passed_count`, `failed_count`
- `status`
- `failure_message`

For each evaluated rule, `passed_count + failed_count = total_rows`.
`status` is `PASSED` when `failed_count = 0`, otherwise `FAILED`. The counts
are per rule, so summing all `rule_results.failed_count` values is **not** the
same as `runs.failed_rows` when rows fail multiple rules.

Add a unique constraint on `(run_id, rule_id)` when the migration is prepared.

### `rejected_rows` — one record per distinct failed source row

Keep the current table as the row-level parent:

- `run_id`, `dataset_id`, `row_num`
- `row_data` — JSON snapshot of the full row
- `rejection_reason` — short combined summary of the failures for this row

Add a unique constraint on `(run_id, row_num)`. Store `row_data` as an ordered
array of column objects rather than a JSON object keyed only by header name.
This preserves duplicate CSV headers and original column order. Example:

```json
{
  "values": [
    { "columnIndex": 1, "column": "email", "value": "not-an-email" },
    { "columnIndex": 2, "column": "age", "value": "-4" }
  ]
}
```

### New `rejected_row_details` — one record per row-rule failure

This detail table is required because the report page expects one rejected
entry containing `rowNumber`, `ruleId`, `column`, `value`, and `reason`.
Suggested columns:

| Column | Purpose |
|---|---|
| `id` | Primary key |
| `rejected_row_id` | Parent row in `rejected_rows` |
| `rule_id` | Rule that failed |
| `rule_type` | Snapshot of the rule type for readable history |
| `column_name` | Snapshot of the original CSV header |
| `column_index` | Stable 1-based source column position |
| `rejected_value` | Exact original cell value; nullable only if the source cell was SQL NULL |
| `reason` | Human-readable reason for this individual failure |
| `created_at` | Creation timestamp |

Create one detail record for every failed `(row_num, rule_id)` pair and enforce
uniqueness on `(rejected_row_id, rule_id)`. Index the parent ID and the access
order needed by the paginated rejected-entries endpoint. `rejected_rows` stores
one full row snapshot; details store the rule-specific reason and value.

The `GET /api/runs/{runId}/rejected` endpoint pages **detail records**, not
parent rows. Therefore its `total` is the number of rejected entries (row-rule
failures). The report's `failedRows` statistic remains the number of unique
parent rows. This matches the current report text, which says each rejected
entry shows the row and the rule it failed.

## 6. Run execution and transaction behaviour

- A run evaluates a stable snapshot of the dataset's active rule definitions
  loaded at the start of the run. There is no update-rule endpoint today; rule
  deletion must be changed to archive/soft-delete before the engine is added,
  so a concurrent deletion cannot erase rules/results midway through a run.
- A completed run, its `rule_results`, its `rejected_rows`, and its
  `rejected_row_details` must be committed atomically. If evaluation fails,
  do not leave partially written result rows. Record `FAILED` status and a
  safe error message without storing CSV contents, credentials, or SQL details.
- The request to `POST /api/datasets/{datasetId}/runs` returns only after the
  synchronous run has completed or failed. No background job is implied by
  this contract.
- At 50,000 rows, stream/query in bounded batches (target 1,000 rows per batch)
  and avoid an N+1 query per cell. Do not load every row as a collection of
  domain objects when a streaming JDBC result set or bounded batch is suitable.
- Reuse the validated stored column position (`column_index`) to generate
  `c1`, `c2`, etc. identifiers. Table names must be derived only from a
  positive server-validated dataset ID. All data values, bounds, and IDs must
  be bound parameters. Never concatenate CSV headers, cell data, rule JSON, or
  user-controlled strings into SQL identifiers or SQL fragments.
- Check the source dataset's ownership using the authenticated user ID from
  `CurrentUserHelper`. Re-check ownership of every foreign-key reference
  dataset during execution; a rule's stored `refDatasetId` is not authority.
- A rule must refer to exactly one unambiguous source column. The existing
  rule-creation code rejects duplicate column headers; preserve that behaviour.
  Apply the same rule to referenced columns.

## 7. Historical rule preservation — required adjustment before execution

The current Chunk 7 DELETE implementation physically deletes a rule. The
existing foreign key from `rule_results.rule_id` to `rules.id` uses
`ON DELETE CASCADE`, so physically deleting a rule after it has been used would
also erase its past rule-result rows. That is not acceptable for a report and
run-history feature.

Before Chunk 9/10 writes run results, change rule deletion to **soft deletion**:

1. Add `is_active BOOLEAN NOT NULL DEFAULT TRUE` to `rules`.
2. Make `DELETE /api/rules/{ruleId}` set `is_active = FALSE` instead of
   physically deleting the row.
3. The rules list and new run creation include only active rules.
4. Historical `rule_results` and rejected details remain linked to the original
   rule and can still be displayed in old reports.

The migration must be idempotent or documented as a one-time migration. Existing
rules should become active by default. Do not silently hard-delete historical
rules after runs have been introduced.

## 8. API response contract

### Completed run

`POST /api/datasets/{datasetId}/runs`, and `GET /api/runs/{runId}`, return:

```json
{
  "runId": 12,
  "datasetId": 3,
  "startedAt": "2026-12-07T10:00:00Z",
  "completedAt": "2026-12-07T10:00:02Z",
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

`failedRows` is the count of distinct failed source rows. Rule `failed` counts
are per-rule failure counts and can sum to more than `failedRows`.

### Rejected entries

`GET /api/runs/{runId}/rejected?page=1&pageSize=50` returns one row-rule
failure per item. `total` is the number of detail records across all pages.
The endpoint must order by source `row_num`, then detail ID, and enforce the
owner check through the run's dataset.

## 9. Worked example

Dataset with four rows and two rules:

- Row 1 passes both rules.
- Row 2 fails `NOT_NULL` and `FORMAT`.
- Row 3 passes both rules.
- Row 4 fails `FORMAT`.

Results:

| Measure | Value |
|---|---:|
| Total rows | 4 |
| Passed rows | 2 |
| Failed rows (unique) | 2 |
| Rule failures / rejected entries | 3 |
| Score | 50.00% |

Per-rule results:

| Rule | Passed | Failed |
|---|---:|---:|
| `NOT_NULL` | 3 | 1 |
| `FORMAT` | 2 | 2 |

The two rejected parent rows have three detail records between them.

## 10. Chunk 9 implementation checklist

Chunk 9 should implement only the run-record foundation, not all rule execution:

1. Add run request/response models and a repository for owner-scoped dataset
   lookup, active-rule retrieval, and run-record persistence.
2. Add `POST /api/datasets/{datasetId}/runs` with authentication, dataset
   ownership, positive ID validation, and the no-active-rules/zero-row guards.
3. Create the `RUNNING` record and implement safe completion/failure status
   handling without partially persisted results.
4. Do not yet evaluate rules or write `rule_results`/rejected rows; those are
   separate later chunks.
5. Add tests for unauthenticated requests, cross-user dataset IDs, missing
   datasets, no active rules, and run status persistence.

## Acceptance checklist for Chunk 8

- [x] Unique failed rows are distinguished from per-rule failures.
- [x] A row failing multiple rules counts once in `failedRows`.
- [x] The score formula is explicit and uses two decimal places.
- [x] Missing-value behaviour is defined for every supported rule type.
- [x] Numeric bounds, uniqueness, foreign-key equality and row numbering are defined.
- [x] Storage is defined for one row with multiple failures.
- [x] The current hard-delete/history problem is documented with a required fix.
- [x] The 50,000-row performance and multi-user security constraints are explicit.
- [x] The frontend API response and paging semantics are unambiguous.
