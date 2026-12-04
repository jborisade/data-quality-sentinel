package com.hackcamp.data_quality_sentinel.validation;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

import java.io.IOException;
import java.io.StringWriter;
import java.util.List;

public class CsvExportService {

    public String exportRejectedRows(
            List<RejectedRow> rejectedRows)
            throws IOException {

        StringWriter writer = new StringWriter();

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader("Row Number", "Column",
                        "Incorrect Value", "Reason")
                .get();

        try (CSVPrinter printer =
                     new CSVPrinter(writer, format)) {

            for (RejectedRow row : rejectedRows) {

                printer.printRecord(
                        row.rowNum(),
                        safeValue(row.columnName()),
                        safeValue(row.badValue()),
                        safeValue(row.reason())
                );
            }
        }

        return writer.toString();
    }

    // Protect spreadsheet users from unsafe formulas
    public String safeValue(String value) {

        if (value == null) {
            return "";
        }

        // Preserve ordinary negative numbers
        if (value.matches("-[0-9]+(\\.[0-9]+)?")) {
            return value;
        }

        String trimmed = value.stripLeading();

        if (value.startsWith("\t") ||
                value.startsWith("\r") ||
                value.startsWith("\n") ||
                trimmed.startsWith("=") ||
                trimmed.startsWith("+") ||
                trimmed.startsWith("-") ||
                trimmed.startsWith("@")) {

            return "'" + value;
        }

        return value;
    }
}
