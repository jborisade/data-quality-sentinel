package com.hackcamp.data_quality_sentinel.model;

import java.util.List;

/** A failed source row and its individual rule failures, ready for persistence. */
public record RejectedRowDraft(
        long rowNumber,
        String rowDataJson,
        String rejectionReason,
        List<RuleFailureDetail> details
) {
    public RejectedRowDraft {
        details = details == null ? List.of() : List.copyOf(details);
    }
}
