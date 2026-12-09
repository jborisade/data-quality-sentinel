package com.hackcamp.data_quality_sentinel.rules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * This class will check the settings a user sends for the new rules before
 * anything is saved (e.g., {"minLength": 2, "maxLength": 8} for LENGTH).
 * Anything unexpected is refused, so a user can't sneak in SQL or a huge list.
 */
public final class RuleSettings {

    public static final int MAX_TEXT_LENGTH = 10_000;
    public static final int MAX_ALLOWED_VALUES = 50;
    public static final int MAX_ALLOWED_VALUE_LENGTH = 100;
    private static final int MAX_COLUMN_NAME_LENGTH = 255;

    private RuleSettings() {
    }

    /** {"dataType": "NUMBER"} */
    public static Map<String, Object> dataType(Map<String, Object> values) {
        DataTypeRule.DataType type = DataTypeRule.DataType.fromValue(readText(values.get("dataType"), "dataType"));
        return ordered("dataType", type.name());
    }

    /** {"minLength": 2, "maxLength": 8}, one of the two may be left out. */
    public static Map<String, Object> length(Map<String, Object> values) {
        Integer min = values.containsKey("minLength") ? readWholeNumber(values.get("minLength"), "minLength") : null;
        Integer max = values.containsKey("maxLength") ? readWholeNumber(values.get("maxLength"), "maxLength") : null;
        if (min == null && max == null) {
            throw new IllegalArgumentException("Give a minimum length, a maximum length, or both.");
        }
        if (max != null && max < 1) {
            throw new IllegalArgumentException("The maximum length must be at least 1.");
        }
        if (min != null && max != null && min > max) {
            throw new IllegalArgumentException("The minimum length must not be bigger than the maximum length.");
        }
        Map<String, Object> settings = new LinkedHashMap<>();
        if (min != null) {
            settings.put("minLength", min);
        }
        if (max != null) {
            settings.put("maxLength", max);
        }
        return Collections.unmodifiableMap(settings);
    }

    /**
     * {"pattern": "UK_POSTCODE"} or {"pattern": "CUSTOM", "regex":
     * "[A-Z]{3}[0-9]{2}"}
     */
    public static Map<String, Object> pattern(Map<String, Object> values) {
        PatternRule.NamedPattern named = PatternRule.NamedPattern.fromValue(readText(values.get("pattern"), "pattern"));
        if (named != PatternRule.NamedPattern.CUSTOM) {
            if (values.containsKey("regex")) {
                throw new IllegalArgumentException("Only a CUSTOM pattern can have a regex.");
            }
            return ordered("pattern", named.name());
        }
        Object rawRegex = values.get("regex");
        if (!(rawRegex instanceof String regex)) {
            throw new IllegalArgumentException("Write a regular expression for a CUSTOM pattern.");
        }
        PatternRule.compileUserRegex(regex);
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("pattern", named.name());
        settings.put("regex", regex);
        return Collections.unmodifiableMap(settings);
    }

