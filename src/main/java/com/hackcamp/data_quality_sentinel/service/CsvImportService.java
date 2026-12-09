package com.hackcamp.data_quality_sentinel.service;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class CsvImportService {

    /** A safe, user-facing validation error for invalid CSV column names. */
    public static final class HeaderValidationException extends IllegalArgumentException {
        public HeaderValidationException(String message) {
            super(message);
        }
    }

    private static final int MAX_COLUMNS = 100;
    private static final int MAX_ROWS = 50_000;
    private static final int MAX_HEADER_LENGTH = 255;
    private static final char UTF_8_BOM = '\uFEFF';

    private static String stripLeadingUtf8Bom(String header) {
        if (header != null && !header.isEmpty() && header.charAt(0) == UTF_8_BOM) {
            return header.substring(1);
        }
        return header;
    }

    /**
     * Validates parsed header metadata without changing otherwise valid names.
     * Header text remains data: it is never used to construct SQL identifiers.
     */
    private static void validateHeaders(List<String> headers) {
        Set<String> seenHeaders = new HashSet<>();

        for (int i = 0; i < headers.size(); i++) {
            String header = headers.get(i);
            int columnNumber = i + 1;

            if (header == null || header.isBlank()) {
                throw new HeaderValidationException(
                        "CSV header at column " + columnNumber
                                + " is blank. Every column must have a non-empty name.");
            }

            // Count Unicode code points rather than UTF-16 code units so this
            // matches MySQL VARCHAR(255) character semantics, including emoji.
            int headerLength = header.codePointCount(0, header.length());
            if (headerLength > MAX_HEADER_LENGTH) {
                throw new HeaderValidationException(
                        "CSV header at column " + columnNumber
                                + " exceeds the maximum length of 255 characters.");
            }

            // HashSet uses String.equals(), making this an exact, case-sensitive
            // duplicate check. We intentionally preserve non-blank header text
            // rather than trimming or rewriting valid column names.
            if (!seenHeaders.add(header)) {
                throw new HeaderValidationException(
                        "CSV contains duplicate header names. Each column header must be unique.");
            }
        }
    }

    public CsvData readCsv(MultipartFile file) throws IOException {

        List<String> headers = new ArrayList<>();
        List<List<String>> rows = new ArrayList<>();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(
                        file.getInputStream(),
                        StandardCharsets.UTF_8))) {

            try (CSVParser parser = CSVFormat.DEFAULT.parse(reader)) {

                boolean firstRow = true;
                int columnCount = 0;

                for (CSVRecord record : parser) {

                    // Read the first row as the CSV headers.
                    if (firstRow) {
                        columnCount = record.size();

                        if (columnCount == 0 || columnCount > MAX_COLUMNS) {
                            throw new IllegalArgumentException(
                                    "CSV must contain between 1 and 100 columns.");
                        }

                        for (int columnIndex = 0; columnIndex < record.size(); columnIndex++) {
                            String header = record.get(columnIndex);

                            // Excel's "CSV UTF-8" export can include a BOM at the
                            // beginning of the file. It belongs to the first header,
                            // not to the column name stored by the application.
                            if (columnIndex == 0) {
                                header = stripLeadingUtf8Bom(header);
                            }

                            headers.add(header);
                        }

                        // Validate headers as soon as the header record is parsed,
                        // before reading data rows or creating any dataset records.
                        validateHeaders(headers);

                        firstRow = false;
                        continue;
                    }

                    // Check that each data row has the correct number of columns.
                    if (record.size() != columnCount) {
                        throw new IllegalArgumentException(
                                "CSV contains a row with an inconsistent number of columns.");
                    }

                    // Enforce the 50,000 data-row limit.
                    if (rows.size() >= MAX_ROWS) {
                        throw new IllegalArgumentException(
                                "CSV cannot contain more than 50,000 data rows.");
                    }

                    List<String> row = new ArrayList<>();

                    for (String value : record) {
                        row.add(value);
                    }

                    rows.add(row);
                }
            }
        }

        // Reject empty CSV files or files containing only a header.
        if (headers.isEmpty() || rows.isEmpty()) {
            throw new IllegalArgumentException(
                    "CSV must contain a header and at least one data row.");
        }

        return new CsvData(headers, rows);
    }
}