package com.hackcamp.data_quality_sentinel.validation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class RowValidatorTest {

    @Test
    void testValidRow() {
        assertTrue(RowValidator.isValid(5, 5));
    }

    @Test
    void testMissingColumns() {
        assertFalse(RowValidator.isValid(3, 5));
    }

    @Test
    void testExtraColumns() {
        assertFalse(RowValidator.isValid(7, 5));
    }

    @Test
    void testValidRowReason() {
        assertEquals("Row is valid",
                RowValidator.getReason(5, 5));
    }

    @Test
    void testMissingColumnsReason() {
        assertEquals("Row has 3 values, expected 5",
                RowValidator.getReason(3, 5));
    }

    @Test
    void testExtraColumnsReason() {
        assertEquals("Row has 7 values, expected 5",
                RowValidator.getReason(7, 5));
    }
}
