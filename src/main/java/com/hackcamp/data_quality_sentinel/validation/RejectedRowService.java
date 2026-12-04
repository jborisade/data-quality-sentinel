package com.hackcamp.data_quality_sentinel.validation;

import java.util.ArrayList;
import java.util.List;

public class RejectedRowService {

    // Collect broken rows from CSV validation
    public List<RejectedRow> collectBrokenRows(
            ValidationResult result) {

        List<RejectedRow> rejectedRows =
                new ArrayList<>();

        for (int i = 0;
             i < result.rejectedRowNumbers.size(); i++) {

            RejectedRow rejected = new RejectedRow(
                    result.rejectedRowNumbers.get(i),
                    null,
                    "Entire row",
                    null,
                    result.rejectionReasons.get(i)
            );

            rejectedRows.add(rejected);
        }

        return rejectedRows;
    }

    // Count rejected rows without counting duplicates
    public long countRejectedRows(
            List<RejectedRow> rejectedRows) {

        return rejectedRows.stream()
                .map(RejectedRow::rowNum)
                .distinct()
                .count();
    }
}
