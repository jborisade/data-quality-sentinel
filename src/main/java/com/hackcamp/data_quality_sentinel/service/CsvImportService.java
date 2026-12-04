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
import java.util.List;

@Service
public class CsvImportService {

    private static final int MAX_COLUMNS = 100;
    private static final int MAX_ROWS = 50_000;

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

                        for (String header : record) {
                            headers.add(header);
                        }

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