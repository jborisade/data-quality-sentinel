package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.model.ActiveRuleSnapshot;
import com.hackcamp.data_quality_sentinel.model.RuleType;
import com.hackcamp.data_quality_sentinel.service.BasicRuleEvaluator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BasicRuleEvaluatorTests {

    private final BasicRuleEvaluator evaluator = new BasicRuleEvaluator();

    @Test
    void notNullRejectsNullEmptyAndWhitespaceOnlyValues() {
        ActiveRuleSnapshot rule = rule(RuleType.NOT_NULL);
        assertEquals("Value is missing", evaluator.failureReason(rule, null, Set.of()));
        assertEquals("Value is missing", evaluator.failureReason(rule, "", Set.of()));
        assertEquals("Value is missing", evaluator.failureReason(rule, "  \t ", Set.of()));
        assertNull(evaluator.failureReason(rule, "person@example.com", Set.of()));
    }

    @Test
    void uniqueIgnoresMissingValuesAndComparesExactCaseSensitiveText() {
        ActiveRuleSnapshot rule = rule(RuleType.UNIQUE);
        Set<String> duplicates = Set.of("same", "same ");

        assertNull(evaluator.failureReason(rule, null, duplicates));
        assertNull(evaluator.failureReason(rule, "   ", duplicates));
        assertEquals("Value is duplicated", evaluator.failureReason(rule, "same", duplicates));
        assertEquals("Value is duplicated", evaluator.failureReason(rule, "same ", duplicates));
        assertNull(evaluator.failureReason(rule, "SAME", duplicates));
    }

    @Test
    void everyMemberAfterTheFirstIsRecordedAndAllMembersCanThenFail() {
        Set<String> seen = new HashSet<>();
        Set<String> duplicates = new HashSet<>();
        evaluator.recordUniqueValue("alpha", seen, duplicates);
        evaluator.recordUniqueValue("beta", seen, duplicates);
        evaluator.recordUniqueValue("alpha", seen, duplicates);
        evaluator.recordUniqueValue("alpha", seen, duplicates);
        evaluator.recordUniqueValue("  ", seen, duplicates);

        assertTrue(duplicates.contains("alpha"));
        assertFalse(duplicates.contains("beta"));
        assertFalse(duplicates.contains("  "));
    }


    @Test
    void rangeUsesInclusiveDecimalBoundsAndAcceptsScientificNotation() {
        ActiveRuleSnapshot rule = rangeRule("0.25", "10.50");

        assertNull(evaluator.failureReason(rule, "0.25", Set.of()));
        assertNull(evaluator.failureReason(rule, "10.50", Set.of()));
        assertNull(evaluator.failureReason(rule, "1.05e1", Set.of()));
        assertNull(evaluator.failureReason(rule, "  2.75  ", Set.of()));
    }

    @Test
    void rangeRejectsValuesBelowAndAboveBounds() {
        ActiveRuleSnapshot rule = rangeRule("0", "120");

        assertEquals("Value is below minimum (0)",
                evaluator.failureReason(rule, "-0.01", Set.of()));
        assertEquals("Value is above maximum (120)",
                evaluator.failureReason(rule, "120.01", Set.of()));
    }

    @Test
    void rangeRejectsNonNumericAndUnsupportedExtremeNumbers() {
        ActiveRuleSnapshot rule = rangeRule("0", "120");

        assertEquals("Value is not a valid number",
                evaluator.failureReason(rule, "eighteen", Set.of()));
        assertEquals("Value is not a valid number",
                evaluator.failureReason(rule, "1e1001", Set.of()));
    }

    @Test
    void rangeSkipsMissingValuesSoNotNullCanBeAppliedSeparately() {
        ActiveRuleSnapshot rule = rangeRule("0", "120");

        assertNull(evaluator.failureReason(rule, null, Set.of()));
        assertNull(evaluator.failureReason(rule, "", Set.of()));
        assertNull(evaluator.failureReason(rule, "   ", Set.of()));
        assertEquals("Value is missing", evaluator.failureReason(rule(RuleType.NOT_NULL), "   ", Set.of()));
    }

    @Test
    void rangeRuleConfigurationMustContainValidOrderedNumericBounds() {
        ActiveRuleSnapshot missingBounds = new ActiveRuleSnapshot(9L, RuleType.RANGE, "age", 1, Map.of());
        ActiveRuleSnapshot reversedBounds = new ActiveRuleSnapshot(10L, RuleType.RANGE, "age", 1,
                Map.of("min", new BigDecimal("10"), "max", new BigDecimal("1")));

        assertThrows(IllegalArgumentException.class, () -> evaluator.validateRangeRule(missingBounds));
        assertThrows(IllegalArgumentException.class, () -> evaluator.validateRangeRule(reversedBounds));
    }


    @Test
    void formatEmailAcceptsCommonPracticalEmailAddresses() {
        ActiveRuleSnapshot rule = emailRule("EMAIL");

        assertNull(evaluator.failureReason(rule, "person@example.com", Set.of()));
        assertNull(evaluator.failureReason(rule, "first.last+tag@sub.example.co.uk", Set.of()));
        assertNull(evaluator.failureReason(rule, "a_b@my-domain.io", Set.of()));
        assertNull(evaluator.failureReason(rule, "O'Neil@example.org", Set.of()));
    }

    @Test
    void formatEmailRejectsCommonMalformedAddresses() {
        ActiveRuleSnapshot rule = emailRule("EMAIL");
        for (String value : new String[]{
                "plain-text",
                "person@",
                "@example.com",
                "person@example",
                "person@example..com",
                "person..name@example.com",
                ".person@example.com",
                "person.@example.com",
                "person@-example.com",
                "person@example-.com",
                "person@example.c",
                "person@@example.com",
                "person @example.com",
                "person@example.com "
        }) {
            assertEquals("Value is not a valid email address",
                    evaluator.failureReason(rule, value, Set.of()), value);
        }
    }

    @Test
    void formatEmailSkipsMissingValuesSoNotNullCanBeAppliedSeparately() {
        ActiveRuleSnapshot rule = emailRule("EMAIL");

        assertNull(evaluator.failureReason(rule, null, Set.of()));
        assertNull(evaluator.failureReason(rule, "", Set.of()));
        assertNull(evaluator.failureReason(rule, "   ", Set.of()));
        assertEquals("Value is missing",
                evaluator.failureReason(rule(RuleType.NOT_NULL), "   ", Set.of()));
    }

    @Test
    void formatRuleConfigurationMustUseASupportedFormat() {
        ActiveRuleSnapshot missingFormat = new ActiveRuleSnapshot(3L, RuleType.FORMAT, "email", 1, Map.of());
        ActiveRuleSnapshot unsupportedFormat = emailRule("PHONE");

        assertThrows(IllegalArgumentException.class, () -> evaluator.validateFormatRule(missingFormat));
        assertThrows(IllegalArgumentException.class, () -> evaluator.validateFormatRule(unsupportedFormat));
    }


    @Test
    void formatDateAcceptsStrictIsoDatesIncludingLeapDay() {
        ActiveRuleSnapshot rule = formatRule("DATE");

        assertNull(evaluator.failureReason(rule, "2024-02-29", Set.of()));
        assertNull(evaluator.failureReason(rule, "2000-02-29", Set.of()));
        assertNull(evaluator.failureReason(rule, "2026-12-08", Set.of()));
    }

    @Test
    void formatDateRejectsImpossibleAndNonIsoDates() {
        ActiveRuleSnapshot rule = formatRule("DATE");
        for (String value : new String[]{
                "2023-02-29", "1900-02-29", "2024-13-01", "2024-00-10",
                "2024-04-31", "2024-01-00", "0000-01-01", "2024-1-01", "01/31/2024",
                "2024-01-01 ", " 2024-01-01", "20240101"
        }) {
            assertEquals("Value is not a valid ISO date (YYYY-MM-DD)",
                    evaluator.failureReason(rule, value, Set.of()), value);
        }
    }

    @Test
    void formatDateSkipsMissingValuesSoNotNullCanBeAppliedSeparately() {
        ActiveRuleSnapshot rule = formatRule("DATE");

        assertNull(evaluator.failureReason(rule, null, Set.of()));
        assertNull(evaluator.failureReason(rule, "", Set.of()));
        assertNull(evaluator.failureReason(rule, "  	 ", Set.of()));
        assertEquals("Value is missing",
                evaluator.failureReason(rule(RuleType.NOT_NULL), "   ", Set.of()));
    }

    @Test
    void dateRangeAcceptsInclusiveBoundsAndLeapDay() {
        ActiveRuleSnapshot rule = dateRangeRule("2024-02-29", "2024-03-01");

        assertNull(evaluator.failureReason(rule, "2024-02-29", Set.of()));
        assertNull(evaluator.failureReason(rule, "2024-03-01", Set.of()));
    }

    @Test
    void dateRangeRejectsOutOfRangeImpossibleAndMalformedValues() {
        ActiveRuleSnapshot rule = dateRangeRule("2024-02-29", "2024-03-01");

        assertEquals("Value is before minimum date (2024-02-29)",
                evaluator.failureReason(rule, "2024-02-28", Set.of()));
        assertEquals("Value is after maximum date (2024-03-01)",
                evaluator.failureReason(rule, "2024-03-02", Set.of()));
        assertEquals("Value is not a valid ISO date (YYYY-MM-DD)",
                evaluator.failureReason(rule, "2023-02-29", Set.of()));
        assertEquals("Value is not a valid ISO date (YYYY-MM-DD)",
                evaluator.failureReason(rule, "31/12/2024", Set.of()));
    }

    @Test
    void dateRangeSkipsMissingValuesSoNotNullCanBeAppliedSeparately() {
        ActiveRuleSnapshot rule = dateRangeRule("2024-01-01", "2024-12-31");

        assertNull(evaluator.failureReason(rule, null, Set.of()));
        assertNull(evaluator.failureReason(rule, "", Set.of()));
        assertNull(evaluator.failureReason(rule, "  	 ", Set.of()));
        assertEquals("Value is missing",
                evaluator.failureReason(rule(RuleType.NOT_NULL), "", Set.of()));
    }

    @Test
    void dateRangeRuleConfigurationMustContainRealOrderedDates() {
        ActiveRuleSnapshot missing = new ActiveRuleSnapshot(12L, RuleType.DATE_RANGE, "created", 1, Map.of());
        ActiveRuleSnapshot reversed = dateRangeRule("2025-01-01", "2024-12-31");
        ActiveRuleSnapshot impossible = dateRangeRule("2023-02-29", "2024-12-31");

        assertThrows(IllegalArgumentException.class, () -> evaluator.validateDateRangeRule(missing));
        assertThrows(IllegalArgumentException.class, () -> evaluator.validateDateRangeRule(reversed));
        assertThrows(IllegalArgumentException.class, () -> evaluator.validateDateRangeRule(impossible));
    }

    @Test
    void foreignKeyRequiresExactCaseSensitiveReferenceValue() {
        ActiveRuleSnapshot rule = foreignKeyRule();
        Set<String> referenceValues = Set.of("A100", "B200");

        assertNull(evaluator.foreignKeyFailureReason(rule, "A100", referenceValues));
        assertNull(evaluator.foreignKeyFailureReason(rule, "B200", referenceValues));
        assertEquals("Value does not exist in the referenced dataset",
                evaluator.foreignKeyFailureReason(rule, "a100", referenceValues));
        assertEquals("Value does not exist in the referenced dataset",
                evaluator.foreignKeyFailureReason(rule, "C300", referenceValues));
    }

    @Test
    void foreignKeySkipsMissingValuesAndRejectsPopulatedValuesAgainstEmptyReference() {
        ActiveRuleSnapshot rule = foreignKeyRule();

        assertNull(evaluator.foreignKeyFailureReason(rule, null, Set.of("A100")));
        assertNull(evaluator.foreignKeyFailureReason(rule, "", Set.of("A100")));
        assertNull(evaluator.foreignKeyFailureReason(rule, "  	", Set.of("A100")));
        assertEquals("Value does not exist in the referenced dataset",
                evaluator.foreignKeyFailureReason(rule, "A100", Set.of()));
    }

    @Test
    void foreignKeyRequiresItsReferenceValuesToBeLoaded() {
        assertThrows(IllegalStateException.class,
                () -> evaluator.foreignKeyFailureReason(foreignKeyRule(), "A100", null));
    }

    private ActiveRuleSnapshot foreignKeyRule() {
        return new ActiveRuleSnapshot(4L, RuleType.FOREIGN_KEY, "account_id", 1,
                Map.of("refDatasetId", 22L, "refColumn", "id"));
    }

    private ActiveRuleSnapshot emailRule(String format) {
        return formatRule(format);
    }

    private ActiveRuleSnapshot formatRule(String format) {
        return new ActiveRuleSnapshot(3L, RuleType.FORMAT, "value", 1, Map.of("format", format));
    }

    private ActiveRuleSnapshot dateRangeRule(String minimum, String maximum) {
        return new ActiveRuleSnapshot(12L, RuleType.DATE_RANGE, "created", 1,
                Map.of("minDate", minimum, "maxDate", maximum));
    }

    private ActiveRuleSnapshot rangeRule(String min, String max) {
        return new ActiveRuleSnapshot(2L, RuleType.RANGE, "age", 1,
                Map.of("min", new BigDecimal(min), "max", new BigDecimal(max)));
    }

    private ActiveRuleSnapshot rule(RuleType type) {
        return new ActiveRuleSnapshot(1L, type, "value", 1, Map.of());
    }
}
