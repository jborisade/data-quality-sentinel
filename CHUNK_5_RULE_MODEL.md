# Chunk 5 — Quality Rule Data Model

## Scope

This chunk defines and validates the rule representation used by Person 4. It
intentionally does **not** add the HTTP endpoints, database reads/writes, or rule
execution. Those belong to the next chunks. Existing login, upload and profile
behaviour is left unchanged.

## Supported rule types

| API/database type | Display label | Parameters |
|---|---|---|
| `NOT_NULL` | Not empty | `{}` |
| `UNIQUE` | Unique | `{}` |
| `RANGE` | Numeric range | `{ "min": number, "max": number }` |
| `DATE_RANGE` | Date range | `{ "minDate": "YYYY-MM-DD", "maxDate": "YYYY-MM-DD" }` |
| `FORMAT` | Format | `{ "format": "EMAIL" }` or `{ "format": "DATE" }` |
| `FOREIGN_KEY` | Must exist in another dataset | `{ "refDatasetId": positiveInteger, "refColumn": string }` |

The allowed `FORMAT` values are deliberately restricted to `EMAIL` and `DATE`.
`DATE` accepts strict Gregorian calendar dates in `YYYY-MM-DD` form with years `0001` onwards. `DATE_RANGE`
uses real, inclusive ISO date bounds. Arbitrary regular expressions and custom
format strings are not accepted.

More format values require an explicit
code change and tests; arbitrary regular expressions or SQL fragments are not
accepted as rule configuration.

## API request/response shape

Create request:

```json
{
  "type": "RANGE",
  "column": "age",
  "params": { "min": 0, "max": 120 }
}
```

Rule response:

```json
{
  "id": 1,
  "type": "RANGE",
  "column": "age",
  "params": { "min": 0, "max": 120 }
}
```

The source dataset ID is carried in the URL, not trusted from a JSON request
body. The authenticated user ID is always taken from `CurrentUserHelper` in the
future controller/service layer.

## Existing database storage mapping

No schema migration is needed for this chunk. The existing `rules` table is
suitable:

- `dataset_id`: the source dataset to which the rule belongs.
- `dataset_column_id`: the row in `dataset_columns` selected by the rule. The
  stored header text is not used as an SQL identifier.
- `rule_type`: the exact enum name (`NOT_NULL`, `UNIQUE`, `RANGE`,
  `DATE_RANGE`, `FORMAT`, `FOREIGN_KEY`).
- `rule_config`: JSON containing only the validated `params` object.
- `rule_name`: the short display label from `RuleType` (the database column is
  limited to 100 characters).
- `description`: optional human-readable explanation; it is not executable.

For example, a `RANGE` rule for `age` is stored conceptually as
`rule_type = 'RANGE'`, `rule_config = {"min": 0, "max": 120}`, and
`dataset_column_id` points at the matching `dataset_columns.id`.

## Validation decisions

- Rule type values are exact and case-sensitive. Unknown types are rejected.
- `column` must be a non-empty string of at most 255 characters. The next
  chunk must verify that it matches a real column belonging to the source
  dataset and resolve it to `dataset_column_id`.
- Parameter keys are strict. Missing keys and unexpected keys are rejected;
  the server never silently ignores unknown configuration fields.
- `RANGE` bounds must be JSON numbers, finite, within defensive precision
  limits, and `min <= max`. Numeric strings are rejected. `BigDecimal` keeps
  decimal values exact.
- `DATE_RANGE` requires exactly `minDate` and `maxDate`, as real ISO
  `YYYY-MM-DD` dates (year `0001` or later), ordered from earliest to latest.
- `FORMAT` accepts only the fixed enum values `EMAIL` and `DATE`.
- `FOREIGN_KEY` requires a positive integral dataset ID, a non-empty reference
  column name of at most 255 characters, and a different dataset from the
  source dataset. The next chunk must additionally verify that the referenced
  dataset belongs to the same authenticated user and that the reference
  column exists in it.
- `NOT_NULL` and `UNIQUE` accept an empty parameter object only.

## Duplicate header names

The CSV importer currently stores original headers and a generated positional
raw column (`c1`, `c2`, and so on). Since the present frontend sends a column
name rather than a column index, the next chunk must reject a requested column
name if it matches more than one header in the same dataset. It must not guess
which duplicate header the user intended. The same rule applies to a foreign-key
reference column.

## New code

- `model/RuleType.java` — fixed allow-list and display names.
- `model/RuleFormat.java` — fixed allow-list of supported formats.
- `model/RuleCreateRequest.java` — incoming request shape.
- `model/RuleParameters.java` — typed configuration and strict parameter validation.
- `model/ValidatedRuleDefinition.java` — validated definition for the service layer.
- `model/QualityRule.java` — response shape expected by the existing rules page.
- `service/RuleDefinitionValidator.java` — validates the request before persistence.
- `RuleDefinitionValidatorTests.java` — unit tests for accepted and rejected requests.

## Tests

Run the focused tests from the project root:

```powershell
.\mvnw.cmd -Dtest=RuleDefinitionValidatorTests test
```

Then run the full existing test suite:

```powershell
.\mvnw.cmd test
```

This chunk has no database migration and no new API route. Existing rule page
calls will still not work against the live backend until Chunk 6 adds the rule
CRUD endpoints.
