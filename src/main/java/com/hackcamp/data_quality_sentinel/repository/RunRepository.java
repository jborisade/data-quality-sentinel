package com.hackcamp.data_quality_sentinel.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;

@Repository
public class RunRepository {

    private final JdbcTemplate jdbcTemplate;

    public RunRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Long createRun(Long datasetId) {
        String sql = """
                INSERT INTO runs (dataset_id, status)
                VALUES (?, 'RUNNING')
                """;

        KeyHolder keyHolder = new GeneratedKeyHolder();

        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    sql,
                    Statement.RETURN_GENERATED_KEYS
            );
            statement.setLong(1, datasetId);
            return statement;
        }, keyHolder);

        if (keyHolder.getKey() == null) {
            throw new IllegalStateException(
                    "Failed to create validation run."
            );
        }

        return keyHolder.getKey().longValue();
    }

    public void completeRun(
            Long runId,
            int totalRows,
            int passedRows,
            int failedRows) {

        String sql = """
                UPDATE runs
                SET completed_at = CURRENT_TIMESTAMP,
                    status = 'COMPLETED',
                    total_rows = ?,
                    passed_rows = ?,
                    failed_rows = ?
                WHERE id = ?
                """;

        int updated = jdbcTemplate.update(
                sql,
                totalRows,
                passedRows,
                failedRows,
                runId
        );

        if (updated != 1) {
            throw new IllegalStateException(
                    "Failed to complete validation run."
            );
        }
    }

    public void failRun(Long runId) {
        String sql = """
                UPDATE runs
                SET completed_at = CURRENT_TIMESTAMP,
                    status = 'FAILED'
                WHERE id = ?
                """;

        int updated = jdbcTemplate.update(sql, runId);

        if (updated != 1) {
            throw new IllegalStateException(
                    "Failed to mark validation run as failed."
            );
        }
    }
}