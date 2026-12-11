# Chunk 18 — Quality rules (P4: Aurelia)

- **Author / owner:** Aurelia (P4, quality rules). Ask Aurelia about any rule class.
- **Builds on:** Shane's Chunks 5–13 (rule model, rule API, run engine).
- **Date:** 8 December 2026

## Purpose

The client asked for rules that handle messy input, and user-written rules are
a bonus. This chunk adds six rule types, makes every rule trim spaces, gives
each failure a clear reason, and replaces the single if/else evaluator with one
class per rule.

## What changed

- New package `rules`:
  - `Rule` interface: `check(row)` returns a failure reason or `null`.
  - `ColumnRule` abstract class: column name and 1-based position.
  - One class per rule: `NotNullRule`, `UniqueRule`, `DataTypeRule`,
    `RangeRule`, `LengthRule`, `PatternRule`, `AllowedValuesRule`,
    `DateRule`, `CrossColumnRule`, `ForeignKeyRule`.
  - `RuleFactory` turns a saved rule into the right class.
  - `RuleSettings` checks the parameters of the new rules.
  - `Values` handles trimming and safe message text.
- `RuleType` gains `DATA_TYPE`, `LENGTH`, `PATTERN`, `ALLOWED_VALUES`, `DATE`,
  `CROSS_COLUMN`. `FORMAT` is kept so rules saved earlier still run.
- `RuleParameters` gains a `settings` map for the new rules. Shane's
  five-value constructor still works.
- `QualityRuleRepository.readConfig` reads the new settings back from
  `rule_config`.
- `QualityRuleService` checks that a `CROSS_COLUMN` `otherColumn` exists once in
  the same dataset and isn't the same column.
- `ValidationRunService` builds one `Rule` object per saved rule before the
  scan, then calls `rule.check(row)`. Duplicate and reference values are
  trimmed. The parent rejection reason joins the per-rule reasons with "; ".
- `BasicRuleEvaluator` and `BasicRuleEvaluatorTests` are removed. Their test
  cases (including Shane's email list) now live in `QualityRulesTests`.

No database schema change.

## Behaviour changes to note

| Before | After |
|---|---|
| `UNIQUE`: "A2" and "A2 " were different | They are the same value |
| `FORMAT` EMAIL: " bob@x.com " failed | It passes after trimming |
| `FOREIGN_KEY`: spaces made a value fail | Both sides are trimmed (still case-sensitive) |
| "Value is missing", "Value is duplicated" | "email is empty", "customer_id 'A2' is repeated" |

## Security evidence

| Risk | Protection | Test |
|---|---|---|
| SQL in rule settings | Fixed allow-lists for types, formats, operators and patterns; unknown keys refused; no setting is ever put into SQL | `unknownOrMissingSettingsAreRefused`, `crossColumnNeedsARealDifferentColumn` |
| ReDoS (a user regex that never finishes) | 200-character regex limit, compile check on save, 200,000-step limit while matching, values over 1,000 characters not matched | `customRegexWorksButCannotFreezeTheServer`, `badCustomRegexIsRefusedBeforeSaving` |
| Huge settings | Max 50 allowed values of 100 characters each; lengths 0 to 10,000; numbers limited to 1,000 digits | `allowedValuesListIsLimited`, `rangeUsesInclusiveBoundsAndHandlesMessyNumbers` |
| Tampered `rules` row in the database | Settings checked again by `RuleFactory.checkSettings` before every run | `savedSettingsAreCheckedAgainBeforeARun` |
| Cell value flooding or splitting the report | Values in messages have control characters removed and are cut to 50 characters | `messagesCannotBeFloodedOrSplitByCellValues` |
| Comparing with another user's data | `FOREIGN_KEY` ownership checks unchanged (Chunk 13); `CROSS_COLUMN` only reads the same row | `ValidationRunServiceTests` |

## Tests

`./mvnw test`: 79 unit tests pass (`contextLoads` needs MySQL running).
Not yet tested end-to-end on MySQL.

## Still to do

- Frontend `rules.js`: add the six new types and their inputs to the rule form.
- Manual test on MySQL: create one rule of each type and run it on a messy CSV.
