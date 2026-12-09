package com.hackcamp.data_quality_sentinel.rules;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/** This class will fail a row when a date isn't real or is in the future (e.g., "2027-13-40 is not a valid date"). */
public final class DateRule extends ColumnRule {

    private final DateStyle style;
    private final boolean notInFuture;
    private final Clock clock;

    public DateRule(String columnName, int columnIndex, DateStyle style, boolean notInFuture, Clock clock) {
        super(columnName, columnIndex);
        this.style = style;
        this.notInFuture = notInFuture;
        this.clock = clock;
    }

    public DateStyle getStyle() {
        return style;
    }

    public boolean isNotInFuture() {
        return notInFuture;
    }

    @Override
    public String check(List<String> row) {
        String value = valueIn(row);
        if (Values.isEmpty(value)) {
            return null;
        }
        LocalDate date = style.parse(value);
        if (date == null) {
            return Values.show(value) + " is not a valid date";
        }
        if (notInFuture && date.isAfter(LocalDate.now(clock))) {
            return getColumnName() + " " + Values.show(value) + " is in the future";
        }
        return null;
    }
}
