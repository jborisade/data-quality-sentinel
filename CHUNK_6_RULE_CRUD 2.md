# Chunk 6 – Create and retrieve quality rules

## What this chunk adds

This chunk builds on Chunk 5 and implements the first two rule-management API operations:

- `GET /api/datasets/{datasetId}/rules`
- `POST /api/datasets/{datasetId}/rules`

The existing `DELETE /api/rules/{ruleId}` operation is deliberately left for Chunk 7.

## Rule creation flow

1. Spring Security requires an authenticated session for `/api/**`.
2. `CurrentUserHelper` obtains the user's database ID from that session.
3. The service checks that the source dataset belongs to that user.
4. `RuleDefinitionValidator` validates the fixed rule type, source column name and exact parameter keys.
5. The repository resolves the original CSV column name to its stored `dataset_columns.id`.
6. For `FOREIGN_KEY`, the service independently checks that the referenced dataset belongs to the same user and that the reference column exists.
7. The repository stores the canonical parameter object in the existing MySQL JSON column using a parameterised INSERT.
8. The API returns the newly created rule with HTTP 201.

The backend does not trust the dataset or column dropdowns in the browser.

## Supported rule request examples

```json
{ "type": "NOT_NULL", "column": "email", "params": {} }
```

```json
{ "type": "UNIQUE", "column": "customer_id", "params": {} }
```

```json
{ "type": "RANGE", "column": "age", "params": { "min": 18, "max": 120 } }
```

```json
{ "type": "FORMAT", "column": "email", "params": { "format": "EMAIL" } }
```

```json
{ "type": "FOREIGN_KEY", "column": "account_id", "params": { "refDatasetId": 20, "refColumn": "id" } }
```

## Security points

- The caller's user ID is never accepted from the request body or URL.
- Missing and non-owned source datasets return the same generic 404 response.
- Foreign-key references are restricted to datasets owned by the same user.
- Column names are matched exactly against stored CSV metadata.
- Duplicate header names are rejected as ambiguous because this API contract identifies columns by name.
- SQL statements use bound parameters. Uploaded header text is never inserted into SQL identifiers.
- Rule type values and parameter keys are allow-listed by the Chunk 5 validator.
- The existing CSRF protection remains enabled for POST requests.

## Database changes

No migration is needed. Rules are stored in the existing `rules` table:

- `dataset_id`
- `dataset_column_id`
- `rule_name`
- `rule_type`
- `rule_config`
- `description`

`rule_config` is stored as a JSON object. The generated display name is kept within the existing `VARCHAR(100)` limit.

## Manual test plan

1. Log in as Account A and upload a dataset containing an `email` column.
2. Open that dataset's Rules page.
3. Add a `NOT_NULL` rule for `email`.
4. Refresh the page and confirm the rule remains listed.
5. Add a `RANGE` rule with numeric minimum and maximum values.
6. Add a `FORMAT` rule with `EMAIL`.
7. Upload a second dataset owned by Account A, then create a `FOREIGN_KEY` rule that references one of its columns.
8. Try a missing source column and confirm the API returns HTTP 400.
9. Try reversed RANGE bounds and unsupported rule types/parameters; confirm they are rejected.
10. Log in as Account B and request Account A's rules endpoint; it must return HTTP 404 without revealing the rules.
11. As Account A, try a FOREIGN_KEY reference to Account B's dataset; it must return HTTP 404.
12. Confirm the browser includes the CSRF header for rule creation.

## Current scope limitations

- Rule deletion is not implemented in this chunk; it is scheduled for Chunk 7. The rules page therefore shows a note instead of an active delete button.
- Rules are definitions only. No validation run is executed here; that belongs to Person 5.
- This environment could not download Maven from Maven Central, so a full Maven build and live MySQL test could not be completed here. Run the commands below on the development machine.

## Local verification commands

```powershell
.\mvnw.cmd -Dtest=RuleDefinitionValidatorTests,QualityRuleServiceTests test
```

Then run the application:

```powershell
$env:DB_PASSWORD = 'YOUR_ACTUAL_MYSQL_PASSWORD'
.\mvnw.cmd spring-boot:run
```
