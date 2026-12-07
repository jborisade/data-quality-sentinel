
package com.hackcamp.data_quality_sentinel.validation;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class CleanRowServiceTest {

    private final CleanRowService service =
            new CleanRowService();

    private final CsvValidationService validator =
            new CsvValidationService();

    @Test
    void testAllRowsClean() throws IOException {

        ValidationResult result =
                validator.validate("test-data/clean.csv");

        assertEquals(10,
                service.getCleanRows(result, List.of()).size());
    }

    @Test
    void testRemoveRejectedRows() throws IOException {

        ValidationResult result =
                validator.validate("test-data/clean.csv");

        List<RejectedRow> rejected = List.of(
                new RejectedRow(2, 1L, "email",
                        "", "Email is empty"),

                new RejectedRow(4, 2L, "price",
                        "-5", "Price is below 0")
        );

        List<List<String>> clean =
                service.getCleanRows(result, rejected);

        assertEquals(8, clean.size());

        assertFalse(clean.stream().anyMatch(
                row -> row.get(0).equals("C002")));

        assertFalse(clean.stream().anyMatch(
                row -> row.get(0).equals("C004")));
    }

    @Test
    void testBrokenRows() throws IOException {

        ValidationResult result =
                validator.validate("test-data/broken_rows.csv");

        assertEquals(8,
                service.getCleanRows(result, List.of()).size());
    }

    @Test
    void testEmptyDataset() throws IOException {

        ValidationResult result =
                validator.validate("test-data/empty.csv");

        assertTrue(
                service.getCleanRows(result, List.of()).isEmpty());
    }
}
