package com.hackcamp.data_quality_sentinel.model;

import java.util.Map;

/** Response shape expected by the existing rules page. */
public record QualityRule(
        Long id,
        RuleType type,
        String column,
        Map<String, Object> params
) {
    public QualityRule {
        params = params == null ? Map.of() : Map.copyOf(params);
    }
}
