package com.hackcamp.data_quality_sentinel.rules;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/** Checks a value is a real ISO date within inclusive configured bounds. */
public final class DateRangeRule extends ColumnRule {
    private final LocalDate minimum;
    private final LocalDate maximum;

    public DateRangeRule(String columnName, int columnIndex, LocalDate minimum, LocalDate maximum) {
        super(columnName, columnIndex);
        if (minimum == null || maximum == null || minimum.isAfter(maximum)) {
            throw new IllegalArgumentException("Invalid date range.");
        }
        this.minimum = minimum;
        this.maximum = maximum;
    }

    @Override
    public String check(List<String> row) {
        String value = Values.clean(valueIn(row));
        if (Values.isEmpty(value)) return null;
        final LocalDate date;
        try {
            if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) return getColumnName() + " is not a valid ISO date (YYYY-MM-DD)";
            date = LocalDate.parse(value);
            if (date.getYear() < 1) return getColumnName() + " is not a valid ISO date (YYYY-MM-DD)";
        } catch (DateTimeParseException exception) {
            return getColumnName() + " is not a valid ISO date (YYYY-MM-DD)";
        }
        if (date.isBefore(minimum)) return getColumnName() + " is before minimum date (" + minimum + ")";
        if (date.isAfter(maximum)) return getColumnName() + " is after maximum date (" + maximum + ")";
        return null;
    }
}
