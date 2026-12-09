package com.hackcamp.data_quality_sentinel.service;

/** Used when a foreign-key rule points to a missing or non-owned dataset. */
public class ReferencedDatasetNotAvailableException extends RuntimeException {

    public ReferencedDatasetNotAvailableException() {
        super("Reference dataset not found or you do not have access to it.");
    }
}
