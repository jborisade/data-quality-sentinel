package com.hackcamp.data_quality_sentinel.model;

import java.util.Set;

/** Fixed list of rule types accepted by Data Quality Sentinel. */
public enum RuleType {
    NOT_NULL("Not empty", Set.of()),
    UNIQUE("Unique", Set.of()),
    DATA_TYPE("Data type", Set.of("dataType")),
    RANGE("Value range", Set.of("min", "max")),
    LENGTH("Text length", Set.of("minLength", "maxLength")),
    FORMAT("Format", Set.of("format")),
    PATTERN("Pattern", Set.of("pattern", "regex")),
    ALLOWED_VALUES("Allowed values", Set.of("values")),
    DATE("Date check", Set.of("format", "notInFuture")),
    DATE_RANGE("Date range", Set.of("minDate", "maxDate")),
    CROSS_COLUMN("Compare two columns", Set.of("otherColumn", "operator")),
    FOREIGN_KEY("Must exist in another dataset", Set.of("refDatasetId", "refColumn"));

    private final String displayName;
    private final Set<String> parameterNames;

    RuleType(String displayName, Set<String> parameterNames) {
        this.displayName = displayName;
        this.parameterNames = parameterNames;
    }

    public String getDisplayName() { return displayName; }
    public Set<String> getParameterNames() { return parameterNames; }

    public static RuleType fromValue(String value) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Choose a rule type.");
        try { return RuleType.valueOf(value); }
        catch (IllegalArgumentException exception) { throw new IllegalArgumentException("Unsupported rule type."); }
    }
}
