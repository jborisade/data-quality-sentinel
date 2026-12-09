package com.hackcamp.data_quality_sentinel.service;

/** Raised when dataset metadata exists but its imported raw table is missing. */
public class RawDatasetNotAvailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public RawDatasetNotAvailableException() {
        super("The uploaded dataset data is not available for profiling.");
    }
}
