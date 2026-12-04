package com.hackcamp.data_quality_sentinel.validation;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class CsvValidationService {

    public ValidationResult validate(String filePath)
            throws IOException {

        ValidationResult result = new ValidationResult();

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .get();

        try (Reader reader = Files.newBufferedReader(Path.of(filePath));
             CSVParser parser = format.parse(reader)) {

            result.headers.addAll(parser.getHeaderNames());

            int expectedColumns = result.headers.size();

            result.columnCleaned = new int[expectedColumns];

            for (CSVRecord row : parser) {

                result.totalRows++;

                // Check for broken rows
                if (!RowValidator.isValid(row.size(), expectedColumns)) {

                    result.brokenRows++;

                    result.rejectedRowNumbers.add(result.totalRows);

                    result.rejectionReasons.add(
                            RowValidator.getReason(
                                    row.size(), expectedColumns));

                    continue;
                }

                List<String> cleanedRow = new ArrayList<>();

                // Clean each value
                for (int i = 0; i < row.size(); i++) {

                    String value = row.get(i);

                    if (ValueCleaner.hasExtraSpaces(value)) {

                        result.cleanedValues++;
                        result.columnCleaned[i]++;
                    }

                    cleanedRow.add(ValueCleaner.clean(value));
                }

                result.validData.add(cleanedRow);
                result.validRowNumbers.add(result.totalRows);
                result.validRows++;
            }
        }

        return result;
    }
}
