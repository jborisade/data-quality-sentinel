package com.hackcamp.data_quality_sentinel.model;

/** A rule request after its type, column label and parameters are validated. */
public record ValidatedRuleDefinition(
        RuleType type,
        String column,
        RuleParameters params
) {
}
