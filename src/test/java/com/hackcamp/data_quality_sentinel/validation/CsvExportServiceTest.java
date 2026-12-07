package com.hackcamp.data_quality_sentinel.validation;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class CsvExportServiceTest {

    private final CsvExportService service =
            new CsvExportService();

    @Test
    void testNormalValue() {
        assertEquals("John Smith",
                service.safeValue("John Smith"));
    }

    @Test
    void testNegativeNumber() {
        assertEquals("-25.50",
                service.safeValue("-25.50"));
    }

    @Test
    void testNullValue() {
        assertEquals("", service.safeValue(null));
    }

    @Test
    void testFormulaProtection() {
        assertEquals("'=1+1",
                service.safeValue("=1+1"));
    }

    @Test
    void testExportRejectedRows() throws IOException {

        List<RejectedRow> rows = List.of(
                new RejectedRow(2, 1L, "email",
                        "", "Email is empty"),

                new RejectedRow(5, 2L, "price",
                        "-25.50", "Price is below 0")
        );

        String csv = service.exportRejectedRows(rows);

        assertTrue(csv.contains("Row Number"));
        assertTrue(csv.contains("Email is empty"));
        assertTrue(csv.contains("-25.50"));
        assertTrue(csv.contains("Price is below 0"));
    }

    @Test
    void testEmptyExport() throws IOException {

        String csv =
                service.exportRejectedRows(List.of());

        assertTrue(csv.contains("Row Number"));
        assertEquals(1, csv.lines().count());
    }
}
