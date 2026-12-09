package com.hackcamp.data_quality_sentinel.service;

import java.util.List;

public class CsvData {

    private final List<String> headers;
    private final List<List<String>> rows;

    public CsvData(List<String> headers, List<List<String>> rows) {
        this.headers = headers;
        this.rows = rows;
    }

    public List<String> getHeaders() {
        return headers;
    }

    public List<List<String>> getRows() {
        return rows;
    }
}