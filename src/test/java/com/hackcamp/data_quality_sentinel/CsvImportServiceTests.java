package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.service.CsvData;
import com.hackcamp.data_quality_sentinel.service.CsvImportService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CsvImportServiceTests {

    private final CsvImportService csvImportService = new CsvImportService();

    @Test
    void stripsLeadingUtf8BomFromFirstHeader() throws Exception {
        CsvData csv = read("\uFEFFName,Email\nShane,shane@example.com\n");

        assertEquals(List.of("Name", "Email"), csv.getHeaders());
        assertEquals(List.of(List.of("Shane", "shane@example.com")), csv.getRows());
        assertFalse(csv.getHeaders().get(0).startsWith("\uFEFF"));
    }

    @Test
    void rejectsBlankHeaderWithClearMessage() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> read("Name,   ,Email\nShane,blank,shane@example.com\n"));

        assertEquals(
                "CSV header at column 2 is blank. Every column must have a non-empty name.",
                error.getMessage());
    }

    @Test
    void rejectsExactDuplicateHeadersWithClearMessage() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> read("Name,Email,Name\nShane,shane@example.com,Other\n"));

        assertEquals(
                "CSV contains duplicate header names. Each column header must be unique.",
                error.getMessage());
    }

    @Test
    void rejectsHeaderLongerThan255CharactersWithClearMessage() {
        String longHeader = "H".repeat(256);
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> read("Name," + longHeader + "\nShane,value\n"));

        assertEquals(
                "CSV header at column 2 exceeds the maximum length of 255 characters.",
                error.getMessage());
    }

    @Test
    void acceptsValidNormalQuotedAndMultiColumnHeaders() throws Exception {
        CsvData csv = read("id,\"Last, First\",\"Email Address\"\n1,\"Sithole, Shane\",shane@example.com\n");

        assertEquals(List.of("id", "Last, First", "Email Address"), csv.getHeaders());
        assertEquals(
                List.of(List.of("1", "Sithole, Shane", "shane@example.com")),
                csv.getRows());
    }

    @Test
    void acceptsHeaderAt255CharactersAndCaseDistinctNames() throws Exception {
        String maximumLengthHeader = "H".repeat(255);
        CsvData csv = read("Name,name," + maximumLengthHeader + "\nA,a,value\n");

        assertEquals(List.of("Name", "name", maximumLengthHeader), csv.getHeaders());
    }

    private CsvData read(String csvText) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "headers.csv",
                "text/csv",
                csvText.getBytes(StandardCharsets.UTF_8));
        return csvImportService.readCsv(file);
    }
}
