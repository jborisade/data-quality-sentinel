package com.hackcamp.data_quality_sentinel.repository;

import com.hackcamp.data_quality_sentinel.model.ProfileColumn;
import com.hackcamp.data_quality_sentinel.model.RawDatasetRow;
import com.hackcamp.data_quality_sentinel.service.CsvData;
import com.hackcamp.data_quality_sentinel.service.ColumnValueProfiler;
import com.hackcamp.data_quality_sentinel.service.RawDatasetNotAvailableException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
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
        if (datasetId == null || datasetId <= 0) {
            throw new IllegalArgumentException("Invalid dataset ID.");
        }
        if (headers == null) {
            throw new IllegalArgumentException("CSV headers are required.");
        }

        String sql = """
                INSERT INTO dataset_columns
                (dataset_id, column_name, column_index)
                VALUES (?, ?, ?)
                """;

        for (int i = 0; i < headers.size(); i++) {
            String header = headers.get(i);
            // Keep application validation aligned with schema.sql's
            // VARCHAR(255), regardless of the MySQL SQL mode. Validate here,
            // during metadata insertion, so a failure after earlier headers
            // have been inserted exercises the import cleanup path.
            if (header == null || header.codePointCount(0, header.length()) > 255) {
                throw new IllegalArgumentException(
                        "CSV header exceeds the maximum length of 255 characters.");
            }

            jdbcTemplate.update(
                    sql,
                    datasetId,
                    header,
                    i + 1
            );
        }
    }

    // Insert CSV data into the raw table in batches of 1,000.
    public void insertRows(Long datasetId, CsvData csvData) {
        if (datasetId == null || datasetId <= 0) {
            throw new IllegalArgumentException("Invalid dataset ID.");
        }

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


    /**
     * Counts the actual imported records after dataset ownership has already
     * been checked by the calling service. The table name is generated only
     * from the positive numeric dataset ID.
     */
    public long countRows(Long datasetId) {
        if (datasetId == null || datasetId <= 0) {
            throw new IllegalArgumentException("Invalid dataset ID.");
        }

        String tableName = "ds_" + datasetId + "_raw";
        if (!rawTableExists(tableName)) {
            throw new RawDatasetNotAvailableException();
        }

        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM `" + tableName + "`",
                Long.class
        );
        return count == null ? 0 : count;
    }

    /**
     * Calculates missing/distinct counts in one aggregate query, then scans
     * the raw values once to detect each column's type and calculate numeric
     * bounds using BigDecimal. This avoids MySQL's text ordering and avoids
     * lossy floating-point conversions.
     *
     * The SQL identifiers are generated only from the positive numeric
     * dataset ID and stored column positions. Uploaded header text and cell
     * values are never inserted into SQL.
     */
    public List<ProfileColumn> calculateColumnStatistics(
            Long datasetId,
            List<ProfileColumn> columns) {

        if (datasetId == null || datasetId <= 0) {
            throw new IllegalArgumentException("Invalid dataset ID.");
        }

        if (columns == null || columns.isEmpty()) {
            return List.of();
        }

        if (columns.size() > 100) {
            throw new IllegalArgumentException("A dataset cannot contain more than 100 columns.");
        }

        String tableName = "ds_" + datasetId + "_raw";
        if (!rawTableExists(tableName)) {
            throw new RawDatasetNotAvailableException();
        }

        // First query: count missing and distinct values in the database.
        StringBuilder statisticsSql = new StringBuilder("SELECT 1 AS profile_row");

        for (int i = 0; i < columns.size(); i++) {
            String rawColumn = "`c" + (i + 1) + "`";
            String aliasPrefix = "c" + (i + 1);
            String isMissing = "(" + rawColumn + " IS NULL OR TRIM(" + rawColumn + ") = '')";

            statisticsSql.append(
                    ", COALESCE(SUM(CASE WHEN ").append(isMissing)
                    .append(" THEN 1 ELSE 0 END), 0) AS ")
                    .append(aliasPrefix).append("_null_count");

            statisticsSql.append(
                    ", COUNT(DISTINCT CASE WHEN ").append(isMissing)
                    .append(" THEN NULL ELSE BINARY ").append(rawColumn)
                    .append(" END) AS ")
                    .append(aliasPrefix).append("_distinct_count");
        }

        statisticsSql.append(" FROM `").append(tableName).append("`");

        List<ProfileColumn> basicStatistics = jdbcTemplate.queryForObject(
                statisticsSql.toString(),
                (rs, rowNum) -> {
                    List<ProfileColumn> result = new ArrayList<>(columns.size());

                    for (int i = 0; i < columns.size(); i++) {
                        ProfileColumn original = columns.get(i);
                        String aliasPrefix = "c" + (i + 1);

                        result.add(new ProfileColumn(
                                original.name(),
                                "unknown",
                                rs.getLong(aliasPrefix + "_null_count"),
                                rs.getLong(aliasPrefix + "_distinct_count"),
                                null,
                                null
                        ));
                    }

                    return result;
                }
        );

        // Second query: inspect values in row order. The accumulators retain
        // only a count, type flag and two BigDecimal values per column; they
        // do not keep the dataset's cell contents in application memory.
        ColumnValueProfiler.Accumulator[] accumulators = new ColumnValueProfiler.Accumulator[columns.size()];
        StringBuilder valuesSql = new StringBuilder("SELECT ");

        for (int i = 0; i < columns.size(); i++) {
            if (i > 0) {
                valuesSql.append(", ");
            }
            valuesSql.append("`c").append(i + 1).append("`");
            accumulators[i] = new ColumnValueProfiler.Accumulator();
        }

        valuesSql.append(" FROM `").append(tableName).append("` ORDER BY row_num");

        // Say it is a RowCallbackHandler (one call per row), so VS Code doesn't see two possible methods
        jdbcTemplate.query(valuesSql.toString(), (RowCallbackHandler) rs -> {
            for (int i = 0; i < accumulators.length; i++) {
                accumulators[i].accept(rs.getString(i + 1));
            }
        });

        List<ProfileColumn> profiledColumns = new ArrayList<>(columns.size());
        for (int i = 0; i < basicStatistics.size(); i++) {
            ProfileColumn basic = basicStatistics.get(i);
            ColumnValueProfiler.Accumulator accumulator = accumulators[i];

            profiledColumns.add(new ProfileColumn(
                    basic.name(),
                    accumulator.getType(),
                    basic.nullCount(),
                    basic.distinctCount(),
                    accumulator.getMinimum(),
                    accumulator.getMaximum()
            ));
        }

        return profiledColumns;
    }

    /**
     * Returns the original CSV headers in their stable 1-based column order.
     * Header text is only returned as data; it is never used as an SQL identifier.
     */
    public List<String> findColumnNames(Long datasetId) {
        if (datasetId == null || datasetId <= 0) {
            throw new IllegalArgumentException("Invalid dataset ID.");
        }

        List<String> names = jdbcTemplate.query(
                "SELECT column_name, column_index FROM dataset_columns WHERE dataset_id = ? ORDER BY column_index",
                (rs, rowNum) -> {
                    int expectedIndex = rowNum + 1;
                    if (rs.getInt("column_index") != expectedIndex) {
                        throw new RawDatasetNotAvailableException();
                    }
                    return rs.getString("column_name");
                },
                datasetId
        );
        if (names.isEmpty() || names.size() > 100) {
            throw new RawDatasetNotAvailableException();
        }
        return names;
    }

    /**
     * Reads at most one batch of source records after the supplied row number.
     * Only numeric column positions are interpolated into the generated raw
     * table SQL; all values and paging inputs are bound parameters.
     */
    public List<RawDatasetRow> findRowsAfter(
            Long datasetId,
            long afterRowNumber,
            int batchSize,
            int columnCount) {

        if (datasetId == null || datasetId <= 0 || afterRowNumber < 0
                || batchSize < 1 || batchSize > BATCH_SIZE
                || columnCount < 1 || columnCount > 100) {
            throw new IllegalArgumentException("Invalid dataset batch request.");
        }

        String tableName = "ds_" + datasetId + "_raw";
        if (!rawTableExists(tableName)) {
            throw new RawDatasetNotAvailableException();
        }

        StringBuilder sql = new StringBuilder("SELECT row_num");
        for (int index = 1; index <= columnCount; index++) {
            sql.append(", `c").append(index).append("`");
        }
        sql.append(" FROM `").append(tableName)
                .append("` WHERE row_num > ? ORDER BY row_num LIMIT ?");

        return jdbcTemplate.query(sql.toString(), (rs, rowNum) -> {
            List<String> values = new ArrayList<>(columnCount);
            for (int index = 1; index <= columnCount; index++) {
                values.add(rs.getString(index + 1));
            }
            return new RawDatasetRow(rs.getLong("row_num"), values);
        }, afterRowNumber, batchSize);
    }

    /**
     * Reads one column from a raw dataset in bounded row-number batches.
     * The SQL column identifier is generated only from a validated 1-based
     * column position; the CSV header and cell values are never SQL text.
     */
    public List<RawDatasetRow> findColumnRowsAfter(
            Long datasetId,
            long afterRowNumber,
            int batchSize,
            int columnIndex) {

        if (datasetId == null || datasetId <= 0 || afterRowNumber < 0
                || batchSize < 1 || batchSize > BATCH_SIZE
                || columnIndex < 1 || columnIndex > 100) {
            throw new IllegalArgumentException("Invalid reference-column batch request.");
        }

        String tableName = "ds_" + datasetId + "_raw";
        if (!rawTableExists(tableName)) {
            throw new RawDatasetNotAvailableException();
        }

        String sql = "SELECT row_num, `c" + columnIndex + "` AS cell_value FROM `" + tableName
                + "` WHERE row_num > ? ORDER BY row_num LIMIT ?";

        return jdbcTemplate.query(sql,
                (rs, rowNum) -> new RawDatasetRow(
                        rs.getLong("row_num"),
                        java.util.Collections.singletonList(rs.getString("cell_value"))),
                afterRowNumber,
                batchSize);
    }

    /**
     * Counts the source rows that a run did NOT reject (the clean rows).
     * Only the numeric dataset ID is used in the table name; the run ID is bound.
     */
    public long countCleanRows(Long datasetId, Long runId) {
        String tableName = checkedRawTable(datasetId, runId);
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM `" + tableName + "` t WHERE NOT EXISTS ("
                        + "SELECT 1 FROM rejected_rows rr WHERE rr.run_id = ? AND rr.row_num = t.row_num)",
                Long.class,
                runId);
        return count == null ? 0 : count;
    }

    /** Reads one page of clean rows (rows the run did not reject), in source order. */
    public List<RawDatasetRow> findCleanRowsPage(
            Long datasetId, Long runId, int columnCount, int limit, long offset) {
        if (columnCount < 1 || columnCount > 100 || limit < 1 || limit > 100 || offset < 0) {
            throw new IllegalArgumentException("Invalid clean-row page request.");
        }
        String tableName = checkedRawTable(datasetId, runId);

        StringBuilder sql = new StringBuilder("SELECT t.row_num");
        for (int index = 1; index <= columnCount; index++) {
            sql.append(", t.`c").append(index).append("`");
        }
        sql.append(" FROM `").append(tableName).append("` t WHERE NOT EXISTS (")
                .append("SELECT 1 FROM rejected_rows rr WHERE rr.run_id = ? AND rr.row_num = t.row_num)")
                .append(" ORDER BY t.row_num LIMIT ? OFFSET ?");

        return jdbcTemplate.query(sql.toString(), (rs, rowNum) -> {
            List<String> values = new ArrayList<>(columnCount);
            for (int index = 1; index <= columnCount; index++) {
                values.add(rs.getString(index + 1));
            }
            return new RawDatasetRow(rs.getLong("row_num"), values);
        }, runId, limit, offset);
    }

    private String checkedRawTable(Long datasetId, Long runId) {
        if (datasetId == null || datasetId <= 0 || runId == null || runId <= 0) {
            throw new IllegalArgumentException("Invalid dataset or run ID.");
        }
        String tableName = "ds_" + datasetId + "_raw";
        if (!rawTableExists(tableName)) {
            throw new RawDatasetNotAvailableException();
        }
        return tableName;
    }

    /**
     * Confirms that the generated raw table exists before querying it. The
     * table name is a bound value in this metadata query.
     */
    private boolean rawTableExists(String tableName) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables " +
                        "WHERE table_schema = DATABASE() AND table_name = ?",
                Integer.class,
                tableName
        );

        return count != null && count > 0;
    }

    /**
     * Removes the generated raw table during failed-import compensation.
     * The identifier is constructed only from a validated positive numeric ID;
     * no uploaded filename, header, or request value enters the SQL identifier.
     */
    public void dropRawTable(Long datasetId) {
        if (datasetId == null || datasetId <= 0) {
            throw new IllegalArgumentException("Invalid dataset ID.");
        }

        String tableName = "ds_" + datasetId + "_raw";
        jdbcTemplate.execute("DROP TABLE IF EXISTS `" + tableName + "`");
    }

}