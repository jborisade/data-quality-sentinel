package com.hackcamp.data_quality_sentinel.validation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class ValueCleanerTest {

    @Test
    void testLeadingAndTrailingSpaces() {
        assertEquals("John",
                ValueCleaner.clean("  John  "));
    }

    @Test
    void testRepeatedSpaces() {
        assertEquals("John Smith",
                ValueCleaner.clean("John   Smith"));
    }

    @Test
    void testEmptyValue() {
        assertNull(ValueCleaner.clean(""));
    }

    @Test
    void testSpacesOnly() {
        assertNull(ValueCleaner.clean("   "));
    }

    @Test
    void testNullValue() {
        assertNull(ValueCleaner.clean(null));
    }

    @Test
    void testNegativeNumber() {
        assertEquals("-5", ValueCleaner.clean("-5"));
    }

    @Test
    void testNormalValue() {
        assertEquals("Manchester",
                ValueCleaner.clean("Manchester"));
    }

    @Test
    void testExtraSpacesDetected() {
        assertTrue(ValueCleaner.hasExtraSpaces("  John"));
    }

    @Test
    void testNoExtraSpaces() {
        assertFalse(ValueCleaner.hasExtraSpaces("John"));
    }

    public static class CsvValidationServiceTest {
    }
}
