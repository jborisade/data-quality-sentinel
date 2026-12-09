package com.hackcamp.data_quality_sentinel.model;

/** Public per-rule counts included in a completed validation report. */
public record RuleResultSummary(
        Long ruleId,
        String type,
        String column,
        long passed,
        long failed
) {
}
