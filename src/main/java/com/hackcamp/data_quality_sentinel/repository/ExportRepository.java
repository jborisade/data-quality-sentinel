package com.hackcamp.data_quality_sentinel.repository;

import com.hackcamp.data_quality_sentinel.model.ExportRunInfo;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** This class will read what the downloads need (e.g., which rows a run rejected). */
@Repository
public class ExportRepository {

    private final JdbcTemplate jdbcTemplate;

    public ExportRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** Finds the dataset of a COMPLETED run, only if the signed-in user owns it. */
    public Optional<ExportRunInfo> findCompletedRunDataset(Long runId, Long userId) {
        if (!isPositive(runId) || !isPositive(userId)) {
            return Optional.empty();
        }
        List<ExportRunInfo> matches = jdbcTemplate.query("""
                SELECT d.id, d.filename
                FROM runs r
                INNER JOIN datasets d ON d.id = r.dataset_id
                WHERE r.id = ? AND d.user_id = ? AND r.status = 'COMPLETED'
                """,
                (rs, rowNum) -> new ExportRunInfo(rs.getLong("id"), rs.getString("filename")),
                runId,
                userId
        );
        return matches.isEmpty() ? Optional.empty() : Optional.of(matches.get(0));
    }

    /** Returns the source row numbers that failed at least one rule in this run. */
    public Set<Long> findRejectedRowNumbers(Long runId, Long userId) {
        if (!isPositive(runId) || !isPositive(userId)) {
            return Set.of();
        }
        // The ownership join is repeated here as defence in depth
        List<Long> rowNumbers = jdbcTemplate.queryForList("""
                SELECT rr.row_num
                FROM rejected_rows rr
                INNER JOIN runs r ON r.id = rr.run_id
                INNER JOIN datasets d ON d.id = r.dataset_id
                WHERE r.id = ? AND d.user_id = ? AND r.status = 'COMPLETED'
                """, Long.class, runId, userId);
        return new HashSet<>(rowNumbers);
    }

    private static boolean isPositive(Long value) {
        return value != null && value > 0;
    }
}
