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

    public void insertRows(Long datasetId, CsvData csvData) {

        String tableName = "ds_" + datasetId + "_raw";

        int columnCount = csvData.getHeaders().size();

        List<List<String>> rows = csvData.getRows();
        List<Integer> rowNumbers = csvData.getRowNumbers();

        if (rows.size() != rowNumbers.size()) {
            throw new IllegalArgumentException(
                    "CSV rows and original row numbers do not match."
            );
        }

        StringBuilder sql = new StringBuilder();

        sql.append("INSERT INTO `")
                .append(tableName)
                .append("` (row_num");

        for (int i = 1; i <= columnCount; i++) {
            sql.append(", `c")
                    .append(i)
                    .append("`");
        }

        sql.append(") VALUES (?");

        for (int i = 0; i < columnCount; i++) {
            sql.append(", ?");
        }

        sql.append(")");

        for (int start = 0; start < rows.size(); start += BATCH_SIZE) {

            int end = Math.min(start + BATCH_SIZE, rows.size());

            List<Object[]> batch = new ArrayList<>();

            for (int i = start; i < end; i++) {

                List<String> row = rows.get(i);

                if (row.size() != columnCount) {
                    throw new IllegalArgumentException(
                            "CSV row has an inconsistent number of columns."
                    );
                }

                Object[] values = new Object[columnCount + 1];

                // Preserve the original CSV row number.
                values[0] = rowNumbers.get(i);

                for (int j = 0; j < columnCount; j++) {
                    values[j + 1] = row.get(j);
                }

                batch.add(values);
            }

            jdbcTemplate.batchUpdate(sql.toString(), batch);
        }
    }

    public void importCsv(Long datasetId, CsvData csvData) {

        createRawTable(
                datasetId,
                csvData.getHeaders().size()
        );

        saveColumnHeaders(
                datasetId,
                csvData.getHeaders()
        );

        insertRows(datasetId, csvData);
    }
}