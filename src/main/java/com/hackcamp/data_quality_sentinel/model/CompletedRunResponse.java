package com.hackcamp.data_quality_sentinel.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Completed run summary returned by the synchronous run endpoint. */
public record CompletedRunResponse(
        Long runId,
        Long datasetId,
        Instant startedAt,
        Instant completedAt,
        RunStatus status,
        BigDecimal score,
        long totalRows,
        long passedRows,
        long failedRows,
        List<RuleResultSummary> rules
) {
    public CompletedRunResponse {
        rules = rules == null ? List.of() : List.copyOf(rules);
    }
}
