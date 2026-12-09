package com.hackcamp.data_quality_sentinel.model;

import com.hackcamp.data_quality_sentinel.rules.RuleSettings;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Typed, validated parameters for a quality rule.
 *
 * Only fields relevant to the selected RuleType are populated. The toConfig
 * method converts the typed values back to the exact JSON object stored in
 * the existing rules.rule_config column. The newer rules (DATA_TYPE, LENGTH,
 * PATTERN, ALLOWED_VALUES, DATE, CROSS_COLUMN) keep their checked values in settings.
 */
public record RuleParameters(
        BigDecimal min,
        BigDecimal max,
        RuleFormat format,
        Long refDatasetId,
        String refColumn,
        Map<String, Object> settings
) {
    private static final int MAX_NUMBER_TEXT_LENGTH = 1_000;
    private static final int MAX_NUMBER_PRECISION = 1_000;
    private static final int MAX_ABSOLUTE_SCALE = 1_000;
    private static final int MAX_COLUMN_NAME_LENGTH = 255;

    public RuleParameters {
        settings = settings == null ? Map.of() : settings;
    }

    /** Shane's original five-value form, used by the first five rule types. */
    public RuleParameters(BigDecimal min, BigDecimal max, RuleFormat format, Long refDatasetId, String refColumn) {
        this(min, max, format, refDatasetId, refColumn, Map.of());
    }

    /**
     * Validates an API parameter map and creates a typed representation.
     * sourceDatasetId is used to reject self-referencing foreign-key rules.
     */
    public static RuleParameters fromMap(
            RuleType type,
            Map<String, Object> values,
            Long sourceDatasetId) {

        if (type == null) {
            throw new IllegalArgumentException("Choose a rule type.");
        }
        if (values == null) {
            throw new IllegalArgumentException("Rule parameters must be a JSON object.");
        }

        rejectUnknownKeys(type, values);

        return switch (type) {
            case NOT_NULL, UNIQUE -> {
                requireExactly(values, type);
                yield new RuleParameters(null, null, null, null, null);
            }
            case RANGE -> createRange(values);
            case FORMAT -> createFormat(values);
            case FOREIGN_KEY -> createForeignKey(values, sourceDatasetId);
            case DATA_TYPE -> withSettings(RuleSettings.dataType(values));
            case LENGTH -> withSettings(RuleSettings.length(values));
            case PATTERN -> withSettings(RuleSettings.pattern(values));
            case ALLOWED_VALUES -> withSettings(RuleSettings.allowedValues(values));
            case DATE -> withSettings(RuleSettings.date(values));
            case DATE_RANGE -> withSettings(RuleSettings.dateRange(values));
            case CROSS_COLUMN -> {
                requireExactly(values, type);
                yield withSettings(RuleSettings.crossColumn(values));
            }
        };
    }

    /** Returns a new map containing only the canonical JSON parameters. */
    public Map<String, Object> toConfig() {
        Map<String, Object> config = new LinkedHashMap<>();

        if (min != null) {
            config.put("min", min);
        }
        if (max != null) {
            config.put("max", max);
        }
        if (format != null) {
            config.put("format", format.name());
        }
        if (refDatasetId != null) {
            config.put("refDatasetId", refDatasetId);
        }
        if (refColumn != null) {
            config.put("refColumn", refColumn);
        }
        config.putAll(settings);

        return Map.copyOf(config);
    }

    private static RuleParameters withSettings(Map<String, Object> settings) {
        return new RuleParameters(null, null, null, null, null, settings);
    }

    private static RuleParameters createRange(Map<String, Object> values) {
        requireExactly(values, RuleType.RANGE);
        BigDecimal minimum = readDecimal(values.get("min"), "min");
        BigDecimal maximum = readDecimal(values.get("max"), "max");

        if (minimum.compareTo(maximum) > 0) {
            throw new IllegalArgumentException("The minimum must be less than or equal to the maximum.");
        }

        return new RuleParameters(minimum, maximum, null, null, null);
    }

    private static RuleParameters createFormat(Map<String, Object> values) {
        requireExactly(values, RuleType.FORMAT);
        Object rawFormat = values.get("format");
        if (!(rawFormat instanceof String formatValue)) {
            throw new IllegalArgumentException("The format parameter must be a string.");
        }

        return new RuleParameters(null, null, RuleFormat.fromValue(formatValue), null, null);
    }

    private static RuleParameters createForeignKey(
            Map<String, Object> values,
            Long sourceDatasetId) {
        requireExactly(values, RuleType.FOREIGN_KEY);

        Long referenceDatasetId = readPositiveLong(values.get("refDatasetId"));
        Object rawReferenceColumn = values.get("refColumn");

        if (!(rawReferenceColumn instanceof String referenceColumn)
                || referenceColumn.isBlank()) {
            throw new IllegalArgumentException("The reference column must be a non-empty string.");
        }
        if (referenceColumn.length() > MAX_COLUMN_NAME_LENGTH) {
            throw new IllegalArgumentException("The reference column name is too long.");
        }
        if (sourceDatasetId != null && sourceDatasetId.equals(referenceDatasetId)) {
            throw new IllegalArgumentException("A foreign-key rule must reference a different dataset.");
        }

        return new RuleParameters(null, null, null, referenceDatasetId, referenceColumn);
    }

    private static BigDecimal readDecimal(Object value, String parameterName) {
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException("The " + parameterName + " parameter must be a JSON number.");
        }

        String numberText = number.toString();
        if (numberText.length() > MAX_NUMBER_TEXT_LENGTH) {
            throw new IllegalArgumentException("The " + parameterName + " number is too large.");
        }

        try {
            BigDecimal decimal = new BigDecimal(numberText);
            if (decimal.precision() > MAX_NUMBER_PRECISION
                    || Math.abs((long) decimal.scale()) > MAX_ABSOLUTE_SCALE) {
                throw new IllegalArgumentException("The " + parameterName + " number exceeds the supported precision.");
            }
            return decimal;
        } catch (NumberFormatException exception) {
            // This also rejects non-finite floating-point values such as NaN and Infinity.
            throw new IllegalArgumentException("The " + parameterName + " parameter must be a finite number.");
        }
    }

    private static Long readPositiveLong(Object value) {
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException("The reference dataset ID must be a positive integer.");
        }

        try {
            long id = new BigDecimal(number.toString()).longValueExact();
            if (id <= 0) {
                throw new IllegalArgumentException("The reference dataset ID must be a positive integer.");
            }
            return id;
        } catch (NumberFormatException | ArithmeticException exception) {
            throw new IllegalArgumentException("The reference dataset ID must be a positive integer.");
        }
    }

    private static void rejectUnknownKeys(RuleType type, Map<String, Object> values) {
        for (String key : values.keySet()) {
            if (key == null || !type.getParameterNames().contains(key)) {
                throw new IllegalArgumentException("Unexpected parameter for " + type.name() + " rule.");
            }
        }
    }

    private static void requireExactly(Map<String, Object> values, RuleType type) {
        if (!values.keySet().equals(type.getParameterNames())) {
            throw new IllegalArgumentException("The parameters for " + type.name() + " are incomplete.");
        }
    }
}
