package com.hackcamp.data_quality_sentinel.rules;

import java.util.List;

/** This class will hold what every one-column rule needs (e.g., the column "age" at position 2). */
public abstract class ColumnRule implements Rule {

    private final String columnName;
    private final int columnIndex;

    protected ColumnRule(String columnName, int columnIndex) {
        if (columnName == null || columnIndex < 1) {
            throw new IllegalArgumentException("A rule needs a column name and a 1-based column position.");
        }
        this.columnName = columnName;
        this.columnIndex = columnIndex;
    }

    public String getColumnName() {
        return columnName;
    }

    public int getColumnIndex() {
        return columnIndex;
    }

    /** Raw table columns are c1, c2..., so position 1 is list index 0. */
    protected String valueIn(List<String> row) {
        return row.get(columnIndex - 1);
    }
}
