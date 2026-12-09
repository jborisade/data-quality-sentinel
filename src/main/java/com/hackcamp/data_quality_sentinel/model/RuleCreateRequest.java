package com.hackcamp.data_quality_sentinel.model;

import java.util.Map;

/**
 * JSON request shape used by POST /api/datasets/{datasetId}/rules.
 * The dataset ID is intentionally not part of this body; it comes from the
 * URL and ownership is derived separately from the authenticated session.
 */
public record RuleCreateRequest(
        String type,
        String column,
        Map<String, Object> params
) {
}
