package com.hackcamp.data_quality_sentinel.model;

import java.util.List;

/**
 * Internal run snapshot. Active rules are captured once at run start,
 * including their stable raw-column positions and saved parameters.
 */
public record ValidationRunPreparation(
        RunStartResponse run,
        List<ActiveRuleSnapshot> activeRules
) {
    public ValidationRunPreparation {
        activeRules = activeRules == null ? List.of() : List.copyOf(activeRules);
    }
}
