package com.hackcamp.data_quality_sentinel.service;

import com.hackcamp.data_quality_sentinel.model.CleanPageResponse;
import com.hackcamp.data_quality_sentinel.model.CleanRow;
import com.hackcamp.data_quality_sentinel.model.CompletedRunResponse;
import com.hackcamp.data_quality_sentinel.model.DownloadFile;
import com.hackcamp.data_quality_sentinel.model.ExportRunInfo;
import com.hackcamp.data_quality_sentinel.model.RawDatasetRow;
import com.hackcamp.data_quality_sentinel.model.RejectedEntry;
import com.hackcamp.data_quality_sentinel.model.RuleResultSummary;
import com.hackcamp.data_quality_sentinel.model.RuleType;
import com.hackcamp.data_quality_sentinel.repository.ExportRepository;
import com.hackcamp.data_quality_sentinel.repository.RawDatasetRepository;
import com.hackcamp.data_quality_sentinel.repository.ValidationRunRepository;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** This class will build the downloads for a finished run (e.g., the clean rows as CSV, the report as PDF). */
@Service
public class ExportService {

    static final int BATCH_SIZE = 1_000;
    static final int MAX_PAGE_SIZE = 100;
    static final int PDF_REJECTED_LIMIT = 200;
    static final int PDF_TEXT_LIMIT = 100;

    // A number such as -5 or -3.75 is safe; any other value starting like this could be run as a spreadsheet formula
    private static final Pattern PLAIN_NUMBER = Pattern.compile("-?[0-9]+([.,][0-9]+)?");
    private static final DateTimeFormatter PDF_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    private final ExportRepository exportRepository;
    private final RawDatasetRepository rawDatasetRepository;
    private final ValidationRunRepository validationRunRepository;

    public ExportService(
            ExportRepository exportRepository,
            RawDatasetRepository rawDatasetRepository,
            ValidationRunRepository validationRunRepository) {
        this.exportRepository = exportRepository;
        this.rawDatasetRepository = rawDatasetRepository;
        this.validationRunRepository = validationRunRepository;
    }

