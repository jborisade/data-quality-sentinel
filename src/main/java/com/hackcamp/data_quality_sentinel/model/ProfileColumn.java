package com.hackcamp.data_quality_sentinel.model;

/**
 * Column statistics returned by the dataset profile endpoint.
 * Type is numeric, text, or unknown when the column contains only missing values.
 */
public record ProfileColumn(
        String name,
        String type,
        Long nullCount,
        Long distinctCount,
        String min,
        String max
) {
}
