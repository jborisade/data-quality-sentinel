package com.hackcamp.data_quality_sentinel.model; //location of the class file

/**
 * This class will represent a row that was considered invalid inside of the
 * table that we have done
 */
public final class Failure {
    private final int rowNum;
    private final String value;
    private final String reason; // will give the reason, (e.g., "NULL")

    public Failure(int rowNum, String value, String reason) {
        this.rowNum = rowNum;
        this.value = value;
        this.reason = reason;
    }

    public int getRowNum() {
        return this.rowNum;
    }

    public String getValue() {
        return this.value;
    }

    public String getReason() {
        return this.reason;
    }

    // Override the toString method to return a string representation of the Failure
    // object || helps for the backend test
    @Override
    public String toString() {
        return "Row " + getRowNum() + " | Value " + getValue() + " | Reason: " + getReason();
    }
}
