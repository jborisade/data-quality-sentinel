# Chunk 15 — Run history

## What changed

This chunk implements the existing frontend contract for
`GET /api/datasets/{datasetId}/runs`.

The history endpoint is available only to an authenticated owner of the
requested dataset. The owner is read from the server-side session through
`CurrentUserHelper`; the client never supplies a user ID.

An owned dataset with no completed runs returns HTTP 200 and `[]`. A missing
or non-owned dataset returns the same generic HTTP 404 response. An
unauthenticated request returns HTTP 401, and a non-positive dataset ID returns
HTTP 400.

## Response

The endpoint returns completed runs with a score, newest first:

```json
[
  { "runId": 42, "startedAt": "2026-12-07T10:00:00Z", "score": 92.50 },
  { "runId": 41, "startedAt": "2026-12-06T10:00:00Z", "score": 81.25 }
]
```

Only `COMPLETED` runs with a non-null score are included. `RUNNING` and
`FAILED` attempts are omitted because they do not have a valid score for the
trend chart. The query orders by `started_at DESC, id DESC` for deterministic
ordering when two runs share a timestamp. The frontend sorts by time for its
chart and table presentation.

## Implementation

- `RunHistoryItem.java` is the compact response model.
- `ValidationRunRepository.findCompletedRunsForDatasetAndUser` reads from
  `runs`, joins `datasets`, filters on the session user's ID and completed
  status, and returns only the columns the page needs.
- `ValidationRunService.listCompletedRunsForUser` checks ownership before
  querying history and distinguishes an unowned dataset from an owned dataset
  with no runs.
- `ValidationRunController.listRuns` exposes the authenticated GET endpoint.
- The existing `history.js`, `index.js`, `api.js` and config paths already
  consume this response shape; they now receive live backend data instead of
  a missing-route response. The dashboard still tolerates a 404 if a dataset
  is deleted between its dataset-list and history requests.

No database migration is required.

## Verification

The added `RunHistoryServiceTests` cover owned history, an owned dataset with
no completed runs, an unowned dataset, and invalid identifiers. These tests
are source additions; run them with Maven locally. JavaScript syntax checks
and ZIP integrity checks should also be performed. The SQL query has not been
executed against the user's live MySQL database in this environment.

## Manual checks

1. Sign in and open a dataset with no previous validation runs. History should
   display the empty state and the API should return `[]`.
2. Run validation twice on an owned dataset. History should show both scores,
   with the latest run first in the API response and latest-first in the table.
3. Confirm the chart displays those two runs in chronological order.
4. Open the same history URL as a different account. The API should return the
   same generic 404 used for a missing dataset.
5. Call the endpoint while signed out; it should return HTTP 401.
6. Try dataset IDs `0`, `-1` and non-numeric text; invalid positive-integer IDs
   should not return another user's history.
7. Confirm `RUNNING` and `FAILED` runs are not included in the score trend.
