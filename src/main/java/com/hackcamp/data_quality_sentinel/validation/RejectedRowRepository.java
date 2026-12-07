package com.hackcamp.data_quality_sentinel.validation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.JacksonException;
import java.util.Map;

@Repository
public class RejectedRowRepository {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public RejectedRowRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }
    @Transactional
    public void saveAll(long runId, long datasetId,
                        List<RejectedRow> rejectedRows,
                        Map<Integer, List<String>> originalRows) {

        String sql = """
                INSERT INTO rejected_rows
                (run_id, dataset_id, row_num, rule_id,
                 column_name, bad_value, row_data,
                 rejection_reason)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;

        jdbcTemplate.batchUpdate(
                sql,
                rejectedRows,
                500,
                (ps, row) -> {
                    ps.setLong(1, runId);
                    ps.setLong(2, datasetId);
                    ps.setInt(3, row.rowNum());
                    ps.setObject(4, row.ruleId());
                    ps.setString(5, row.columnName());
                    ps.setString(6, row.badValue());
                    ps.setString(7, convertToJson(
                            originalRows.get(row.rowNum())
                    ));
                    ps.setString(8, row.reason());
                }
        );
    }

    public List<RejectedRow> findByRunId(long runId) {

        String sql = """
            SELECT row_num, rule_id, column_name,
                   bad_value, rejection_reason
            FROM rejected_rows
            WHERE run_id = ?
            ORDER BY row_num, id
            """;

        return jdbcTemplate.query(
                sql,
                (rs, rowIndex) -> new RejectedRow(
                        rs.getInt("row_num"),
                        rs.getObject("rule_id", Long.class),
                        rs.getString("column_name"),
                        rs.getString("bad_value"),
                        rs.getString("rejection_reason")
                ),
                runId
        );
    }

    private String convertToJson(List<String> values) {

        if (values == null) {
            throw new IllegalArgumentException(
                    "Original row data is missing");
        }

        try {
            return objectMapper.writeValueAsString(values);
        } catch (JacksonException e) {
            throw new IllegalStateException(
                    "Unable to convert row data to JSON", e);
        }
    }

}
