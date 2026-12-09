package com.hackcamp.data_quality_sentinel.model;

/** This record will hold the dataset behind a completed run (e.g., dataset 7, "customers.csv"). */
public record ExportRunInfo(
        Long datasetId,
        String datasetName
) {
}
