package com.hackcamp.data_quality_sentinel.model;

import java.time.Instant;

/** This class will hold one line of the audit log (e.g., "RULE_CREATED, RANGE on age, 9 Dec 18:10"). */
public final class AuditEntry {

    private final Long id;
    private final String action;
    private final Long datasetId;
    private final String details;
    private final Instant createdAt;

    public AuditEntry(Long id, String action, Long datasetId, String details, Instant createdAt) {
        this.id = id;
        this.action = action;
        this.datasetId = datasetId;
        this.details = details;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getAction() {
        return action;
    }

    public Long getDatasetId() {
        return datasetId;
    }

    public String getDetails() {
        return details;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
