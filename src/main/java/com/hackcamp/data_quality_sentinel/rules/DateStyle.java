package com.hackcamp.data_quality_sentinel.rules;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

/** This enum will list the only date layouts a user can pick (e.g., "yyyy-MM-dd" for 2026-12-08). */
public enum DateStyle {
    ISO("yyyy-MM-dd", "uuuu-MM-dd"),
    UK("dd/MM/yyyy", "dd/MM/uuuu"),
    US("MM/dd/yyyy", "MM/dd/uuuu");

    private final String label;
    private final DateTimeFormatter formatter;

    DateStyle(String label, String pattern) {
        this.label = label;
        // STRICT means 2027-13-40 or 2026-02-30 are refused instead of being "fixed".
        this.formatter = DateTimeFormatter.ofPattern(pattern).withResolverStyle(ResolverStyle.STRICT);
    }

    public String getLabel() {
        return label;
    }

    /** Returns the date, or null when the text is not a real date in this layout. */
    public LocalDate parse(String value) {
        String text = Values.clean(value);
        if (text.isEmpty() || text.length() > 20) {
            return null;
        }
        try {
            return LocalDate.parse(text, formatter);
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

    /** Accepts the label the user sees (e.g., "dd/MM/yyyy"), nothing else. */
    public static DateStyle fromLabel(String label) {
        for (DateStyle style : values()) {
            if (style.label.equals(label)) {
                return style;
            }
        }
        throw new IllegalArgumentException("Choose a date format: yyyy-MM-dd, dd/MM/yyyy or MM/dd/yyyy.");
    }
}
