package com.hackcamp.data_quality_sentinel.model;

/** Fixed allow-list for FORMAT rules. No user-provided patterns are accepted. */
public enum RuleFormat {
    EMAIL("Email address"),
    DATE("ISO date (YYYY-MM-DD)");

    private final String displayName;

    RuleFormat(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public static RuleFormat fromValue(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Choose a format.");
        }

        try {
            return RuleFormat.valueOf(value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Unsupported format. Choose EMAIL or DATE.");
        }
    }
}
