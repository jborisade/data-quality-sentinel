package com.hackcamp.data_quality_sentinel.validation;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Service
public class CsvValidationService {

    private static final int MAX_COLUMNS = 100;
    private static final int MAX_ROWS = 50_000;

    public ValidationResult validate(MultipartFile file) throws IOException {
        try (Reader reader = new InputStreamReader(
                file.getInputStream(), StandardCharsets.UTF_8)) {
            return validateReader(reader);
        }
    }

    // Allows background jobs to validate uploaded file bytes.
    public ValidationResult validate(byte[] fileBytes) throws IOException {
        try (Reader reader = new InputStreamReader(
                new ByteArrayInputStream(fileBytes),
                StandardCharsets.UTF_8)) {
            return validateReader(reader);
        }
    }

    public ValidationResult validate(String filePath) throws IOException {
        try (Reader reader = Files.newBufferedReader(
                Path.of(filePath), StandardCharsets.UTF_8)) {
            return validateReader(reader);
        }
    }

    private ValidationResult validateReader(Reader reader) throws IOException {

        ValidationResult result = new ValidationResult();

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .get();

        try (CSVParser parser = format.parse(reader)) {

            result.headers.addAll(parser.getHeaderNames());

            int expectedColumns = result.headers.size();

            if (expectedColumns == 0 || expectedColumns > MAX_COLUMNS) {
                throw new IllegalArgumentException(
                        "CSV must contain between 1 and 100 columns.");
            }

            result.columnCleaned = new int[expectedColumns];

            for (CSVRecord row : parser) {

                result.totalRows++;

                if (result.totalRows > MAX_ROWS) {
                    throw new IllegalArgumentException(
                            "CSV cannot contain more than 50,000 data rows.");
                }

                if (!RowValidator.isValid(row.size(), expectedColumns)) {

                    result.brokenRows++;
                    result.rejectedRowNumbers.add(result.totalRows);

                    List<String> originalRow = new ArrayList<>();

                    for (int i = 0; i < row.size(); i++) {
                        originalRow.add(row.get(i));
                    }

                    result.rejectedData.add(originalRow);

                    result.rejectionReasons.add(
                            RowValidator.getReason(row.size(), expectedColumns)
                    );

                    continue;
                }

                List<String> cleanedRow = new ArrayList<>();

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