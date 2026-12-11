# Chunk 20 — Clean data preview and CSV download

## Purpose

After a run, the user can now see and download the **clean data**: the rows
that passed every rule. Before this chunk the Report page only showed the
rejected rows, and nothing could be downloaded.

## Endpoints

| Endpoint | What it returns |
|---|---|
| `GET /api/runs/{runId}/clean?page=1&pageSize=50` | One JSON page of clean rows, with the column names |
| `GET /api/runs/{runId}/clean.csv` | Every clean row as a CSV file download |

The full shapes are in `CONTRACT.md` under "Clean data and downloads".

## How "clean" is decided

A run already saves one `rejected_rows` record per failed source row. A clean
row is any row in the dataset's raw table (`ds_<datasetId>_raw`) whose
`row_num` has no `rejected_rows` record for that run. So the clean count always
matches the run's `passedRows`, and old runs can still be exported later
without running the rules again.

- The preview uses one SQL query with `NOT EXISTS` and `LIMIT ? OFFSET ?`.
- The CSV reads the raw table in batches of 1,000 rows and skips the rejected
  row numbers, so a large file is never loaded in one query.

## Status and access behaviour

| Situation | Response |
|---|---|
| Signed-in owner, completed run | HTTP 200 |
| Unauthenticated request | HTTP 401 |
| Missing run, another user's run, RUNNING or FAILED run | Generic HTTP 404 |
| Invalid run ID, page < 1 or pageSize outside 1–100 | HTTP 400 |
| Raw table no longer exists | HTTP 409 |

Ownership is checked first (`ExportRepository.findCompletedRunDataset`) and the
raw table is read only after that check passes. The rejected-row query repeats
the ownership join as defence in depth.

## Security notes

- **SQL:** the only text added to SQL is the numeric dataset ID (table name)
  and numeric column positions (`c1`, `c2`, …). The run ID, page size and
  offset are bound parameters.
- **CSV injection:** cells starting with `=`, `+`, `@`, tab, carriage return or
  a non-numeric `-` get a leading `'`, so Excel won't run them as formulas.
  Plain negative numbers such as `-5` are left alone.
- **File name:** built only from letters, digits, `.`, `_` and `-` of the
  dataset name, so a filename can't break the download header.
- **Frontend:** headers and values are shown with `textContent` through
  `buildTable`, never as HTML.

## Code added

| File | Role |
|---|---|
| `controller/ExportController.java` | The `/clean` and `/clean.csv` routes (and the PDF route from Chunk 21) |
| `service/ExportService.java` | Builds the preview page and the CSV |
| `repository/ExportRepository.java` | Owned completed run lookup and rejected row numbers |
| `repository/RawDatasetRepository.java` | New `countCleanRows` and `findCleanRowsPage` |
| `model/CleanRow.java`, `model/CleanPageResponse.java`, `model/DownloadFile.java`, `model/ExportRunInfo.java` | Small data records |
| `static/js/api.js`, `config.js`, `pages/report.js` | `getClean`, `downloadCleanCsv`, the "Clean rows" table and the download button |

## Database changes

None. It reads the existing raw tables, `runs`, `datasets` and `rejected_rows`
(the `UNIQUE (run_id, row_num)` key already indexes the lookup).

## Verification

- `ExportServiceTests`: clean CSV keeps only passing rows and quotes commas;
  formula cells are neutralised; unsafe filenames are cleaned; a missing or
  other user's run returns nothing and never reads raw data; the preview
  pages correctly and rejects bad page sizes.
- Full `mvn test`: 132 tests ran. All 7 new tests pass. The 19 errors are the
  existing Spring context tests that need a running MySQL, the same as before
  this chunk.
- `node --check` passes for `api.js`, `config.js` and `pages/report.js`.
- Not yet run against MySQL: check it by hand (see `MANUAL_TEST.md`).
