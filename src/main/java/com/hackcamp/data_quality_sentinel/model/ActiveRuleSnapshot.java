package com.hackcamp.data_quality_sentinel.model;

import java.util.Map;

/**
 * Internal rule definition captured at run start. The stable numeric column
 * position is used to address c1, c2, ... in the raw dataset table.
 */
public record ActiveRuleSnapshot(
        Long ruleId,
        RuleType type,
        String columnName,
        int columnIndex,
        Map<String, Object> params
) {
    public ActiveRuleSnapshot {
        params = params == null ? Map.of() : Map.copyOf(params);
    }
}
