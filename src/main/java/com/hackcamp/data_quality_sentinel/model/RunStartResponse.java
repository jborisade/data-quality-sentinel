package com.hackcamp.data_quality_sentinel.model;

import java.time.Instant;

/** Internal details captured when a validation run is first created. */
public record RunStartResponse(
        Long runId,
        Long datasetId,
        Instant startedAt,
        RunStatus status,
        long totalRows,
        int activeRuleCount
) {
}
