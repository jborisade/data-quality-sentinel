package com.hackcamp.data_quality_sentinel.rules;

import java.util.List;
import java.util.Set;

/** This class will fail a row when its value is missing from another dataset (e.g., "customer_id 'C9' is not in the other dataset"). */
public final class ForeignKeyRule extends ColumnRule {

    private final Set<String> referenceValues;

    /** referenceValues are loaded only from a dataset the same user owns, cleaned with UniqueRule.key(). */
    public ForeignKeyRule(String columnName, int columnIndex, Set<String> referenceValues) {
        super(columnName, columnIndex);
        if (referenceValues == null) {
            throw new IllegalStateException("The reference values for a foreign-key rule were not loaded.");
        }
        this.referenceValues = referenceValues;
    }

    @Override
    public String check(List<String> row) {
        String key = UniqueRule.key(valueIn(row));
        if (key == null || referenceValues.contains(key)) {
            return null;
        }
        return getColumnName() + " '" + Values.show(key) + "' is not in the other dataset";
    }
}
