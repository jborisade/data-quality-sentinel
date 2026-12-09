package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.service.ColumnValueProfiler;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ColumnValueProfilerTests {

    @Test
    void detectsNumericColumnAndUsesNumericOrdering() {
        ColumnValueProfiler.Accumulator profile = new ColumnValueProfiler.Accumulator();
        profile.accept("100");
        profile.accept("35");
        profile.accept("0");
        profile.accept("-5");

        assertEquals("numeric", profile.getType());
        assertEquals("-5", profile.getMinimum());
        assertEquals("100", profile.getMaximum());
    }

    @Test
    void detectsDecimalAndScientificNotation() {
        ColumnValueProfiler.Accumulator profile = new ColumnValueProfiler.Accumulator();
        profile.accept("1.25");
        profile.accept("-3.5");
        profile.accept("2.5e-2");
        profile.accept("1e3");

        assertEquals("numeric", profile.getType());
        assertEquals("-3.5", profile.getMinimum());
        assertEquals("1000", profile.getMaximum());
    }

    @Test
    void classifiesColumnAsTextWhenAnyNonEmptyValueIsNotNumeric() {
        ColumnValueProfiler.Accumulator profile = new ColumnValueProfiler.Accumulator();
        profile.accept("12");
        profile.accept("unknown");
        profile.accept("50");

        assertEquals("text", profile.getType());
        assertNull(profile.getMinimum());
        assertNull(profile.getMaximum());
    }

    @Test
    void classifiesAllMissingColumnAsUnknown() {
        ColumnValueProfiler.Accumulator profile = new ColumnValueProfiler.Accumulator();
        profile.accept("");
        profile.accept("   ");
        profile.accept(null);

        assertEquals("unknown", profile.getType());
        assertNull(profile.getMinimum());
        assertNull(profile.getMaximum());
    }

    @Test
    void trimsOrdinarySpacesButDoesNotTreatTabsAsEmpty() {
        ColumnValueProfiler.Accumulator numeric = new ColumnValueProfiler.Accumulator();
        numeric.accept("  42  ");
        assertEquals("numeric", numeric.getType());
        assertEquals("42", numeric.getMinimum());

        ColumnValueProfiler.Accumulator tabValue = new ColumnValueProfiler.Accumulator();
        tabValue.accept("\t");
        assertEquals("text", tabValue.getType());
        assertNull(tabValue.getMinimum());
    }

    @Test
    void treatsValuesOutsideDefensiveNumericLimitsAsText() {
        ColumnValueProfiler.Accumulator profile = new ColumnValueProfiler.Accumulator();
        profile.accept("9".repeat(1001));

        assertEquals("text", profile.getType());
        assertNull(profile.getMinimum());
        assertNull(profile.getMaximum());
    }

    @Test
    void keepsExactPrecisionForLargeIntegers() {
        ColumnValueProfiler.Accumulator profile = new ColumnValueProfiler.Accumulator();
        profile.accept("9007199254740993");
        profile.accept("9007199254740992");

        assertEquals("numeric", profile.getType());
        assertEquals("9007199254740992", profile.getMinimum());
        assertEquals("9007199254740993", profile.getMaximum());
    }

    @Test
    void acceptsDecimalValuesWithoutLeadingOrTrailingDigits() {
        ColumnValueProfiler.Accumulator profile = new ColumnValueProfiler.Accumulator();
        profile.accept(".5");
        profile.accept("1.");
        profile.accept("-0.25");

        assertEquals("numeric", profile.getType());
        assertEquals("-0.25", profile.getMinimum());
        assertEquals("1", profile.getMaximum());
    }

    @Test
    void rejectsCommaCurrencyAndNonFiniteValuesAsNumbers() {
        for (String value : new String[] {"1,000", "$25.00", "NaN", "Infinity"}) {
            ColumnValueProfiler.Accumulator profile = new ColumnValueProfiler.Accumulator();
            profile.accept(value);

            assertEquals("text", profile.getType(), "Expected text for: " + value);
            assertNull(profile.getMinimum());
            assertNull(profile.getMaximum());
        }
    }

    @Test
    void processesFiftyThousandValuesAndTracksExactBounds() {
        ColumnValueProfiler.Accumulator profile = new ColumnValueProfiler.Accumulator();

        for (int value = 1; value <= 50_000; value++) {
            profile.accept(Integer.toString(value));
        }

        // Add out-of-order extremes to make sure the result does not depend
        // on the order in which the database returns the values.
        profile.accept("-100");
        profile.accept("50001");

        assertEquals("numeric", profile.getType());
        assertEquals("-100", profile.getMinimum());
        assertEquals("50001", profile.getMaximum());
    }

    @Test
    void stopsNumericDetectionAfterFirstTextValueButStillClassifiesCorrectly() {
        ColumnValueProfiler.Accumulator profile = new ColumnValueProfiler.Accumulator();
        profile.accept("100");
        profile.accept("customer-abc");
        profile.accept("200");

        assertEquals("text", profile.getType());
        assertNull(profile.getMinimum());
        assertNull(profile.getMaximum());
    }

}
