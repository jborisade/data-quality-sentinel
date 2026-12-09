# Chunk 1 — Dataset profile foundation

## Scope completed

Implemented the first stage of `GET /api/datasets/{datasetId}/profile`.
This chunk deliberately establishes access control and the response structure;
it does not calculate statistics yet.

The endpoint:

- Gets the current database user ID from `CurrentUserHelper`.
- Returns HTTP 401 if no authenticated user ID is available.
- Rejects non-positive dataset IDs with HTTP 400.
- Looks up the dataset using both `id` and `user_id` in a parameterised query.
- Returns the same HTTP 404 response for a nonexistent dataset and a dataset owned by another user.
- Retrieves original column names from `dataset_columns`, ordered by `column_index`.
- Returns row count and original filename from `datasets`.
- Uses `unknown` for a column with no stored data type.
- Uses JSON `null` for statistics not yet calculated, rather than incorrectly reporting zero.

## Example response at this stage

```json
{
  "datasetId": 3,
  "name": "customers.csv",
  "rowCount": 1000,
  "columns": [
    {
      "name": "email",
      "type": "unknown",
      "nullCount": null,
      "distinctCount": null,
      "min": null,
      "max": null
    }
  ]
}
```

## Files changed

- `src/main/java/com/hackcamp/data_quality_sentinel/controller/DatasetProfileController.java` (new)
- `src/main/java/com/hackcamp/data_quality_sentinel/controller/UploadController.java` (uses the named `DatasetSummary` import for the existing list endpoint)
- `src/main/java/com/hackcamp/data_quality_sentinel/model/DatasetProfile.java` (new)
- `src/main/java/com/hackcamp/data_quality_sentinel/model/ProfileColumn.java` (new)
- `src/main/java/com/hackcamp/data_quality_sentinel/repository/DatasetRepository.java`
- `src/main/java/com/hackcamp/data_quality_sentinel/service/DatasetService.java`
- `CONTRACT.md`
- `INTEGRATION_STATUS.md`

## Security notes

- The browser supplies only the dataset ID. It cannot supply a user ID.
- Ownership is part of the dataset SQL query (`WHERE id = ? AND user_id = ?`).
- All values are bound JDBC parameters.
- CSV column names are returned as data; they are never inserted into SQL statements or used as identifiers.
- A missing dataset and another user's dataset produce the same 404 body to avoid confirming that another user's dataset exists.

## Manual verification

1. Start MySQL and run the application.
2. Log in as Account A and upload a CSV with at least two columns.
3. Open the dashboard and select **Profile** for that dataset.
4. Confirm the profile page shows the correct filename, row count and column names.
5. At this stage the type should show `unknown` unless a type was already stored, and the four statistic fields should display an em dash because they are not calculated yet.
6. Log out and log in as Account B. Try opening Account A's profile URL by entering its dataset ID in `profile.html?datasetId=...`.
7. Confirm Account B sees the generic “not found or you do not have access” message, not the dataset's name or columns.
8. While signed out, request `/api/datasets/3/profile` in the browser's Network tab or address bar. The API should return HTTP 401.

## Validation status

The implementation has been checked by source inspection and consistency checks against
the existing database schema and frontend response contract. A Maven build and live
MySQL run were not available in the generation environment; run the Windows commands
in the handoff message and report any compiler or runtime error before starting Chunk 2.
