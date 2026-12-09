package com.hackcamp.data_quality_sentinel.rules;

import java.math.BigDecimal;
import java.util.List;

/** This class will fail a row when a number is too small or too big (e.g., "age 150 is outside 0 to 120"). */
public final class RangeRule extends ColumnRule {

    private final BigDecimal min;
    private final BigDecimal max;

    public RangeRule(String columnName, int columnIndex, BigDecimal min, BigDecimal max) {
        super(columnName, columnIndex);
        if (min == null || max == null || min.compareTo(max) > 0) {
            throw new IllegalArgumentException("The minimum must be less than or equal to the maximum.");
        }
        this.min = min;
        this.max = max;
    }

    public BigDecimal getMin() {
        return min;
    }

    public BigDecimal getMax() {
        return max;
    }

    @Override
    public String check(List<String> row) {
        String value = valueIn(row);
        if (Values.isEmpty(value)) {
            return null;
        }
        BigDecimal number = Values.toNumber(value);
        if (number == null) {
            return getColumnName() + " '" + Values.show(value) + "' is not a number";
        }
        // Both ends count as inside, so 0 and 120 pass for "0 to 120".
        if (number.compareTo(min) < 0 || number.compareTo(max) > 0) {
            return getColumnName() + " " + Values.show(value) + " is outside "
                    + min.toPlainString() + " to " + max.toPlainString();
        }
        return null;
    }
}
