package com.hackcamp.data_quality_sentinel.model;

/** One failed (source row, rule) pair stored beneath a rejected-row parent. */
public record RuleFailureDetail(
        Long ruleId,
        RuleType ruleType,
        String columnName,
        int columnIndex,
        String rejectedValue,
        String reason
) {
}
