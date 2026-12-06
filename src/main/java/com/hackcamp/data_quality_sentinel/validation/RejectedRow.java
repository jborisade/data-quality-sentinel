package com.hackcamp.data_quality_sentinel.validation;

import java.util.List;

public record RejectedRow(
        int rowNum,
        Long ruleId,
        List<String> rowData,
        String reason
) {
}