# Chunk 19 — PDF report download

## Purpose

The client asked for a report that is "downloadable and easy to read". The
Report page now has a **Download PDF report** button next to **Download clean
CSV**.

## Endpoint

`GET /api/runs/{runId}/report.pdf` returns `application/pdf` as an attachment
named `report_<dataset>_run<runId>.pdf`. Access rules are the same as Chunk 20
(401 / generic 404 / 400 / 409).

## What is in the PDF

1. Title, dataset name and the run's start and finish times (UTC).
2. Quality score and the rows checked / passed / rejected.
3. A "Rule results" table: rule type, column, passed, failed.
4. A "Rejected rows" table with the first 200 failed checks (row, column,
   value, reason). If there are more, the PDF says how many and points to the
   Report page.

Every number is read from the saved run (`ValidationRunRepository.findCompletedRunForUser`),
the same data as `GET /api/runs/{runId}`. Nothing is recalculated, so the PDF
always matches the on-screen report.

## Library

PDFs are built with **OpenPDF 2.0.5** (`com.github.librepdf:openpdf`), an
open-source (LGPL/MPL) library that runs on Java 17. It is the only new
dependency in `pom.xml`. Maven downloads it the first time you build.

## Security notes

- Cell values are added as plain text (`Phrase`), so nothing in the data is
  treated as markup or a link.
- Values are cut to 100 characters and the rejected list to 200 entries, so
  one huge dataset can't create a huge PDF and slow the server for others.
- Ownership is checked before any data is read. Responses use
  `Cache-Control: no-store` and `X-Content-Type-Options: nosniff`.

## Frontend

`report.js` shows the two download buttons under the score. `api.js`
`downloadFile()` fetches the file with the session cookie. If the server
answers with an error, the page shows the same safe message as other
requests instead of saving a broken file. Pages still never call `fetch`
themselves.

## Verification

- `ExportServiceTests.reportPdfIsARealPdf`: the file name is right, the type
  is `application/pdf` and the bytes start with `%PDF-`.
- Full `mvn test`: same result as Chunk 20 (new tests pass; only the existing
  MySQL-dependent context tests error).
- Open a real downloaded PDF by hand (see `MANUAL_TEST.md`).

## Limitations

- The built-in Helvetica font covers English and Western European letters.
  Letters from other alphabets may show as blanks in the PDF; they are still
  correct in the CSV.
- Only the first 200 rejected entries are in the PDF by design.
