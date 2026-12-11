# Chunk 11 — RANGE rule execution

## Purpose

Chunk 11 extends the existing validation executor so a user can run `RANGE`
rules as well as `NOT_NULL` and `UNIQUE`. It does not implement FORMAT or
FOREIGN_KEY yet.

## Rule behaviour

A RANGE rule compares a non-missing cell against the saved `min` and `max`
bounds. Both bounds are inclusive:

```text
min <= value <= max
```

Examples for `min = 0` and `max = 120`:

| Cell value | Result | Explanation |
|---|---|---|
| `0` | Pass | Equal to the inclusive minimum |
| `18` | Pass | Within the range |
| `120` | Pass | Equal to the inclusive maximum |
| `18.5` | Pass | Decimal values are supported |
| `-1` | Fail | Below the minimum |
| `120.01` | Fail | Above the maximum |
| `eighteen` | Fail | Not a number |
| blank / whitespace-only | Pass | Missing values are skipped by RANGE |

Use a separate `NOT_NULL` rule when the value must also be present. A row can
therefore fail both rules and is still counted only once in the overall
`failedRows` score calculation.

## Numeric handling

- Values are parsed and compared with `BigDecimal`; floating-point arithmetic
  is not used.
- Signed decimals and scientific notation are accepted.
- Leading and trailing ordinary spaces are ignored.
- Empty and whitespace-only values are skipped before numeric parsing.
- Non-empty values that cannot be parsed fail with `Value is not a valid number`.
- Values below or above the bounds receive a reason containing the relevant
  configured minimum or maximum.
- To match the profile parser's defensive limits, numeric text longer than
  1,000 characters, precision above 1,000 digits or absolute scale above 1,000
  is treated as non-numeric.
- Saved rule configuration is checked before creating a RUNNING run. Missing,
  non-numeric or reversed bounds are rejected rather than creating an
  incomplete run.

## Implementation changes

- `BasicRuleEvaluator.java` now evaluates RANGE values and validates saved
  bounds.
- `ValidationRunService.java` allows RANGE in its supported-rule check. The
  existing second scan applies the rule, counts failures and persists them
  through the same rejected-row/detail tables used by the earlier rules.
- `ValidationRunController.java` documents the expanded rule support.
- Tests cover inclusive bounds, decimal/scientific values, below/above-range
  failures, non-numeric/extreme values, missing values and invalid saved bounds.
- `CONTRACT.md`, `INTEGRATION_STATUS.md`, `README.md` and `MANUAL_TEST.md` are
  updated for Chunk 11.

## No database migration

RANGE uses the existing `rules.rule_config` JSON values (`min` and `max`) and
existing `rule_results` / `rejected_row_details` storage. No new table or
column is required.

## Manual verification

1. Upload a CSV containing numeric values inside and outside the intended
   range, decimal values, non-numeric text and missing values.
2. Create a RANGE rule and run the dataset.
3. Confirm both endpoints pass, values outside the range fail, and non-numeric
   non-empty values fail.
4. Check the rejected details include the configured boundary reason.
5. Add NOT_NULL to the same column and confirm missing rows now fail that rule
   while RANGE itself continues to skip missing values.
6. Check the score counts each rejected source row only once even if it fails
   both RANGE and NOT_NULL.
7. Confirm FORMAT and FOREIGN_KEY are still rejected before a run is created.

## Verification status

The ZIP integrity and source-level checks are performed when packaging. The
JUnit tests have been added but must be executed with Maven. Maven compilation,
JUnit execution and live MySQL integration are not claimed as passing unless
those checks are run successfully in the target environment.
