# Chunk 19 — Audit log

- **Author / owner:** Aurelia (P4). Ask Aurelia about the audit log.
- **Builds on:** James's `audit_log` table (schema.sql), Shane's controllers and SecurityConfig.
- **Date:** 9 December 2026 (ported onto master 11 December 2026)

## Purpose

Record who did what and when, so the team can answer "who uploaded this?",
"who deleted that rule?" and spot attacks during the pen-test (many failed
logins, or someone trying other users' dataset IDs).

## What is recorded

| Action | When | Example details |
|---|---|---|
| `LOGIN_SUCCESS` | successful login | `email an***@example.com` |
| `LOGIN_FAILED` | wrong email or password | `email an***@example.com` |
| `ACCOUNT_LOCKED` | too many failed attempts | `email an***@example.com` |
| `LOGOUT` | logout | `email an***@example.com` |
| `DATASET_UPLOADED` | CSV saved | `file customers.csv, 6000 rows` |
| `RULE_CREATED` | rule saved | `rule 7: RANGE on age` |
| `RULE_ARCHIVED` | rule deleted (archived) | `rule 7` |
| `RUN_COMPLETED` | checks finished | `run 12, score 78.98, 6000 rows` |
| `RUN_FAILED` | checks crashed and were rolled back | `run 12` |
| `ACCESS_DENIED` | a dataset or rule that is missing or belongs to someone else | `rules of dataset 99` |

## How it works

- `AuditLogRepository` writes to `audit_log` with `?` placeholders (JdbcTemplate).
- `AuditService.record(...)` is called by the controllers after the action.
  If the log can't be written, it only logs a warning: the user's upload or
  run is never blocked by a logging problem.
- Login, failed login and logout are recorded in `SecurityConfig`'s handlers.
- `AuditLogSchemaMigration` creates the table on start-up if an older database
  doesn't have it yet (same columns as schema.sql).
- New endpoint `GET /api/me/activity`: the signed-in user's own last 50 lines.

## Security and privacy decisions

| Risk | Decision |
|---|---|
| Log injection (a file name with a line break faking an extra line) | Control characters removed from details; details cut to 500 characters |
| Personal data in logs (UK GDPR) | Emails are masked (`an***@example.com`); no passwords, cell values or row data are ever logged |
| Reading other users' logs | `/api/me/activity` uses the session user id only; there is no user id in the URL |
| Foreign-key errors from fake ids | An id that may not exist (ACCESS_DENIED) goes in `details`, not in `dataset_id` |
| Logs kept forever | `AuditLogRepository.deleteOlderThanDays(days)` is ready for a retention job |

## Tests

`AuditServiceTests` (6 tests): records lines, masks emails, blocks line-break
injection and flooding, never throws when the database is down, and only reads
the current user's 50 latest lines.

Ported onto master on 11 Dec 2026 (on top of Adil's dataset dashboard). The
full suite, 173 tests, ran against a MySQL-compatible database (MariaDB):
172 pass. The one failure,
`AuthenticationAndSessionTests.successfulLoginRotatesThePreAuthenticationSessionId`,
also failed before this change, so the audit log didn't cause it. A manual
check (register, wrong password, log in, then `GET /api/me/activity`) returned
the LOGIN_FAILED and LOGIN_SUCCESS lines with the email masked.

## Still to do

- Decide the retention period with the client and schedule `deleteOlderThanDays`.
- Optional: an "Activity" page in the frontend that calls `/api/me/activity`.