    /**
     * Builds a CSV with only the rows that passed every rule in this run.
     * Empty when the run is missing, not finished or belongs to someone else.
     */
    public Optional<DownloadFile> cleanCsvForUser(Long runId, Long userId) {
        Optional<ExportRunInfo> info = exportRepository.findCompletedRunDataset(runId, userId);
        if (info.isEmpty()) {
            return Optional.empty();
        }

        Long datasetId = info.get().datasetId();
        List<String> headers = rawDatasetRepository.findColumnNames(datasetId);
        Set<Long> rejectedRows = exportRepository.findRejectedRowNumbers(runId, userId);

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        // The BOM lets Excel open accents and other non-English letters correctly
        bytes.write(0xEF);
        bytes.write(0xBB);
        bytes.write(0xBF);

        try (Writer writer = new OutputStreamWriter(bytes, StandardCharsets.UTF_8);
             CSVPrinter csv = new CSVPrinter(writer, CSVFormat.DEFAULT)) {

            csv.printRecord(headers.stream().map(ExportService::safeCell).toList());

            long afterRowNumber = 0;
            while (true) {
                List<RawDatasetRow> batch = rawDatasetRepository.findRowsAfter(
                        datasetId, afterRowNumber, BATCH_SIZE, headers.size());
                for (RawDatasetRow row : batch) {
                    if (!rejectedRows.contains(row.rowNumber())) {
                        csv.printRecord(row.values().stream().map(ExportService::safeCell).toList());
                    }
                    afterRowNumber = row.rowNumber();
                }
                if (batch.size() < BATCH_SIZE) {
                    break;
                }
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("The clean CSV could not be created.", exception);
        }

        String fileName = "clean_" + baseName(info.get().datasetName()) + "_run" + runId + ".csv";
        return Optional.of(new DownloadFile(fileName, "text/csv; charset=UTF-8", bytes.toByteArray()));
    }

    /** Returns one page of the clean rows, for the preview table on the Report page. */
    public Optional<CleanPageResponse> cleanPageForUser(Long runId, Long userId, int page, int pageSize) {
        if (page < 1) {
            throw new IllegalArgumentException("Page must be 1 or higher.");
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Page size must be between 1 and 100.");
        }
        Optional<ExportRunInfo> info = exportRepository.findCompletedRunDataset(runId, userId);
        if (info.isEmpty()) {
            return Optional.empty();
        }

        Long datasetId = info.get().datasetId();
        List<String> columns = rawDatasetRepository.findColumnNames(datasetId);
        long total = rawDatasetRepository.countCleanRows(datasetId, runId);
        long offset = Math.multiplyExact((long) page - 1L, pageSize);
        List<CleanRow> rows = offset >= total
                ? List.of()
                : rawDatasetRepository.findCleanRowsPage(datasetId, runId, columns.size(), pageSize, offset)
                        .stream()
                        .map(row -> new CleanRow(row.rowNumber(), row.values()))
                        .toList();

        return Optional.of(new CleanPageResponse(runId, page, pageSize, total, columns, rows));
    }

    /** Builds a PDF of the saved report: score, totals, rule results and the first rejected rows. */
    public Optional<DownloadFile> reportPdfForUser(Long runId, Long userId) {
        Optional<ExportRunInfo> info = exportRepository.findCompletedRunDataset(runId, userId);
        Optional<CompletedRunResponse> report = validationRunRepository.findCompletedRunForUser(runId, userId);
        if (info.isEmpty() || report.isEmpty()) {
            return Optional.empty();
        }

        long totalEntries = validationRunRepository.countRejectedEntriesForUser(runId, userId);
        List<RejectedEntry> entries = totalEntries == 0
                ? List.of()
                : validationRunRepository.findRejectedEntriesForUser(runId, userId, PDF_REJECTED_LIMIT, 0);

        byte[] pdf = buildPdf(info.get().datasetName(), report.get(), entries, totalEntries);
        String fileName = "report_" + baseName(info.get().datasetName()) + "_run" + runId + ".pdf";
        return Optional.of(new DownloadFile(fileName, "application/pdf", pdf));
    }

    static byte[] buildPdf(String datasetName, CompletedRunResponse run, List<RejectedEntry> entries, long totalEntries) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 36, 36, 36, 36);
        Font title = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18);
        Font heading = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13);
        Font normal = FontFactory.getFont(FontFactory.HELVETICA, 10);
        Font small = FontFactory.getFont(FontFactory.HELVETICA, 8);

        try {
            PdfWriter.getInstance(document, bytes);
            document.addTitle("Data quality report");
            document.open();

            document.add(new Paragraph("Data quality report", title));
            document.add(new Paragraph("Dataset: " + shorten(datasetName), normal));
            document.add(new Paragraph("Run " + run.runId() + " · started " + time(run.startedAt())
                    + " · finished " + time(run.completedAt()), normal));
            document.add(new Paragraph(" "));

            document.add(new Paragraph("Quality score: "
                    + (run.score() == null ? "-" : run.score().toPlainString() + "%"), heading));
            document.add(new Paragraph("Rows checked: " + run.totalRows()
                    + "   Passed: " + run.passedRows()
                    + "   Rejected: " + run.failedRows(), normal));
            document.add(new Paragraph(" "));

            document.add(new Paragraph("Rule results", heading));
            PdfPTable rules = table(new float[] {3, 3, 1.3f, 1.3f}, small, "Rule", "Column", "Passed", "Failed");
            for (RuleResultSummary rule : run.rules()) {
                addRow(rules, small, ruleLabel(rule.type()), shorten(rule.column()),
                        String.valueOf(rule.passed()), String.valueOf(rule.failed()));
            }
            document.add(rules);
            document.add(new Paragraph(" "));

            document.add(new Paragraph("Rejected rows", heading));
            if (entries.isEmpty()) {
                document.add(new Paragraph("No rows were rejected in this run.", normal));
            } else {
                if (totalEntries > entries.size()) {
                    // Keep the PDF short; the full list is on the Report page
                    document.add(new Paragraph("Showing the first " + entries.size() + " of " + totalEntries
                            + " failed checks. The Report page lists them all.", small));
                }
                PdfPTable rejected = table(new float[] {1, 2, 3, 4}, small, "Row", "Column", "Value", "Reason");
                for (RejectedEntry entry : entries) {
                    addRow(rejected, small, String.valueOf(entry.rowNumber()), shorten(entry.column()),
                            shorten(entry.value()), shorten(entry.reason()));
                }
                document.add(rejected);
            }
        } catch (DocumentException exception) {
            throw new IllegalStateException("The PDF report could not be created.", exception);
        } finally {
            if (document.isOpen()) {
                document.close();
            }
        }
        return bytes.toByteArray();
    }

    /** Stops a cell such as "=HYPERLINK(...)" from running as a formula when the CSV is opened in Excel. */
    public static String safeCell(String value) {
        if (value == null || value.isEmpty()) {
            return value == null ? "" : value;
        }
        char first = value.charAt(0);
        boolean risky = first == '=' || first == '+' || first == '@' || first == '\t' || first == '\r'
                || (first == '-' && !PLAIN_NUMBER.matcher(value).matches());
        return risky ? "'" + value : value;
    }

    /** Turns "my data (v2).csv" into "my_data__v2_" so it is safe inside a file name. */
    public static String baseName(String datasetName) {
        if (datasetName == null || datasetName.isBlank()) {
            return "dataset";
        }
        String name = datasetName.replaceFirst("(?i)\\.csv$", "").replaceAll("[^A-Za-z0-9._-]", "_");
        if (name.length() > 60) {
            name = name.substring(0, 60);
        }
        return name.isBlank() ? "dataset" : name;
    }

    private static PdfPTable table(float[] widths, Font font, String... headers) {
        PdfPTable table = new PdfPTable(widths);
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String header : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(header, font));
            cell.setBackgroundColor(new Color(230, 230, 230));
            table.addCell(cell);
        }
        return table;
    }

    private static void addRow(PdfPTable table, Font font, String... values) {
        for (String value : values) {
            table.addCell(new PdfPCell(new Phrase(value, font)));
        }
    }

    private static String ruleLabel(String type) {
        try {
            return RuleType.valueOf(type).getDisplayName();
        } catch (IllegalArgumentException | NullPointerException exception) {
            return type == null ? "-" : type;
        }
    }

    private static String shorten(String value) {
        if (value == null) {
            return "";
        }
        return value.length() > PDF_TEXT_LIMIT ? value.substring(0, PDF_TEXT_LIMIT) + "…" : value;
    }

    private static String time(java.time.Instant instant) {
        return instant == null ? "-" : PDF_TIME.format(instant);
    }
}
