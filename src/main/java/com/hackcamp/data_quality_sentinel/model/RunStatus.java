package com.hackcamp.data_quality_sentinel.model;

/** The only lifecycle states supported by a validation run. */
public enum RunStatus {
    RUNNING,
    COMPLETED,
    FAILED
}
