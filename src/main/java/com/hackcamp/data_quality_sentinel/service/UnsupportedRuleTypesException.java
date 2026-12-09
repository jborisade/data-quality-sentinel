package com.hackcamp.data_quality_sentinel.service;

/** Raised before a run is created when it contains rule types not implemented yet. */
public class UnsupportedRuleTypesException extends RuntimeException {
    public UnsupportedRuleTypesException(String message) {
        super(message);
    }
}
