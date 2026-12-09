# Chunk 0 — Dataset listing

## What changed

- Added `GET /api/datasets` alongside the existing CSV upload endpoint.
- The endpoint gets the owner ID from `CurrentUserHelper`; it accepts no user ID from the browser.
- Added a repository query filtered by `datasets.user_id = ?` using a bound JDBC parameter.
- The response contains `id`, `name`, `rowCount`, `createdAt`, and `latestScore`. It does not expose `user_id`.
- `latestScore` is taken from the newest run with `status = 'COMPLETED'` and a non-null `completed_at`. If there is no completed run, it is JSON `null`.
- The dashboard now tolerates a 404 from `GET /api/datasets/{id}/runs` while that separate history endpoint has not been implemented yet. It still displays datasets and their server-supplied latest score; run trends remain empty until that endpoint exists. Other errors are not hidden.

## Files changed

- `src/main/java/com/hackcamp/data_quality_sentinel/model/DatasetSummary.java` (new)
- `src/main/java/com/hackcamp/data_quality_sentinel/repository/DatasetRepository.java`
- `src/main/java/com/hackcamp/data_quality_sentinel/service/DatasetService.java`
- `src/main/java/com/hackcamp/data_quality_sentinel/controller/UploadController.java`
- `src/main/resources/static/js/pages/index.js`
- `CONTRACT.md`

## Manual test

1. Start MySQL and the application as usual.
2. Register or log in as Account A.
3. Upload a small CSV, then open `http://localhost:8080/index.html`. The uploaded dataset should appear.
4. Open browser Developer Tools → Network, select the `GET /api/datasets` request, and confirm it returns HTTP 200 with an array containing the dataset.
5. Confirm each returned object has `id`, `name`, `rowCount`, `createdAt`, and `latestScore`; before any completed validation run, `latestScore` should be `null`.
6. Register or log in as Account B and open the dashboard. Account A's dataset must not appear.
7. While signed out, request `http://localhost:8080/api/datasets`; the API should return HTTP 401 rather than dataset data.

## Notes

- No database schema change is required. This uses the existing `datasets` and `runs` tables.
- The run-history endpoint is intentionally not implemented in this chunk. The dashboard's graceful handling of its current 404 is only to keep this chunk testable; run history and sparkline data belong to the later integration chunk.
