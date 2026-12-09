package com.hackcamp.data_quality_sentinel.service;

import java.math.BigDecimal;

/**
 * Detects whether a column contains only numeric values and tracks exact
 * numeric minimum/maximum values without retaining every cell in memory.
 */
public final class ColumnValueProfiler {

    // A defensive limit for unusually large numeric literals. Normal business
    // data is far below this; it also prevents extreme exponents or very long
    // digit strings from creating excessively large numeric objects.
    private static final int MAX_NUMERIC_TEXT_LENGTH = 1000;
    private static final int MAX_NUMERIC_PRECISION = 1000;
    private static final int MAX_ABSOLUTE_SCALE = 1000;

    private ColumnValueProfiler() {
    }

    public static final class Accumulator {

        private long nonMissingValueCount;
        private boolean numeric = true;
        private BigDecimal minimum;
        private BigDecimal maximum;

        /** Adds one raw CSV cell to this column's profile. */
        public void accept(String rawValue) {
            if (rawValue == null) {
                return;
            }

            // MySQL TRIM() in the Chunk 2 query removes ordinary spaces from
            // the ends. Match that behaviour exactly so null counts and type
            // detection agree (tabs are not silently treated as empty here).
            String value = trimOrdinarySpaces(rawValue);
            if (value.isEmpty()) {
                return;
            }

            nonMissingValueCount++;

            // Once any non-empty value is not numeric, the whole column is
            // text. Further numeric parsing cannot change that result.
            if (!numeric) {
                return;
            }

            BigDecimal number = parseSupportedNumber(value);
            if (number == null) {
                numeric = false;
                minimum = null;
                maximum = null;
                return;
            }

            if (minimum == null || number.compareTo(minimum) < 0) {
                minimum = number;
            }
            if (maximum == null || number.compareTo(maximum) > 0) {
                maximum = number;
            }
        }

        /** Returns numeric, text, or unknown for an all-missing column. */
        public String getType() {
            if (nonMissingValueCount == 0) {
                return "unknown";
            }
            return numeric ? "numeric" : "text";
        }

        /** Returns an exact numeric minimum, or null for text/unknown columns. */
        public String getMinimum() {
            return numeric && minimum != null ? minimum.toPlainString() : null;
        }

        /** Returns an exact numeric maximum, or null for text/unknown columns. */
        public String getMaximum() {
            return numeric && maximum != null ? maximum.toPlainString() : null;
        }

        private static BigDecimal parseSupportedNumber(String value) {
            if (value.length() > MAX_NUMERIC_TEXT_LENGTH) {
                return null;
            }

            try {
                BigDecimal number = new BigDecimal(value);

                if (number.precision() > MAX_NUMERIC_PRECISION
                        || Math.abs((long) number.scale()) > MAX_ABSOLUTE_SCALE) {
                    return null;
                }

                return number;
            } catch (NumberFormatException exception) {
                return null;
            }
        }

        private static String trimOrdinarySpaces(String value) {
            int start = 0;
            int end = value.length();

            while (start < end && value.charAt(start) == ' ') {
                start++;
            }
            while (end > start && value.charAt(end - 1) == ' ') {
                end--;
            }

            return value.substring(start, end);
        }
    }
}
