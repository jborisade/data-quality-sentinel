package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.model.CleanPageResponse;
import com.hackcamp.data_quality_sentinel.model.CompletedRunResponse;
import com.hackcamp.data_quality_sentinel.model.DownloadFile;
import com.hackcamp.data_quality_sentinel.model.ExportRunInfo;
import com.hackcamp.data_quality_sentinel.model.RawDatasetRow;
import com.hackcamp.data_quality_sentinel.model.RejectedEntry;
import com.hackcamp.data_quality_sentinel.model.RuleResultSummary;
import com.hackcamp.data_quality_sentinel.model.RunStatus;
import com.hackcamp.data_quality_sentinel.repository.ExportRepository;
import com.hackcamp.data_quality_sentinel.repository.RawDatasetRepository;
import com.hackcamp.data_quality_sentinel.repository.ValidationRunRepository;
import com.hackcamp.data_quality_sentinel.service.ExportService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** This class will check the clean CSV, the clean-row preview and the PDF report. */
class ExportServiceTests {

    @Test
    void cleanCsvKeepsOnlyRowsThatPassedEveryRule() {
        Fixture fixture = new Fixture();
        fixture.exports.rejected = Set.of(2L);

        DownloadFile file = fixture.service().cleanCsvForUser(12L, 7L).orElseThrow();
        String csv = new String(file.content(), StandardCharsets.UTF_8).replace("﻿", "");

        assertEquals("clean_customers_run12.csv", file.fileName());
        assertEquals("name,age\r\nAnn,34\r\n\"Smith, Jo\",-5\r\n", csv);
    }

    @Test
    void cleanCsvStopsSpreadsheetFormulas() {
        assertEquals("'=HYPERLINK(\"x\")", ExportService.safeCell("=HYPERLINK(\"x\")"));
        assertEquals("'@SUM(A1)", ExportService.safeCell("@SUM(A1)"));
        assertEquals("'-1+2", ExportService.safeCell("-1+2"));
        assertEquals("-5", ExportService.safeCell("-5"));
        assertEquals("-3.75", ExportService.safeCell("-3.75"));
        assertEquals("", ExportService.safeCell(null));
    }

    @Test
    void fileNamesNeverContainUnsafeCharacters() {
        assertEquals("my_data__v2_", ExportService.baseName("my data (v2).csv"));
        assertEquals(".._.._etc", ExportService.baseName("../../etc"));
        assertEquals("dataset", ExportService.baseName("  "));
    }

    @Test
    void missingOrOtherUsersRunGivesNothing() {
        Fixture fixture = new Fixture();
        fixture.exports.info = null;

        assertTrue(fixture.service().cleanCsvForUser(12L, 99L).isEmpty());
        assertTrue(fixture.service().reportPdfForUser(12L, 99L).isEmpty());
        assertTrue(fixture.service().cleanPageForUser(12L, 99L, 1, 50).isEmpty());
        assertFalse(fixture.raw.wasRead, "Raw data must not be read before ownership is confirmed");
    }

    @Test
    void cleanPreviewReturnsOnePageWithColumns() {
        Fixture fixture = new Fixture();
        fixture.raw.cleanTotal = 120;

        CleanPageResponse page = fixture.service().cleanPageForUser(12L, 7L, 2, 50).orElseThrow();

        assertEquals(120, page.total());
        assertEquals(List.of("name", "age"), page.columns());
        assertEquals(50L, fixture.raw.lastOffset);
        assertEquals(3, page.rows().size());
    }

    @Test
    void cleanPreviewRejectsBadPageSizes() {
        Fixture fixture = new Fixture();
        assertThrows(IllegalArgumentException.class, () -> fixture.service().cleanPageForUser(12L, 7L, 0, 50));
        assertThrows(IllegalArgumentException.class, () -> fixture.service().cleanPageForUser(12L, 7L, 1, 101));
    }

    @Test
    void reportPdfIsARealPdf() {
        Fixture fixture = new Fixture();

        DownloadFile file = fixture.service().reportPdfForUser(12L, 7L).orElseThrow();

        assertEquals("report_customers_run12.pdf", file.fileName());
        assertEquals("application/pdf", file.contentType());
        assertTrue(new String(file.content(), 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF-"));
    }

    private static final class Fixture {
        final FakeExportRepository exports = new FakeExportRepository();
        final FakeRawRepository raw = new FakeRawRepository();
        final FakeRunRepository runs = new FakeRunRepository();

        ExportService service() {
            return new ExportService(exports, raw, runs);
        }
    }

    private static final class FakeExportRepository extends ExportRepository {
        ExportRunInfo info = new ExportRunInfo(3L, "customers.csv");
        Set<Long> rejected = Set.of();

        FakeExportRepository() {
            super(null);
        }

        @Override
        public Optional<ExportRunInfo> findCompletedRunDataset(Long runId, Long userId) {
            return Optional.ofNullable(info);
        }

        @Override
        public Set<Long> findRejectedRowNumbers(Long runId, Long userId) {
            return rejected;
        }
    }

    private static final class FakeRawRepository extends RawDatasetRepository {
        boolean wasRead;
        long cleanTotal;
        long lastOffset = -1;
        final List<RawDatasetRow> rows = List.of(
                new RawDatasetRow(1, List.of("Ann", "34")),
                new RawDatasetRow(2, List.of("=cmd()", "")),
                new RawDatasetRow(3, List.of("Smith, Jo", "-5")));

        FakeRawRepository() {
            super(null);
        }

        @Override
        public List<String> findColumnNames(Long datasetId) {
            wasRead = true;
            return List.of("name", "age");
        }

        @Override
        public List<RawDatasetRow> findRowsAfter(Long datasetId, long afterRowNumber, int batchSize, int columnCount) {
            wasRead = true;
            List<RawDatasetRow> result = new ArrayList<>();
            for (RawDatasetRow row : rows) {
                if (row.rowNumber() > afterRowNumber) {
                    result.add(row);
                }
            }
            return result;
        }

        @Override
        public long countCleanRows(Long datasetId, Long runId) {
            wasRead = true;
            return cleanTotal;
        }

        @Override
        public List<RawDatasetRow> findCleanRowsPage(Long datasetId, Long runId, int columnCount, int limit, long offset) {
            wasRead = true;
            lastOffset = offset;
            return rows;
        }
    }

    private static final class FakeRunRepository extends ValidationRunRepository {
        FakeRunRepository() {
            super(null);
        }

        @Override
        public Optional<CompletedRunResponse> findCompletedRunForUser(Long runId, Long userId) {
            return Optional.of(new CompletedRunResponse(runId, 3L, Instant.parse("2026-12-09T10:00:00Z"),
                    Instant.parse("2026-12-09T10:00:02Z"), RunStatus.COMPLETED, new BigDecimal("66.67"),
                    3, 2, 1, List.of(new RuleResultSummary(1L, "NOT_NULL", "age", 2, 1))));
        }

        @Override
        public long countRejectedEntriesForUser(Long runId, Long userId) {
            return 1;
        }

        @Override
        public List<RejectedEntry> findRejectedEntriesForUser(Long runId, Long userId, int pageSize, long offset) {
            return List.of(new RejectedEntry(2L, 1L, "age", "", "Value is missing"));
        }
    }
}
