package com.hackcamp.data_quality_sentinel.model;

import java.util.List;

/** This record will hold one clean source row for the preview (e.g., row 3: ["Ann", "34"]). */
public record CleanRow(
        long rowNumber,
        List<String> values
) {
    public CleanRow {
        values = values == null ? List.of() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(values));
    }
}
