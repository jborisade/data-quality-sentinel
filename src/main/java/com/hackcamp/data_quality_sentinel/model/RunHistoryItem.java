package com.hackcamp.data_quality_sentinel.model;

import java.math.BigDecimal;
import java.time.Instant;

/** Small summary used by the dataset history and dashboard trend views. */
public record RunHistoryItem(
        Long runId,
        Instant startedAt,
        BigDecimal score
) {
}
