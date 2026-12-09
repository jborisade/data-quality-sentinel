package com.hackcamp.data_quality_sentinel.model;

import java.util.List;

/**
 * Dataset metadata and calculated statistics for its original CSV columns.
 */
public record DatasetProfile(
        Long datasetId,
        String name,
        int rowCount,
        List<ProfileColumn> columns
) {
}
