# Chunk 2 — Basic column statistics

## Scope completed

The existing `GET /api/datasets/{datasetId}/profile` endpoint now calculates
these statistics for each stored CSV column:

- `nullCount`: values that are SQL NULL, empty strings, or strings containing only ordinary spaces. MySQL `TRIM()` is used for this check; tabs and other non-space whitespace are not normalised in this chunk.
- `distinctCount`: number of distinct non-missing values. A binary comparison
  is used so differences in letter case and surrounding spaces are retained
  (`"A"`, `"a"`, and `" A "` are three distinct values).
- `min` and `max`: smallest and largest non-missing values using the MySQL
  text collation. These are intentionally text-ordered at this stage because
  all raw columns are stored as `LONGTEXT`. Chunk 3 will classify numeric
  columns and calculate numeric minimum/maximum for them; text-column min/max
  will then be suppressed rather than presented as misleading bounds.
- Dataset `rowCount` continues to come from the dataset metadata recorded during
  upload.

## Implementation notes

- Ownership is checked against `datasets.id` and `datasets.user_id` before any
  raw-table statistics are calculated.
- Raw table names are generated only from the positive numeric dataset ID.
- Raw column identifiers are generated from the stored column position (`c1`,
  `c2`, ...), never from uploaded CSV header text.
- All uploaded values remain data; they are not concatenated into SQL.
- Statistics for all columns are calculated in one aggregate SQL query, rather
  than one round-trip per column.
- The existing upload limit is 50,000 rows and 100 columns; the profiling
  method enforces the 100-column limit before building the query.
- If metadata exists but its raw table is missing, the API returns HTTP 409
  with a clear message instead of an unhelpful SQL table-not-found error.
- No database schema changes are required.

## Files changed

- `src/main/java/com/hackcamp/data_quality_sentinel/repository/RawDatasetRepository.java`
- `src/main/java/com/hackcamp/data_quality_sentinel/service/DatasetService.java`
- `src/main/java/com/hackcamp/data_quality_sentinel/service/RawDatasetNotAvailableException.java` (new)
- `src/main/java/com/hackcamp/data_quality_sentinel/controller/DatasetProfileController.java`
- `src/main/java/com/hackcamp/data_quality_sentinel/model/ProfileColumn.java`

## Manual test

1. Start MySQL and the application.
2. Log in and upload a CSV with duplicate values, empty cells, whitespace-only
   cells, and ordinary text.
3. Open `profile.html?datasetId=<id>` for the uploaded dataset.
4. Check that `nullCount` includes empty and whitespace-only cells.
5. Check that `distinctCount` excludes those missing cells and counts duplicates
   only once. Values that differ only by surrounding spaces are still separate
   distinct values at this stage.
6. Check that `min` and `max` follow the database's text collation in this
   chunk. For example, text ordering of `"100"` and `"20"` is not numeric
   ordering; Chunk 3 corrects that for numeric columns.
7. Repeat using a second account and verify it cannot retrieve the first
   account's profile.
8. Check an uploaded dataset containing a normal number of rows and several
   columns to confirm the endpoint returns all columns.

## Verification status

Source inspection and ZIP integrity checks are performed for this handoff. A
full Maven compile and live MySQL test must be run on the Windows development
machine because the generation environment may not have access to Maven Central
or the team's MySQL instance.

## Included manual test CSV

The ZIP includes `PROFILE_CHUNK2_SAMPLE.csv`. Upload it to check counts:

| Column | Rows | Null count | Distinct count |
|---|---:|---:|---:|
| `name` | 8 | 2 | 5 |
| `age` | 8 | 1 | 7 |
| `city` | 8 | 2 | 4 |

The sample includes duplicate values, an uppercase/lowercase variation,
empty cells, spaces-only cells, and a zero. Zero must be counted as a real
value, not as missing. `age` also includes `100` and `35` to demonstrate why
numeric min/max needs the next chunk.
