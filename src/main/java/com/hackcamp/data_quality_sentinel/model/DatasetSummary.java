package com.hackcamp.data_quality_sentinel.model;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The fields the dashboard needs to show one dataset in the signed-in user's list.
 * This deliberately does not expose the owning user's database ID.
 */
public record DatasetSummary(
        Long id,
        String name,
        int rowCount,
        Instant createdAt,
        BigDecimal latestScore
) {
}
