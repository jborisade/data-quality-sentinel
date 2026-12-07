package com.hackcamp.data_quality_sentinel.model; //location of the class file

/**
 *  This classis o ne line on the page, such as "email must not be empty: 12 rows failed":
 */
public record RuleResult(String description, int failedCount) {
    public boolean passed() { return failedCount == 0; }
}