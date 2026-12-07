package com.hackcamp.data_quality_sentinel.validation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class CleanRowService {

    public List<List<String>> getCleanRows(
            ValidationResult result,
            List<RejectedRow> rejectedRows) {

        Set<Integer> rejectedNumbers = new HashSet<>();

        for (RejectedRow row : rejectedRows) {
            rejectedNumbers.add(row.rowNum());
        }

        List<List<String>> cleanRows = new ArrayList<>();

        for (int i = 0; i < result.validData.size(); i++) {

            int rowNumber = result.validRowNumbers.get(i);

            if (!rejectedNumbers.contains(rowNumber)) {
                cleanRows.add(result.validData.get(i));
            }
        }

        return cleanRows;
    }

    public List<List<String>> getCleanRowsForRun(
            ValidationResult result,
            long runId,
            RejectedRowRepository repository) {

        List<RejectedRow> rejectedRows =
                repository.findByRunId(runId);

        return getCleanRows(result, rejectedRows);
    }

}
