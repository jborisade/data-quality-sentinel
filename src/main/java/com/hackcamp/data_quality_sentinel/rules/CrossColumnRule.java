package com.hackcamp.data_quality_sentinel.rules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** This class will fail a row when two columns don't agree (e.g., "end_date is before start_date"). */
public final class CrossColumnRule extends ColumnRule {

    /** How this column must compare to the other one (e.g., end_date GREATER_OR_EQUAL start_date). */
    public enum Operator {
        EQUAL("does not match", "does not match"),
        NOT_EQUAL("is the same as", "is the same as"),
        LESS_THAN("is not before", "is not smaller than"),
        LESS_OR_EQUAL("is after", "is bigger than"),
        GREATER_THAN("is not after", "is not bigger than"),
        GREATER_OR_EQUAL("is before", "is smaller than");

        // The words used when the check fails, for dates and for numbers.
        private final String dateFailure;
        private final String numberFailure;

        Operator(String dateFailure, String numberFailure) {
            this.dateFailure = dateFailure;
            this.numberFailure = numberFailure;
        }

        boolean accepts(int comparison) {
            return switch (this) {
                case EQUAL -> comparison == 0;
                case NOT_EQUAL -> comparison != 0;
                case LESS_THAN -> comparison < 0;
                case LESS_OR_EQUAL -> comparison <= 0;
                case GREATER_THAN -> comparison > 0;
                case GREATER_OR_EQUAL -> comparison >= 0;
            };
        }

        public static Operator fromValue(String value) {
            try {
                return Operator.valueOf(value);
            } catch (IllegalArgumentException | NullPointerException exception) {
                throw new IllegalArgumentException("Choose a comparison: EQUAL, NOT_EQUAL, LESS_THAN, "
                        + "LESS_OR_EQUAL, GREATER_THAN or GREATER_OR_EQUAL.");
            }
        }
    }

    private final String otherColumnName;
    private final int otherColumnIndex;
    private final Operator operator;

    public CrossColumnRule(String columnName, int columnIndex,
                           String otherColumnName, int otherColumnIndex, Operator operator) {
        super(columnName, columnIndex);
        if (otherColumnIndex < 1 || otherColumnIndex == columnIndex) {
            throw new IllegalArgumentException("Compare the column with a different column.");
        }
        this.otherColumnName = otherColumnName;
        this.otherColumnIndex = otherColumnIndex;
        this.operator = operator;
    }

    public String getOtherColumnName() {
        return otherColumnName;
    }

    public Operator getOperator() {
        return operator;
    }

    @Override
    public String check(List<String> row) {
        String value = Values.clean(valueIn(row));
        String other = Values.clean(row.get(otherColumnIndex - 1));
        // If one side is empty there is nothing to compare; NotNullRule reports that.
        if (value.isEmpty() || other.isEmpty()) {
            return null;
        }

        LocalDate date = toDate(value);
        LocalDate otherDate = toDate(other);
        if (date != null && otherDate != null) {
            return result(date.compareTo(otherDate), operator.dateFailure);
        }

        BigDecimal number = Values.toNumber(value);
        BigDecimal otherNumber = Values.toNumber(other);
        if (number != null && otherNumber != null) {
            return result(number.compareTo(otherNumber), operator.numberFailure);
        }

        if (operator == Operator.EQUAL || operator == Operator.NOT_EQUAL) {
            return result(value.compareTo(other), operator.dateFailure);
        }
        return getColumnName() + " '" + Values.show(value) + "' cannot be compared with " + otherColumnName;
    }

    private String result(int comparison, String failureWords) {
        return operator.accepts(comparison) ? null : getColumnName() + " " + failureWords + " " + otherColumnName;
    }

    /** Accepts 2026-12-08 or 08/12/2026 (UK order). */
    private static LocalDate toDate(String value) {
        LocalDate date = DateStyle.ISO.parse(value);
        return date != null ? date : DateStyle.UK.parse(value);
    }
}
