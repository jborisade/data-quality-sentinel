package com.hackcamp.data_quality_sentinel.model; //location of the class file

import java.util.List;
/**
 * This class calculaye the number of rows that has passed the rules
 * It is a record 
 */
public record RunResult(int totalRows, int passedRows, List<RuleResult> ruleResults, List<Failure> failures) {
    public double score() {
        return totalRows == 0 ? 100.0 : passedRows * 100.0 / totalRows;
    }
}