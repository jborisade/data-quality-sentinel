package com.hackcamp.data_quality_sentinel.validation;

public class ValueCleaner {

    public static String clean(String value) {

        if (value == null) {
            return null;
        }

        // Remove unnecessary spaces
        value = value.strip();
        value = value.replaceAll(" {2,}", " ");

        // Convert empty values to null
        if (value.isEmpty()) {
            return null;
        }

        return value;
    }

    // Check whether a value contains extra spaces
    public static boolean hasExtraSpaces(String value) {

        if (value == null) {
            return false;
        }

        String cleaned = value.strip()
                .replaceAll(" {2,}", " ");

        return !value.equals(cleaned);
    }
}
