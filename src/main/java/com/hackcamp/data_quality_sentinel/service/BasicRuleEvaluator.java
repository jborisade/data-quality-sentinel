package com.hackcamp.data_quality_sentinel.service;

import com.hackcamp.data_quality_sentinel.model.ActiveRuleSnapshot;
import com.hackcamp.data_quality_sentinel.model.RuleFormat;
import com.hackcamp.data_quality_sentinel.model.RuleParameters;
import com.hackcamp.data_quality_sentinel.model.RuleType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Small, deterministic checks used by the validation run service. The
 * evaluator supports the fixed rule types, including date and FOREIGN_KEY checks.
 */
@Component
public class BasicRuleEvaluator {

    /*
     * This is a practical ASCII email syntax check, not a complete RFC parser.
     * Quoted local-parts, comments and internationalised addresses are outside
     * the supported subset. The rule configuration cannot supply its own regex.
     */
    private static final Pattern EMAIL_LOCAL_PART = Pattern.compile(
            "[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*");
    private static final Pattern DOMAIN_LABEL = Pattern.compile(
            "[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?");
    private static final Pattern TOP_LEVEL_DOMAIN = Pattern.compile("[A-Za-z]{2,63}");
    private static final Pattern ISO_DATE_TEXT = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");

    /** Matches the missing-value definition used by the profile endpoint. */
    public boolean isMissing(String value) {
        return value == null || value.trim().isEmpty();
    }

    /**
     * Adds a value to the seen set and records it as a duplicate on its second
     * and every later occurrence. All rows in a duplicate group will fail.
     */
    public void recordUniqueValue(String value, Set<String> seen, Set<String> duplicates) {
        if (isMissing(value)) {
            return;
        }
        if (!seen.add(value)) {
            duplicates.add(value);
        }
    }

    /** Returns a human-readable reason, or null when the value passes. */
    public String failureReason(
            ActiveRuleSnapshot rule,
            String value,
            Set<String> duplicateValues) {

        if (rule.type() == RuleType.NOT_NULL) {
            return isMissing(value) ? "Value is missing" : null;
        }

        if (rule.type() == RuleType.UNIQUE) {
            if (isMissing(value)) {
                return null;
            }
            return duplicateValues != null && duplicateValues.contains(value)
                    ? "Value is duplicated"
                    : null;
        }

        if (rule.type() == RuleType.RANGE) {
            return rangeFailureReason(rule, value);
        }

        if (rule.type() == RuleType.FORMAT) {
            return formatFailureReason(rule, value);
        }

        if (rule.type() == RuleType.DATE_RANGE) {
            return dateRangeFailureReason(rule, value);
        }

        throw new IllegalArgumentException("This rule type is not supported by the current validator.");
    }

    /**
     * Checks a non-missing source value against the reference dataset's
     * case-sensitive values. An empty reference set means no value can match.
     */
    public String foreignKeyFailureReason(
            ActiveRuleSnapshot rule,
            String value,
            Set<String> referenceValues) {

        if (rule == null || rule.type() != RuleType.FOREIGN_KEY) {
            throw new IllegalArgumentException("A foreign-key rule is required.");
        }
        // Like RANGE and FORMAT, FOREIGN_KEY checks validity, not presence.
        if (isMissing(value)) {
            return null;
        }
        if (referenceValues == null) {
            throw new IllegalStateException("The reference values for a foreign-key rule were not loaded.");
        }
        return referenceValues.contains(value)
                ? null
                : "Value does not exist in the referenced dataset";
    }

    /** Checks that the saved FORMAT is supported before creating a run. */
    public void validateFormatRule(ActiveRuleSnapshot rule) {
        if (rule == null || rule.type() != RuleType.FORMAT) {
            return;
        }
        Object rawFormat = rule.params().get("format");
        if (!(rawFormat instanceof String formatValue)) {
            throw new IllegalArgumentException("A saved FORMAT rule has an unsupported format.");
        }
        try {
            RuleFormat.fromValue(formatValue);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("A saved FORMAT rule has an unsupported format.");
        }
    }

    /** Checks that the saved DATE_RANGE parameters are real, ordered ISO dates. */
    public void validateDateRangeRule(ActiveRuleSnapshot rule) {
        if (rule == null || rule.type() != RuleType.DATE_RANGE) {
            return;
        }
        RuleParameters.fromMap(RuleType.DATE_RANGE, rule.params(), null);
    }

    /** Checks that the saved RANGE bounds are valid before creating a run. */
    public void validateRangeRule(ActiveRuleSnapshot rule) {
        if (rule == null || rule.type() != RuleType.RANGE) {
            return;
        }
        rangeBounds(rule);
    }

    private String formatFailureReason(ActiveRuleSnapshot rule, String value) {
        // FORMAT checks syntax, not presence. Use NOT_NULL when a value is required.
        if (isMissing(value)) {
            return null;
        }

        validateFormatRule(rule);
        RuleFormat format = RuleFormat.fromValue((String) rule.params().get("format"));
        return switch (format) {
            case EMAIL -> isValidEmailAddress(value)
                    ? null
                    : "Value is not a valid email address";
            case DATE -> parseIsoDate(value) != null
                    ? null
                    : "Value is not a valid ISO date (YYYY-MM-DD)";
        };
    }

