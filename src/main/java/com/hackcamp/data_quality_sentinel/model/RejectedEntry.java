package com.hackcamp.data_quality_sentinel.model;

/** One failed source-row/rule pair shown in the paginated report. */
public record RejectedEntry(
        long rowNumber,
        Long ruleId,
        String column,
        String value,
        String reason
) {
}
