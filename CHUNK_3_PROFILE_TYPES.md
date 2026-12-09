# Chunk 3 — Numeric and text column detection

## Scope

Chunk 3 extends the existing dataset profile endpoint:

`GET /api/datasets/{datasetId}/profile`

For every CSV column, the profile now reports:

- `numeric` when every non-missing value is a supported number.
- `text` when at least one non-missing value is not a supported number.
- `unknown` when every value is missing, because there is no value from which to infer a type.

For numeric columns, `min` and `max` are calculated using Java `BigDecimal`, so comparisons are numerical and do not lose precision through floating-point conversion. For text and unknown columns, both bounds are `null` because alphabetical minimum/maximum would be misleading for the current profile contract.

## Numeric input convention

A value is numeric when Java `BigDecimal` can parse it after ordinary spaces at the beginning and end are removed. This accepts signed integers, decimals and scientific notation (for example `-5`, `12.75`, `.5`, `1.` and `2.5e-3`). Commas, currency symbols, `NaN`, `Infinity`, and other non-numeric text make the entire column a text column.

To keep parsing bounded for unusually large or hostile cell values, an individual numeric literal is limited to 1,000 characters, 1,000 digits of precision and an absolute decimal scale of 1,000. A value outside those limits is treated as text. This does not affect ordinary CSV numeric values.

Missing-value handling matches Chunk 2's MySQL `TRIM()` behaviour: SQL NULL, empty strings and strings containing only ordinary spaces are missing. A tab-only value is not silently treated as missing; it makes the column text.

## Minimum and maximum

Numeric minimum and maximum are compared as `BigDecimal` values, so `35` is less than `100`, and `-3.5` is less than `0`. The returned strings use plain decimal notation. Text and unknown columns return `null` for both values.

## Performance and safety

- The dataset ownership check still occurs in `DatasetService` before the raw table is inspected.
- Missing and distinct counts remain calculated in one aggregate SQL query.
- A second ordered query scans the cell values once. The application retains only a small accumulator per column (type flag, count, minimum and maximum), not a list of all cells.
- No CSV header or cell value is used as an SQL identifier or concatenated into SQL.
- Raw table and column identifiers are generated from the positive dataset ID and stored column positions (`c1`, `c2`, etc.).
- No database schema change is required.

The endpoint therefore uses two reads of the raw table per profile request: one aggregate query for counts and one scan for type and numeric bounds. This is a deliberate trade-off to get exact decimal handling without lossy SQL floating-point casts.

## Files changed

- `src/main/java/com/hackcamp/data_quality_sentinel/repository/RawDatasetRepository.java`
- `src/main/java/com/hackcamp/data_quality_sentinel/service/ColumnValueProfiler.java` (new)
- `src/main/java/com/hackcamp/data_quality_sentinel/model/ProfileColumn.java`
- `src/main/java/com/hackcamp/data_quality_sentinel/model/DatasetProfile.java`
- `src/test/java/com/hackcamp/data_quality_sentinel/ColumnValueProfilerTests.java` (new)
- `PROFILE_CHUNK3_SAMPLE.csv` (new manual test file)

## Manual test

1. Start MySQL and the application.
2. Log in and upload `PROFILE_CHUNK3_SAMPLE.csv`.
3. Open the profile page for the uploaded dataset.
4. Confirm the `age`, `score`, `amount`, and `scientific` columns are `numeric`.
5. Confirm `age` has minimum `0` and maximum `100` (this demonstrates numeric rather than text ordering).
6. Confirm `score` has minimum `-3.5` and maximum `10.0`.
7. Confirm `amount` has minimum `-10` and maximum `1000`.
8. Confirm `mixed` is `text` and has no minimum or maximum.
9. Confirm `blank` is `unknown` and has no minimum or maximum.
10. Confirm `name` is `text` and its null count includes the empty and ordinary-spaces-only rows according to the existing Chunk 2 rules.
11. Repeat the profile request while logged in as another account and verify the other account cannot see the dataset.

## Automated tests

`ColumnValueProfilerTests` covers numeric ordering, decimals, scientific notation, mixed text/numeric data, all-missing columns, ordinary spaces versus tabs, and the defensive numeric input limits.

## Verification status

Source inspection, standalone Java compilation/tests, and ZIP integrity checks are performed for this handoff. A full Maven build and live MySQL test still need to be run on the Windows development machine because this environment does not have the team's MySQL database and cannot reliably download Maven dependencies.
