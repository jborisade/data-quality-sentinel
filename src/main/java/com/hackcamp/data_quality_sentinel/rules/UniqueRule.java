package com.hackcamp.data_quality_sentinel.rules;

import java.util.List;
import java.util.Set;

/** This class will fail every row whose value appears more than once (e.g., "customer_id 'A2' is repeated"). */
public final class UniqueRule extends ColumnRule {

    private final Set<String> repeatedValues;

    /** repeatedValues is found first by scanning the whole column with key(). */
    public UniqueRule(String columnName, int columnIndex, Set<String> repeatedValues) {
        super(columnName, columnIndex);
        if (repeatedValues == null) {
            throw new IllegalArgumentException("The repeated values were not loaded.");
        }
        this.repeatedValues = repeatedValues;
    }

    /** The value used to compare rows: "A2 " and "A2" are the same, empty cells are skipped (null). */
    public static String key(String value) {
        String cleaned = Values.clean(value);
        return cleaned.isEmpty() ? null : cleaned;
    }

    @Override
    public String check(List<String> row) {
        String key = key(valueIn(row));
        if (key == null || !repeatedValues.contains(key)) {
            return null;
        }
        return getColumnName() + " '" + Values.show(key) + "' is repeated";
    }
}
