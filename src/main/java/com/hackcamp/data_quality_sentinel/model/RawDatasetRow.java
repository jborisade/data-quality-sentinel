package com.hackcamp.data_quality_sentinel.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One raw CSV record, with values kept in their original column order. */
public record RawDatasetRow(long rowNumber, List<String> values) {
    public RawDatasetRow {
        values = values == null
                ? List.of()
                : Collections.unmodifiableList(new ArrayList<>(values));
    }
}
