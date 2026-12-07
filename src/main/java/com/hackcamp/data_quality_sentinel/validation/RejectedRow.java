package com.hackcamp.data_quality_sentinel.validation;

import java.util.ArrayList;
import java.util.List;

public class RejectedRow {

    private final int rowNum;
    private final Long ruleId;
    private final String columnName;
    private final String badValue;
    private final String reason;
    private final List<String> rowData;

    
    public RejectedRow(
            int rowNum,
            Long ruleId,
            String columnName,
            String badValue,
            String reason) {

        this.rowNum = rowNum;
        this.ruleId = ruleId;
        this.columnName = columnName;
        this.badValue = badValue;
        this.reason = reason;

        this.rowData = new ArrayList<>();
        this.rowData.add(columnName);
        this.rowData.add(badValue);
    }

    // Constructor used by our newer full-row import code
    public RejectedRow(
            int rowNum,
            Long ruleId,
            List<String> rowData,
            String reason) {

        this.rowNum = rowNum;
        this.ruleId = ruleId;
        this.rowData = rowData == null
                ? new ArrayList<>()
                : new ArrayList<>(rowData);
        this.reason = reason;

        this.columnName = "Entire row";
        this.badValue = String.join(", ", this.rowData);
    }

    public int rowNum() {
        return rowNum;
    }

    public Long ruleId() {
        return ruleId;
    }

    public String columnName() {
        return columnName;
    }

    public String badValue() {
        return badValue;
    }

    public String reason() {
        return reason;
    }

    public List<String> rowData() {
        return new ArrayList<>(rowData);
    }
}