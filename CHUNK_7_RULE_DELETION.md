# Chunk 7 — Delete quality rules

## Original implementation

Chunk 7 originally added `DELETE /api/rules/{ruleId}` as a physical delete.
The route checked ownership and the Rules page confirmed the action.

## Correction made in Chunk 9

Chunk 9 changes this operation to soft deletion because `rule_results.rule_id`
uses `ON DELETE CASCADE`. The endpoint now sets `rules.is_active = FALSE`
instead of deleting the row. Active rules disappear from the Rules page and
are excluded from future runs, but the original rule record remains available
to historical reports.

The existing endpoint and browser helper remain unchanged:

- `DELETE /api/rules/{ruleId}`
- HTTP 204 for a successful archive.
- HTTP 404 for a missing rule or a rule not owned by the current user.
- HTTP 400 for an invalid ID and HTTP 401 when unauthenticated.

The frontend labels the action **Archive**, explains that past reports are
kept, and refreshes the active-rule list after success.

See `CHUNK_9_RUN_FOUNDATION.md` for the idempotent schema migration and
manual tests.
