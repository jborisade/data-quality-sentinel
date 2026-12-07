package com.hackcamp.data_quality_sentinel.validation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

public class ValidationResult {
    public Map<Integer, List<String>> originalRows = new HashMap<>();
    public int totalRows = 0;
    public int validRows = 0;
    public int brokenRows = 0;
    public int cleanedValues = 0;

    public List<String> headers = new ArrayList<>();

    public List<List<String>> validData =
            new ArrayList<>();

    public List<String> rejectionReasons =
            new ArrayList<>();

    public List<Integer> validRowNumbers =
            new ArrayList<>();

    public List<Integer> rejectedRowNumbers =
            new ArrayList<>();

    public int[] columnCleaned;
}
