package com.hackcamp.data_quality_sentinel.service;

/** A dataset must have at least one active rule before a run can start. */
public class NoActiveRulesException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public NoActiveRulesException() {
        super("Add at least one active quality rule before running validation.");
    }
}
