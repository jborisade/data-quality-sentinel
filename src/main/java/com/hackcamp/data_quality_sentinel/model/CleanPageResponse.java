package com.hackcamp.data_quality_sentinel.model;

import java.util.List;

/** This record will hold one page of clean rows for a run (e.g., page 1 of 5,820 clean rows). */
public record CleanPageResponse(
        Long runId,
        int page,
        int pageSize,
        long total,
        List<String> columns,
        List<CleanRow> rows
) {
    public CleanPageResponse {
        columns = columns == null ? List.of() : List.copyOf(columns);
        rows = rows == null ? List.of() : List.copyOf(rows);
    }
}
