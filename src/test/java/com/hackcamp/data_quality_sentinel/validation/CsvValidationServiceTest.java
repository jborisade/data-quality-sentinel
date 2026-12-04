package com.hackcamp.data_quality_sentinel.validation;

import org.junit.jupiter.api.Test;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

public class CsvValidationServiceTest {

    private final CsvValidationService service =
            new CsvValidationService();

    @Test
    void testCleanFile() throws IOException {

        ValidationResult result =
                service.validate("test-data/clean.csv");

        assertEquals(10, result.totalRows);
        assertEquals(10, result.validRows);
        assertEquals(0, result.brokenRows);
        assertEquals(0, result.cleanedValues);
    }

    @Test
    void testMessySpaces() throws IOException {

        ValidationResult result =
                service.validate("test-data/messy_spaces.csv");

        assertEquals(2, result.cleanedValues);
        assertEquals(2, result.columnCleaned[1]);
        assertEquals("John Smith", result.validData.get(0).get(1));
        assertNull(result.validData.get(1).get(1));
    }

    @Test
    void testBrokenRows() throws IOException {

        ValidationResult result =
                service.validate("test-data/broken_rows.csv");

        assertEquals(10, result.totalRows);
        assertEquals(8, result.validRows);
        assertEquals(2, result.brokenRows);
        assertEquals(2, result.rejectionReasons.size());
        assertEquals(3, result.validRowNumbers.get(0));
        assertEquals(1, result.rejectedRowNumbers.get(0));
    }

    @Test
    void testQuotedValues() throws IOException {

        ValidationResult result =
                service.validate("test-data/quotes_commas.csv");

        assertEquals(10, result.validRows);
        assertEquals(0, result.brokenRows);
        assertEquals("Smith, John",
                result.validData.get(0).get(1));
    }

    @Test
    void testEmptyFile() throws IOException {

        ValidationResult result =
                service.validate("test-data/empty.csv");

        assertEquals(0, result.totalRows);
        assertEquals(0, result.validRows);
        assertEquals(0, result.brokenRows);
        assertEquals(5, result.headers.size());
    }

    @Test
    void testNegativeValues() throws IOException {

        ValidationResult result =
                service.validate("test-data/negatives.csv");

        assertEquals("-25.50",
                result.validData.get(0).get(3));
    }
}
