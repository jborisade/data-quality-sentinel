# Chunk 12 — FORMAT / EMAIL rule execution

## Purpose

Chunk 12 extends the existing validation executor so users can execute the
fixed `FORMAT` rule with `format: EMAIL`. The endpoint now supports
`NOT_NULL`, `UNIQUE`, `RANGE` and `FORMAT` (`EMAIL`). `FOREIGN_KEY` remains
outside this chunk and is still rejected before a run is created.

## Rule behaviour

A FORMAT rule checks the syntax of a non-missing value. It does not check
whether the mailbox exists, whether the domain accepts mail, or whether a
person controls the address.

| Value | Result | Explanation |
|---|---|---|
| `person@example.com` | Pass | Common address form |
| `first.last+tag@sub.example.co.uk` | Pass | Dots, plus-tag and subdomain |
| `a_b@my-domain.io` | Pass | Underscore in local part and hyphen in domain label |
| `O'Neil@example.org` | Pass | Apostrophe in local part |
| `person@` | Fail | Missing domain |
| `@example.com` | Fail | Missing local part |
| `person@example` | Fail | Missing top-level domain separator |
| `person..name@example.com` | Fail | Consecutive local-part dots |
| `person@example..com` | Fail | Empty domain label |
| `person@@example.com` | Fail | More than one `@` |
| `person@example.c` | Fail | Top-level domain is too short |

Missing values (SQL NULL, empty strings or whitespace-only strings) are
skipped by FORMAT. Add a separate NOT_NULL rule when the email must be present.
A non-missing value is checked exactly as stored. Leading/trailing spaces are
not silently trimmed and cause the value to fail the format check.

## Practical syntax subset — not full RFC validation

The check is intentionally fixed in server code. A user cannot submit a
regular expression or executable expression as rule configuration.

The currently accepted subset is:

- An address no longer than 254 characters.
- Exactly one `@` separator.
- A local part from 1 to 64 characters, using ASCII letters, digits and a
  defined set of common punctuation characters. Dot-separated atoms are
  allowed; a dot cannot begin/end the local part or appear twice consecutively.
- A domain made from dot-separated labels. Labels are 1 to 63 characters,
  start and end with an ASCII letter or digit, and may contain hyphens inside.
- An alphabetic final domain label of 2 to 63 characters.

Quoted local-parts, comments, internationalised email addresses and domain
literals are not supported. This is a practical data-quality check rather than
a complete RFC parser. It must not be described as proof that an address is
deliverable or belongs to a real person.

## Implementation changes

- `BasicRuleEvaluator.java` applies the fixed EMAIL syntax check and returns
  `Value is not a valid email address` for a malformed, non-empty value.
- Missing values are skipped, matching the Chunk 8 rule contract.
- `validateFormatRule` checks stored configuration before a RUNNING record is
  created. A missing or unsupported format is rejected rather than leaving a
  run that cannot execute correctly.
- `ValidationRunService.java` includes FORMAT in its supported-rule list and
  applies it through the same row evaluation and result persistence path as
  the existing rule types.
- `ValidationRunController.java` documentation and the API contract now list
  FORMAT/EMAIL as supported. Only FOREIGN_KEY remains unsupported.
- Tests cover common valid forms, malformed values, missing-value behaviour,
  unsupported saved configuration and run preparation.

## Storage and scoring

No schema migration is required. Each EMAIL failure uses the existing
`rule_results`, `rejected_rows` and `rejected_row_details` storage. A row that
fails both FORMAT and another rule still creates one `rejected_rows` parent,
one detail per failed rule, and counts once in the overall failed-row score.

## Manual verification

1. Upload a CSV containing valid addresses, malformed values and blank cells.
2. Create a FORMAT rule and select EMAIL.
3. Confirm common valid forms pass and malformed non-empty values fail with the
   documented reason.
4. Confirm blank values pass FORMAT. Add NOT_NULL to the same column and
   confirm those blank rows fail NOT_NULL.
5. Confirm failed rows appear in rejected-row storage and per-rule failure
   counts. If a row fails multiple rules, it must count once in `failedRows`.
6. Confirm invalid saved FORMAT configuration is rejected before a run record
   is created.
7. Add a FOREIGN_KEY rule and confirm it is still rejected before run creation.

## Verification status

- The changed evaluator and its model dependencies compile with `javac` when a
  minimal local Spring `@Component` annotation stub is supplied.
- An isolated Java harness passed 4 common-valid, 14 malformed, missing-value
  and invalid-configuration checks.
- Maven compilation and the full JUnit suite could not be run because the
  Maven wrapper could not download Maven 3.10.2 from Maven Central in this
  environment. The new project JUnit tests are present but have not been run
  through the project's Maven test runner.
- No live MySQL integration test was performed.

## Files changed

- `src/main/java/com/hackcamp/data_quality_sentinel/service/BasicRuleEvaluator.java`
- `src/main/java/com/hackcamp/data_quality_sentinel/service/ValidationRunService.java`
- `src/main/java/com/hackcamp/data_quality_sentinel/controller/ValidationRunController.java`
- `src/test/java/com/hackcamp/data_quality_sentinel/BasicRuleEvaluatorTests.java`
- `src/test/java/com/hackcamp/data_quality_sentinel/ValidationRunServiceTests.java`
- `CONTRACT.md`, `INTEGRATION.md`, `INTEGRATION_STATUS.md`, `MANUAL_TEST.md` and `README.md`


## Later extension — FORMAT / DATE

The fixed `RuleFormat` allow-list now additionally includes `DATE`. It accepts
only a real Gregorian ISO calendar date in `YYYY-MM-DD` form with year `0001` or later; no custom format string or
user-provided regex is evaluated. Impossible dates (including non-leap-year
February 29, out-of-range months and invalid month lengths) fail. Null and blank
values are skipped by FORMAT and can be made mandatory with a separate
`NOT_NULL` rule. The companion `DATE_RANGE` rule accepts typed ISO `minDate`
and `maxDate` parameters and applies inclusive date bounds.
