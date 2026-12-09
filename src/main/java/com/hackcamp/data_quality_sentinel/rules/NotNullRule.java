package com.hackcamp.data_quality_sentinel.rules;

import java.util.List;

/** This class will fail a row when the cell is empty (e.g., "email is empty"). */
public final class NotNullRule extends ColumnRule {

    public NotNullRule(String columnName, int columnIndex) {
        super(columnName, columnIndex);
    }

    @Override
    public String check(List<String> row) {
        // "   " counts as empty too, because the client's files are messy.
        return Values.isEmpty(valueIn(row)) ? getColumnName() + " is empty" : null;
    }
}
