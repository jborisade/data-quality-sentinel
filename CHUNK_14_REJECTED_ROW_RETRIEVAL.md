# Chunk 14 — Rejected-row retrieval

## What changed

Chunk 14 adds the read endpoint for the result rows saved by the validation
engine and connects the report page to it. It builds on Chunk 13; no earlier
validation rules or database result records are replaced.

### Endpoint

`GET /api/runs/{runId}/rejected?page=1&pageSize=50`

The endpoint returns one entry per failed row/rule pair:

```json
{
  "runId": 91,
  "page": 1,
  "pageSize": 50,
  "total": 2,
  "rows": [
    {
      "rowNumber": 14,
      "ruleId": 6,
      "column": "email",
      "value": "not-an-email",
      "reason": "Value is not a valid email address"
    }
  ]
}
```

`total` counts row-rule failures, not distinct source rows. A source row failing
three rules therefore contributes three entries to this table but only one to
the run's `failedRows` and quality-score calculation. Results are ordered by
source row number and then detail ID.

### Security and limits

- The current user ID comes from the server-side session, never a request field.
- Only completed runs belonging to that user can be read. Missing, unowned and
  non-completed runs use the same generic 404 response.
- Ownership is repeated in both count and page SQL queries.
- Page numbers are 1-based. Page sizes from 1 to 100 are accepted; the normal
  frontend page size is 50. Values outside this range receive HTTP 400.
- SQL values are bound parameters. Only the requested page is loaded.
- CSV values and failure reasons are returned as data and must be rendered as
  text; the frontend uses the existing safe table/DOM helpers.

### Frontend

The Report page now loads rejected entries after a report is displayed and
after a new validation run completes. Previous/Next pagination requests only
the selected page. The table explains that a source row can appear multiple
times when it fails multiple rules.

### Files added/changed

- `model/RejectedEntry.java` and `model/RejectedPageResponse.java`
- `service/RejectedRowService.java`
- `controller/RejectedRowController.java`
- `repository/ValidationRunRepository.java`
- `static/js/pages/report.js`
- `RejectedRowServiceTests.java`
- `CONTRACT.md`, `INTEGRATION_STATUS.md`, `MANUAL_TEST.md` and `README.md`

No schema migration is needed. Chunk 10 already created the parent/detail
storage and relevant uniqueness indexes.

## Verification

- `node --check` is run on the report module.
- The POM is parsed as XML.
- ZIP archive integrity is checked.
- Unit tests are added for ownership, pagination offsets, page bounds and empty
  pages, but the project JUnit suite must be run locally with Maven.
- No live MySQL request was executed in this environment.
