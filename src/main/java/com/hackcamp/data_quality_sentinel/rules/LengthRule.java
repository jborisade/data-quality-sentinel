package com.hackcamp.data_quality_sentinel.rules;

import java.util.List;

/** This class will fail a row when text is too short or too long (e.g., "postcode is longer than 8 characters"). */
public final class LengthRule extends ColumnRule {

    private final Integer minLength;
    private final Integer maxLength;

    /** Either limit can be null (e.g., only a maximum of 8). */
    public LengthRule(String columnName, int columnIndex, Integer minLength, Integer maxLength) {
        super(columnName, columnIndex);
        if (minLength == null && maxLength == null) {
            throw new IllegalArgumentException("Give a minimum length, a maximum length, or both.");
        }
        this.minLength = minLength;
        this.maxLength = maxLength;
    }

    public Integer getMinLength() {
        return minLength;
    }

    public Integer getMaxLength() {
        return maxLength;
    }

    @Override
    public String check(List<String> row) {
        String value = Values.clean(valueIn(row));
        if (value.isEmpty()) {
            return null;
        }
        // Count letters, not Java chars, so "é" or an emoji counts as 1.
        int length = value.codePointCount(0, value.length());
        if (maxLength != null && length > maxLength) {
            return getColumnName() + " is longer than " + maxLength + " characters";
        }
        if (minLength != null && length < minLength) {
            return getColumnName() + " is shorter than " + minLength + " characters";
        }
        return null;
    }
}