    private String dateRangeFailureReason(ActiveRuleSnapshot rule, String value) {
        // Like FORMAT, DATE_RANGE checks validity and bounds, not presence.
        if (isMissing(value)) {
            return null;
        }

        validateDateRangeRule(rule);
        LocalDate date = parseIsoDate(value);
        if (date == null) {
            return "Value is not a valid ISO date (YYYY-MM-DD)";
        }

        // Read the two limits straight from the saved rule settings
        LocalDate minDate = savedDate(rule, "minDate");
        LocalDate maxDate = savedDate(rule, "maxDate");
        if (date.isBefore(minDate)) {
            return "Value is before minimum date (" + minDate + ")";
        }
        if (date.isAfter(maxDate)) {
            return "Value is after maximum date (" + maxDate + ")";
        }
        return null;
    }

    /** Reads one saved ISO date limit (e.g., "2024-01-01") from a DATE_RANGE rule. */
    private LocalDate savedDate(ActiveRuleSnapshot rule, String key) {
        Object raw = rule.params().get(key);
        LocalDate date = raw == null ? null : parseIsoDate(raw.toString());
        if (date == null) {
            throw new IllegalArgumentException("A saved DATE_RANGE rule has an invalid " + key + ".");
        }
        return date;
    }

    /** Parses only strict four-digit-year ISO dates; impossible calendar dates fail. */
    private LocalDate parseIsoDate(String value) {
        if (value == null || !ISO_DATE_TEXT.matcher(value).matches()) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(value, DateTimeFormatter.ISO_LOCAL_DATE);
            return date.getYear() >= 1 ? date : null;
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

    /**
     * Checks a deliberately practical email subset without claiming complete
     * RFC compliance. Leading/trailing spaces are not silently removed.
     */
    private boolean isValidEmailAddress(String value) {
        if (value.length() > 254) {
            return false;
        }

        int atPosition = value.indexOf('@');
        if (atPosition <= 0 || atPosition != value.lastIndexOf('@')
                || atPosition > 64 || atPosition == value.length() - 1) {
            return false;
        }

        String localPart = value.substring(0, atPosition);
        String domain = value.substring(atPosition + 1);
        if (domain.length() > 253 || !EMAIL_LOCAL_PART.matcher(localPart).matches()) {
            return false;
        }

        String[] labels = domain.split("\\.", -1);
        if (labels.length < 2 || !TOP_LEVEL_DOMAIN.matcher(labels[labels.length - 1]).matches()) {
            return false;
        }

        for (int index = 0; index < labels.length - 1; index++) {
            String label = labels[index];
            if (label.length() > 63 || !DOMAIN_LABEL.matcher(label).matches()) {
                return false;
            }
        }
        return true;
    }

    private String rangeFailureReason(ActiveRuleSnapshot rule, String value) {
        // A RANGE rule checks validity/bounds, not presence. Use NOT_NULL as a
        // separate rule when a value is required.
        if (isMissing(value)) {
            return null;
        }

        BigDecimal number = parseSupportedNumber(trimOrdinarySpaces(value));
        if (number == null) {
            return "Value is not a valid number";
        }

        RangeBounds bounds = rangeBounds(rule);
        if (number.compareTo(bounds.minimum()) < 0) {
            return "Value is below minimum (" + bounds.minimum().toPlainString() + ")";
        }
        if (number.compareTo(bounds.maximum()) > 0) {
            return "Value is above maximum (" + bounds.maximum().toPlainString() + ")";
        }
        return null;
    }

    private RangeBounds rangeBounds(ActiveRuleSnapshot rule) {
        Object rawMinimum = rule.params().get("min");
        Object rawMaximum = rule.params().get("max");
        BigDecimal minimum = toBound(rawMinimum);
        BigDecimal maximum = toBound(rawMaximum);

        if (minimum == null || maximum == null || minimum.compareTo(maximum) > 0) {
            throw new IllegalArgumentException("A saved RANGE rule has invalid numeric bounds.");
        }
        return new RangeBounds(minimum, maximum);
    }

    private BigDecimal toBound(Object value) {
        if (!(value instanceof Number number)) {
            return null;
        }
        try {
            String text = number.toString();
            if (text.length() > MAX_NUMERIC_TEXT_LENGTH) {
                return null;
            }
            BigDecimal decimal = new BigDecimal(text);
            if (decimal.precision() > MAX_NUMERIC_PRECISION
                    || Math.abs((long) decimal.scale()) > MAX_ABSOLUTE_SCALE) {
                return null;
            }
            return decimal;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    /** Uses the same defensive numeric limits as the column profiler. */
    private BigDecimal parseSupportedNumber(String value) {
        if (value.isEmpty() || value.length() > MAX_NUMERIC_TEXT_LENGTH) {
            return null;
        }
        try {
            BigDecimal number = new BigDecimal(value);
            if (number.precision() > MAX_NUMERIC_PRECISION
                    || Math.abs((long) number.scale()) > MAX_ABSOLUTE_SCALE) {
                return null;
            }
            return number;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    /** Matches the profile parser: only ordinary spaces are removed at edges. */
    private String trimOrdinarySpaces(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && value.charAt(start) == ' ') {
            start++;
        }
        while (end > start && value.charAt(end - 1) == ' ') {
            end--;
        }
        return value.substring(start, end);
    }

    private static final int MAX_NUMERIC_TEXT_LENGTH = 1_000;
    private static final int MAX_NUMERIC_PRECISION = 1_000;
    private static final int MAX_ABSOLUTE_SCALE = 1_000;

    private record RangeBounds(BigDecimal minimum, BigDecimal maximum) {
    }

    public Set<String> newValueSet() {
        return new HashSet<>();
    }
}
