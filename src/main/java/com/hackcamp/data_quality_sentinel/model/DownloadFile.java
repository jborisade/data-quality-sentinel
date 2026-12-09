package com.hackcamp.data_quality_sentinel.model;

/** This record will hold one file the user can download (e.g., "clean_customers_run12.csv"). */
public record DownloadFile(
        String fileName,
        String contentType,
        byte[] content
) {
}