    /** {"values": ["Active", "Inactive"]} */
    public static Map<String, Object> allowedValues(Map<String, Object> values) {
        if (!(values.get("values") instanceof List<?> list) || list.isEmpty()) {
            throw new IllegalArgumentException("Give a list with at least one allowed value.");
        }
        if (list.size() > MAX_ALLOWED_VALUES) {
            throw new IllegalArgumentException("Give at most " + MAX_ALLOWED_VALUES + " allowed values.");
        }
        List<String> cleaned = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Object item : list) {
            if (!(item instanceof String text) || Values.isEmpty(text)) {
                throw new IllegalArgumentException("Each allowed value must be non-empty text.");
            }
            String value = Values.clean(text);
            if (value.length() > MAX_ALLOWED_VALUE_LENGTH) {
                throw new IllegalArgumentException("Each allowed value must be at most "
                        + MAX_ALLOWED_VALUE_LENGTH + " characters.");
            }
            // "Active" and "active " count as the same value.
            if (seen.add(value.toLowerCase(Locale.ROOT))) {
                cleaned.add(value);
            }
        }
        return ordered("values", List.copyOf(cleaned));
    }

    /**
     * {"format": "yyyy-MM-dd", "notInFuture": true}; notInFuture is false when left
     * out.
     */
    public static Map<String, Object> date(Map<String, Object> values) {
        DateStyle style = DateStyle.fromLabel(readText(values.get("format"), "format"));
        Object rawFuture = values.getOrDefault("notInFuture", Boolean.FALSE);
        if (!(rawFuture instanceof Boolean notInFuture)) {
            throw new IllegalArgumentException("notInFuture must be true or false.");
        }
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("format", style.getLabel());
        settings.put("notInFuture", notInFuture);
        return Collections.unmodifiableMap(settings);
    }

    /** {"minDate": "2026-01-01", "maxDate": "2026-12-31"}; preserves the earlier strict ISO date-range rule. */
    public static Map<String, Object> dateRange(Map<String, Object> values) {
        requireExactKeys(values, Set.of("minDate", "maxDate"), "DATE_RANGE");
        String minimum = readIsoDate(values.get("minDate"), "minDate");
        String maximum = readIsoDate(values.get("maxDate"), "maxDate");
        if (minimum.compareTo(maximum) > 0) {
            throw new IllegalArgumentException("The minimum date must be less than or equal to the maximum date.");
        }
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("minDate", minimum);
        settings.put("maxDate", maximum);
        return Collections.unmodifiableMap(settings);
    }

    private static String readIsoDate(Object value, String name) {
        if (!(value instanceof String text) || !text.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            throw new IllegalArgumentException(name + " must be a real date in YYYY-MM-DD format.");
        }
        try {
            java.time.LocalDate date = java.time.LocalDate.parse(text);
            if (date.getYear() < 1) throw new IllegalArgumentException(name + " must use a year from 0001 onwards.");
            return date.toString();
        } catch (java.time.DateTimeException exception) {
            throw new IllegalArgumentException(name + " must be a real date in YYYY-MM-DD format.");
        }
    }

    private static void requireExactKeys(Map<String, Object> values, Set<String> expected, String type) {
        if (!values.keySet().equals(expected)) throw new IllegalArgumentException("The parameters for " + type + " rule are incomplete.");
    }

    /** {"otherColumn": "start_date", "operator": "GREATER_OR_EQUAL"} */
    public static Map<String, Object> crossColumn(Map<String, Object> values) {
        String otherColumn = readText(values.get("otherColumn"), "otherColumn");
        if (otherColumn.length() > MAX_COLUMN_NAME_LENGTH) {
            throw new IllegalArgumentException("The other column name is too long.");
        }
        CrossColumnRule.Operator operator = CrossColumnRule.Operator
                .fromValue(readText(values.get("operator"), "operator"));
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("otherColumn", otherColumn);
        settings.put("operator", operator.name());
        return Collections.unmodifiableMap(settings);
    }

    private static Map<String, Object> ordered(String key, Object value) {
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put(key, value);
        return Collections.unmodifiableMap(settings);
    }

    private static String readText(Object value, String name) {
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException("The " + name + " setting must be non-empty text.");
        }
        return text;
    }

    private static int readWholeNumber(Object value, String name) {
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException("The " + name + " setting must be a whole number.");
        }
        try {
            int whole = new BigDecimal(number.toString()).intValueExact();
            if (whole < 0 || whole > MAX_TEXT_LENGTH) {
                throw new IllegalArgumentException(
                        "The " + name + " setting must be between 0 and " + MAX_TEXT_LENGTH + ".");
            }
            return whole;
        } catch (ArithmeticException | NumberFormatException exception) {
            throw new IllegalArgumentException("The " + name + " setting must be a whole number.");
        }
    }
}
