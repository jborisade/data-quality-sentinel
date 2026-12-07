package com.hackcamp.data_quality_sentinel.service;

import java.util.List;

public class CsvData {

    private final List<String> headers;
    private final List<List<String>> rows;
    private final List<Integer> rowNumbers;

    public CsvData(
            List<String> headers,
            List<List<String>> rows,
            List<Integer> rowNumbers) {

        if (rows.size() != rowNumbers.size()) {
            throw new IllegalArgumentException(
                    "Each CSV row must have a matching original row number."
            );
        }

        this.headers = headers;
        this.rows = rows;
        this.rowNumbers = rowNumbers;
    }

    public List<String> getHeaders() {
        return headers;
    }

    public List<List<String>> getRows() {
        return rows;
    }

    public List<Integer> getRowNumbers() {
        return rowNumbers;
    }
}