package com.hackcamp.data_quality_sentinel.validation;

public class RowValidator {

    // Check if the row has the correct number of values
    public static boolean isValid(int actual, int expected) {
        return actual == expected;
    }

    // Explain why a row has been rejected
    public static String getReason(int actual, int expected) {

        if (isValid(actual, expected)) {
            return "Row is valid";
        }

        return "Row has " + actual +
                " values, expected " + expected;
    }
}
