package com.hackcamp.data_quality_sentinel.model;

/**
 * Internal result used by the report endpoint to distinguish a missing run
 * from one that exists but has not completed successfully.
 */
public record RunReportLookup(
        RunStatus status,
        CompletedRunResponse report
) {
}
