package com.hackcamp.data_quality_sentinel.repository;

import com.hackcamp.data_quality_sentinel.validation.RejectedRow;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.stream.Collectors;

@Repository
public class RejectedRowRepository {

    private final JdbcTemplate jdbcTemplate;

    public RejectedRowRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void saveRejectedRows(
            Long runId,
            Long datasetId,
            List<RejectedRow> rejectedRows) {

        String sql = """
                INSERT INTO rejected_rows
                (run_id, dataset_id, row_num, row_data, rejection_reason)
                VALUES (?, ?, ?, ?, ?)
                """;

        for (RejectedRow rejected : rejectedRows) {

            String rowData = rejected.rowData().stream()
                    .map(this::toJsonString)
                    .collect(Collectors.joining(",", "[", "]"));

            jdbcTemplate.update(
                    sql,
                    runId,
                    datasetId,
                    rejected.rowNum(),
                    rowData,
                    rejected.reason()
            );
        }
    }

    private String toJsonString(String value) {

        if (value == null) {
            return "null";
        }

        StringBuilder json = new StringBuilder("\"");

        for (char character : value.toCharArray()) {
            switch (character) {
                case '"' -> json.append("\\\"");
                case '\\' -> json.append("\\\\");
                case '\b' -> json.append("\\b");
                case '\f' -> json.append("\\f");
                case '\n' -> json.append("\\n");
                case '\r' -> json.append("\\r");
                case '\t' -> json.append("\\t");
                default -> {
                    if (character < 0x20) {
                        json.append(String.format(
                                "\\u%04x", (int) character
                        ));
                    } else {
                        json.append(character);
                    }
                }
            }
        }

        json.append("\"");
        return json.toString();
    }
}