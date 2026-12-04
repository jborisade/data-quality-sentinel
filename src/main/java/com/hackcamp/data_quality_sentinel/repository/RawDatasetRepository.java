package com.hackcamp.data_quality_sentinel.repository;

import com.hackcamp.data_quality_sentinel.service.CsvData;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

@Repository
public class RawDatasetRepository {

    private static final int BATCH_SIZE = 1000;

    private final JdbcTemplate jdbcTemplate;

    public RawDatasetRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // Create a separate raw table for the uploaded dataset.
    public void createRawTable(Long datasetId, int columnCount) {

        if (datasetId == null || datasetId <= 0) {
            throw new IllegalArgumentException("Invalid dataset ID.");
        }

        if (columnCount < 1 || columnCount > 100) {
            throw new IllegalArgumentException("Invalid column count.");
        }

        String tableName = "ds_" + datasetId + "_raw";

        StringBuilder sql = new StringBuilder();

        sql.append("CREATE TABLE `")
                .append(tableName)
                .append("` (")
                .append("row_num BIGINT NOT NULL PRIMARY KEY");

        for (int i = 1; i <= columnCount; i++) {
            sql.append(", `c")
                    .append(i)
                    .append("` LONGTEXT");
        }

        sql.append(")");

        jdbcTemplate.execute(sql.toString());
    }

    // Save the original CSV headers in dataset_columns.
    public void saveColumnHeaders(Long datasetId, List<String> headers) {

        String sql = """
                INSERT INTO dataset_columns
                (dataset_id, column_name, column_index)
                VALUES (?, ?, ?)
                """;

        for (int i = 0; i < headers.size(); i++) {

            jdbcTemplate.update(
                    sql,
                    datasetId,
                    headers.get(i),
                    i + 1
            );
        }
    }

    // Insert CSV data into the raw table in batches of 1,000.
    public void insertRows(Long datasetId, CsvData csvData) {

        String tableName = "ds_" + datasetId + "_raw";

        int columnCount = csvData.getHeaders().size();

        StringBuilder sql = new StringBuilder();

        sql.append("INSERT INTO `")
                .append(tableName)
                .append("` (row_num");

        for (int i = 1; i <= columnCount; i++) {
            sql.append(", c").append(i).append("");
        }

        sql.append(") VALUES (?");

        for (int i = 0; i < columnCount; i++) {
            sql.append(", ?");
        }

        sql.append(")");

        List<List<String>> rows = csvData.getRows();

        for (int start = 0; start < rows.size(); start += BATCH_SIZE) {

            int end = Math.min(start + BATCH_SIZE, rows.size());

            List<Object[]> batch = new ArrayList<>();

            for (int i = start; i < end; i++) {

                List<String> row = rows.get(i);

                if (row.size() != columnCount) {
                    throw new IllegalArgumentException(
                            "CSV row has an inconsistent number of columns.");
                }

                Object[] values = new Object[columnCount + 1];

                // Row numbers start at 1.
                values[0] = (long) i + 1;

                for (int j = 0; j < columnCount; j++) {
                    values[j + 1] = row.get(j);
                }

                batch.add(values);
            }

            jdbcTemplate.batchUpdate(sql.toString(), batch);
        }
    }

    // Import the headers and rows into the raw dataset table.
    public void importCsv(Long datasetId, CsvData csvData) {

        createRawTable(datasetId, csvData.getHeaders().size());

        saveColumnHeaders(datasetId, csvData.getHeaders());

        insertRows(datasetId, csvData);
    }
}