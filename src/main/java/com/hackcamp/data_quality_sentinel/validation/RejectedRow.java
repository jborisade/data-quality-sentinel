package com.hackcamp.data_quality_sentinel.validation;

public record RejectedRow(
        int rowNum,
        Long ruleId,
        String columnName,
        String badValue,
        String reason
) {
}
