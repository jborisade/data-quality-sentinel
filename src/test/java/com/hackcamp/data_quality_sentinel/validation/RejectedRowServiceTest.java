package com.hackcamp.data_quality_sentinel.validation;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class RejectedRowServiceTest {

    private final RejectedRowService service =
            new RejectedRowService();

    @Test
    void testCollectBrokenRows() throws IOException {

        CsvValidationService validator =
                new CsvValidationService();

        ValidationResult result =
                validator.validate("test-data/broken_rows.csv");

        List<RejectedRow> rejected =
                service.collectBrokenRows(result);

        assertEquals(2, rejected.size());
    }

    @Test
    void testRejectionReason() throws IOException {

        CsvValidationService validator =
                new CsvValidationService();

        ValidationResult result =
                validator.validate("test-data/broken_rows.csv");

        List<RejectedRow> rejected =
                service.collectBrokenRows(result);

        assertEquals(1, rejected.get(0).rowNum());

        assertEquals("Row has 2 values, expected 5",
                rejected.get(0).reason());
    }

    @Test
    void testDuplicateRejectedRows() {

        List<RejectedRow> rejected = List.of(
                new RejectedRow(2, 1L, "email",
                        "", "Email is empty"),

                new RejectedRow(2, 2L, "price",
                        "-5", "Price is below 0"),

                new RejectedRow(5, 1L, "email",
                        "", "Email is empty")
        );

        assertEquals(2, service.countRejectedRows(rejected));
    }

    @Test
    void testNoRejectedRows() {

        assertEquals(0,
                service.countRejectedRows(List.of()));
    }

    @Test
    void testNotNullRuleFailure() {

        RejectedRowService service = new RejectedRowService();

        RejectedRow row = service.collectRuleFailure(
                3, 1L, "email", null,
                "Email must not be empty"
        );

        assertEquals(3, row.rowNum());
        assertEquals(1L, row.ruleId());
        assertEquals("email", row.columnName());
        assertNull(row.badValue());
        assertEquals("Email must not be empty", row.reason());
    }

    @Test
    void testUniqueRuleFailure() {

        RejectedRowService service = new RejectedRowService();

        RejectedRow row = service.collectRuleFailure(
                5, 2L, "customer_id", "101",
                "Duplicate value"
        );

        assertEquals(5, row.rowNum());
        assertEquals(2L, row.ruleId());
        assertEquals("customer_id", row.columnName());
        assertEquals("101", row.badValue());
        assertEquals("Duplicate value", row.reason());
    }

    @Test
    void testMultipleRuleFailuresOnSameRow() {

        RejectedRowService service = new RejectedRowService();

        List<RejectedRow> rejectedRows = List.of(
                service.collectRuleFailure(
                        4, 1L, "email", null,
                        "Missing email"),
                service.collectRuleFailure(
                        4, 2L, "customer_id", "101",
                        "Duplicate customer ID")
        );

        assertEquals(2, rejectedRows.size());
        assertEquals(1L, service.countRejectedRows(rejectedRows));
    }

}
