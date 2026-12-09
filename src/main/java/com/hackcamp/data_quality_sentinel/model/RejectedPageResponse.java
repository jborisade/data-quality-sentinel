package com.hackcamp.data_quality_sentinel.model;

import java.util.List;

/** A single page of rejected row/rule failures for one completed run. */
public record RejectedPageResponse(
        Long runId,
        int page,
        int pageSize,
        long total,
        List<RejectedEntry> rows
) {
    public RejectedPageResponse {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }
}
