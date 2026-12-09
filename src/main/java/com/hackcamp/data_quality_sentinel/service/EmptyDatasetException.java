package com.hackcamp.data_quality_sentinel.service;

/** Raised when the imported raw table contains no data records. */
public class EmptyDatasetException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EmptyDatasetException() {
        super("This dataset contains no data rows to validate.");
    }
}
