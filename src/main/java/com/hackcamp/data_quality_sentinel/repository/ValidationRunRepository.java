package com.hackcamp.data_quality_sentinel.repository;

import com.hackcamp.data_quality_sentinel.model.RejectedRowDraft;
import com.hackcamp.data_quality_sentinel.model.CompletedRunResponse;
import com.hackcamp.data_quality_sentinel.model.RejectedEntry;
import com.hackcamp.data_quality_sentinel.model.RuleFailureDetail;
import com.hackcamp.data_quality_sentinel.model.RuleResultSummary;
import com.hackcamp.data_quality_sentinel.model.RunHistoryItem;
import com.hackcamp.data_quality_sentinel.model.RunStatus;
import com.hackcamp.data_quality_sentinel.model.RunStartResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Database operations for the validation-run lifecycle. */
@Repository
public class ValidationRunRepository {

    private final JdbcTemplate jdbcTemplate;

    public ValidationRunRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Confirms ownership before the service reads the dataset's raw table or
     * its rules. Missing and non-owned datasets both return false.
     */
    public boolean datasetBelongsToUser(Long datasetId, Long userId) {
        if (!isPositive(datasetId) || !isPositive(userId)) {
            return false;
        }

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM datasets WHERE id = ? AND user_id = ?",
                Integer.class,
                datasetId,
                userId
        );
        return count != null && count > 0;
    }

    /**
     * Lists completed run summaries for one owned dataset. The ownership join
     * remains in this query as defence in depth, even though the service checks
     * dataset ownership before calling it.
     *
     * Newest runs are returned first. Only completed runs with a score are
     * included because they are the runs that can contribute to a score trend.
     */
    public List<RunHistoryItem> findCompletedRunsForDatasetAndUser(Long datasetId, Long userId) {
        if (!isPositive(datasetId) || !isPositive(userId)) {
            throw new IllegalArgumentException("Invalid dataset history request.");
        }

        return jdbcTemplate.query("""
                SELECT r.id, r.started_at, r.quality_score
                FROM runs r
                INNER JOIN datasets d ON d.id = r.dataset_id
                WHERE r.dataset_id = ?
                  AND d.user_id = ?
                  AND r.status = 'COMPLETED'
                  AND r.started_at IS NOT NULL
                  AND r.quality_score IS NOT NULL
                ORDER BY r.started_at DESC, r.id DESC
                """,
                (rs, rowNumber) -> {
                    Timestamp startedAt = rs.getTimestamp("started_at");
                    BigDecimal score = rs.getBigDecimal("quality_score");
                    return new RunHistoryItem(
                            rs.getLong("id"),
                            startedAt == null ? null : startedAt.toInstant(),
                            score
                    );
                },
                datasetId,
                userId
        );
    }

    /**
     * Returns the status only for a run whose dataset belongs to this user.
     * An empty result deliberately covers both missing and non-owned runs.
     */
    public Optional<RunStatus> findRunStatusForUser(Long runId, Long userId) {
        if (!isPositive(runId) || !isPositive(userId)) {
            return Optional.empty();
        }

        List<RunStatus> statuses = jdbcTemplate.query("""
                SELECT r.status
                FROM runs r
                INNER JOIN datasets d ON d.id = r.dataset_id
                WHERE r.id = ? AND d.user_id = ?
                """,
                (rs, rowNumber) -> RunStatus.valueOf(rs.getString("status")),
                runId,
                userId
        );
        return statuses.stream().findFirst();
    }

    /**
     * Loads a completed report and its per-rule counts. The query does not
     * filter on rules.is_active: archived rules must remain visible in old
     * reports. The ownership join is repeated for both the header and the
     * child results so neither query can return another user's data.
     */
    public Optional<CompletedRunResponse> findCompletedRunForUser(Long runId, Long userId) {
        if (!isPositive(runId) || !isPositive(userId)) {
            return Optional.empty();
        }

        List<CompletedRunResponse> summaries = jdbcTemplate.query("""
                SELECT r.id AS run_id, r.dataset_id, r.started_at, r.completed_at,
                       r.status, r.quality_score, r.total_rows, r.passed_rows, r.failed_rows
                FROM runs r
                INNER JOIN datasets d ON d.id = r.dataset_id
                WHERE r.id = ?
                  AND d.user_id = ?
                  AND r.status = 'COMPLETED'
                """,
                (rs, rowNumber) -> {
                    Timestamp startedAt = rs.getTimestamp("started_at");
                    Timestamp completedAt = rs.getTimestamp("completed_at");
                    return new CompletedRunResponse(
                            rs.getLong("run_id"),
                            rs.getLong("dataset_id"),
                            startedAt == null ? null : startedAt.toInstant(),
                            completedAt == null ? null : completedAt.toInstant(),
                            RunStatus.valueOf(rs.getString("status")),
                            rs.getBigDecimal("quality_score"),
                            rs.getLong("total_rows"),
                            rs.getLong("passed_rows"),
                            rs.getLong("failed_rows"),
                            List.of()
                    );
                },
                runId,
                userId
        );

        if (summaries.isEmpty()) {
            return Optional.empty();
        }

        CompletedRunResponse summary = summaries.get(0);
        List<RuleResultSummary> ruleResults = jdbcTemplate.query("""
                SELECT rr.rule_id,
                       COALESCE(r.rule_type, 'UNKNOWN') AS rule_type,
                       COALESCE(dc.column_name, 'Unknown column') AS column_name,
                       rr.passed_count,
                       rr.failed_count
                FROM rule_results rr
                INNER JOIN runs run_record ON run_record.id = rr.run_id
                INNER JOIN datasets d ON d.id = run_record.dataset_id
                LEFT JOIN rules r
                    ON r.id = rr.rule_id AND r.dataset_id = run_record.dataset_id
                LEFT JOIN dataset_columns dc ON dc.id = r.dataset_column_id
                WHERE rr.run_id = ?
                  AND d.user_id = ?
                  AND run_record.status = 'COMPLETED'
                ORDER BY rr.id ASC
                """,
                (rs, rowNumber) -> new RuleResultSummary(
                        rs.getLong("rule_id"),
                        rs.getString("rule_type"),
                        rs.getString("column_name"),
                        rs.getLong("passed_count"),
                        rs.getLong("failed_count")
                ),
                runId,
                userId
        );

        return Optional.of(new CompletedRunResponse(
                summary.runId(),
                summary.datasetId(),
                summary.startedAt(),
                summary.completedAt(),
                summary.status(),
                summary.score(),
                summary.totalRows(),
                summary.passedRows(),
                summary.failedRows(),
                ruleResults
        ));
    }

    /** Confirms a run is still RUNNING and belongs to the authenticated user. */
    public boolean runIsOwnedAndRunning(Long runId, Long userId) {
        if (!isPositive(runId) || !isPositive(userId)) {
            return false;
        }
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM runs r
                INNER JOIN datasets d ON d.id = r.dataset_id
                WHERE r.id = ? AND d.user_id = ? AND r.status = 'RUNNING'
                """, Integer.class, runId, userId);
        return count != null && count == 1;
    }

    /** Confirms a completed run belongs to the current user. */
    public boolean runIsOwnedAndCompleted(Long runId, Long userId) {
        if (!isPositive(runId) || !isPositive(userId)) {
            return false;
        }
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM runs r
                INNER JOIN datasets d ON d.id = r.dataset_id
                WHERE r.id = ? AND d.user_id = ? AND r.status = 'COMPLETED'
                """, Integer.class, runId, userId);
        return count != null && count == 1;
    }

    /** Counts failed row/rule entries, not distinct rejected source rows. */
    public long countRejectedEntriesForUser(Long runId, Long userId) {
        if (!isPositive(runId) || !isPositive(userId)) {
            return 0;
        }
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM rejected_rows rr
                INNER JOIN runs r ON r.id = rr.run_id
                INNER JOIN datasets d ON d.id = r.dataset_id
                INNER JOIN rejected_row_details rd ON rd.rejected_row_id = rr.id
                WHERE r.id = ? AND d.user_id = ? AND r.status = 'COMPLETED'
                """, Long.class, runId, userId);
        return count == null ? 0 : count;
    }

    /**
     * Reads only the requested page. Every value is selected from a failed
     * rule-detail record and is treated as untrusted text by the frontend.
     */
    public List<RejectedEntry> findRejectedEntriesForUser(
            Long runId, Long userId, int pageSize, long offset) {
        if (!isPositive(runId) || !isPositive(userId) || pageSize <= 0 || offset < 0) {
            throw new IllegalArgumentException("Invalid rejected-row page request.");
        }

        return jdbcTemplate.query("""
                SELECT rr.row_num, rd.rule_id, rd.column_name,
                       rd.rejected_value, rd.reason
                FROM rejected_rows rr
                INNER JOIN runs r ON r.id = rr.run_id
                INNER JOIN datasets d ON d.id = r.dataset_id
                INNER JOIN rejected_row_details rd ON rd.rejected_row_id = rr.id
                WHERE r.id = ? AND d.user_id = ? AND r.status = 'COMPLETED'
                ORDER BY rr.row_num ASC, rd.id ASC
                LIMIT ? OFFSET ?
                """,
                (rs, rowNumber) -> new RejectedEntry(
                        rs.getLong("row_num"),
                        rs.getLong("rule_id"),
                        rs.getString("column_name"),
                        rs.getString("rejected_value"),
                        rs.getString("reason")
                ),
                runId,
                userId,
                pageSize,
                offset
        );
    }

    /**
     * Saves a RUNNING run after the service has checked ownership, active rules
     * and the raw row count. The generated table name is not used in this SQL.
     */
    public RunStartResponse createRunningRun(Long datasetId, long totalRows, int activeRuleCount) {
        if (!isPositive(datasetId) || totalRows <= 0 || activeRuleCount <= 0) {
            throw new IllegalArgumentException("A run requires a dataset, data rows and active rules.");
        }
        if (totalRows > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("The dataset is too large to create a validation run.");
        }

        String sql = """
                INSERT INTO runs (dataset_id, status, total_rows, passed_rows, failed_rows)
                VALUES (?, 'RUNNING', ?, 0, 0)
                """;

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    sql,
                    Statement.RETURN_GENERATED_KEYS
            );
            statement.setLong(1, datasetId);
            statement.setInt(2, (int) totalRows);
            return statement;
        }, keyHolder);

        Number generatedKey = keyHolder.getKey();
        if (generatedKey == null) {
            throw new IllegalStateException("The database did not return an ID for the new run.");
        }

        Long runId = generatedKey.longValue();
        Timestamp startedAt = jdbcTemplate.queryForObject(
                "SELECT started_at FROM runs WHERE id = ? AND dataset_id = ?",
                Timestamp.class,
                runId,
                datasetId
        );

        if (startedAt == null) {
            throw new IllegalStateException("The database did not return the run start time.");
        }

        return new RunStartResponse(
                runId,
                datasetId,
                startedAt.toInstant(),
                RunStatus.RUNNING,
                totalRows,
                activeRuleCount
        );
    }

    /**
     * Moves an owned RUNNING run to COMPLETED. Terminal runs cannot be changed
     * again. Result rows are written by the later execution chunk.
     */
    public boolean completeRunForUser(
            Long runId,
            Long userId,
            long totalRows,
            long passedRows,
            long failedRows,
            BigDecimal qualityScore) {

        if (!isPositive(runId) || !isPositive(userId)) {
            return false;
        }

        int changed = jdbcTemplate.update("""
                UPDATE runs r
                INNER JOIN datasets d ON d.id = r.dataset_id
                SET r.status = 'COMPLETED',
                    r.completed_at = CURRENT_TIMESTAMP,
                    r.total_rows = ?,
                    r.passed_rows = ?,
                    r.failed_rows = ?,
                    r.quality_score = ?
                WHERE r.id = ?
                  AND d.user_id = ?
                  AND r.status = 'RUNNING'
                """,
                totalRows,
                passedRows,
                failedRows,
                qualityScore,
                runId,
                userId
        );
        return changed == 1;
    }

    /** Inserts one result row for every rule evaluated in this run. */
    public void insertRuleResults(Long runId, List<RuleResultSummary> ruleResults) {
        if (!isPositive(runId) || ruleResults == null || ruleResults.isEmpty()) {
            throw new IllegalArgumentException("A completed run must include rule results.");
        }

        String sql = """
                INSERT INTO rule_results
                    (run_id, rule_id, passed_count, failed_count, status, failure_message)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        List<Object[]> batch = new ArrayList<>(ruleResults.size());
        for (RuleResultSummary result : ruleResults) {
            if (result.ruleId() == null || result.ruleId() <= 0
                    || result.passed() < 0 || result.failed() < 0) {
                throw new IllegalArgumentException("A rule result contains invalid counts.");
            }
            boolean failed = result.failed() > 0;
            batch.add(new Object[]{
                    runId,
                    result.ruleId(),
                    result.passed(),
                    result.failed(),
                    failed ? "FAILED" : "PASSED",
                    failed ? "One or more rows failed this rule." : null
            });
        }
        jdbcTemplate.batchUpdate(sql, batch);
    }

    /**
     * Saves each rejected source row once, then stores its rule-specific
     * failures. Parent IDs are fetched in one query per 1,000-row batch rather
     * than issuing one SELECT for every rejected row.
     */
    public void insertRejectedRows(Long runId, Long datasetId, List<RejectedRowDraft> rejectedRows) {
        if (!isPositive(runId) || !isPositive(datasetId) || rejectedRows == null || rejectedRows.isEmpty()) {
            return;
        }

        final int batchSize = 1_000;
        String parentSql = """
                INSERT INTO rejected_rows
                    (run_id, dataset_id, row_num, row_data, rejection_reason)
                VALUES (?, ?, ?, ?, ?)
                """;

        for (int start = 0; start < rejectedRows.size(); start += batchSize) {
            int end = Math.min(start + batchSize, rejectedRows.size());
            List<RejectedRowDraft> parentBatch = rejectedRows.subList(start, end);
            List<Object[]> parentArguments = new ArrayList<>(parentBatch.size());
            for (RejectedRowDraft row : parentBatch) {
                parentArguments.add(new Object[]{
                        runId,
                        datasetId,
                        row.rowNumber(),
                        row.rowDataJson(),
                        row.rejectionReason()
                });
            }
            jdbcTemplate.batchUpdate(parentSql, parentArguments);

            String placeholders = String.join(",", java.util.Collections.nCopies(parentBatch.size(), "?"));
            String lookupSql = "SELECT id, row_num FROM rejected_rows WHERE run_id = ? AND row_num IN ("
                    + placeholders + ")";
            Object[] lookupArguments = new Object[parentBatch.size() + 1];
            lookupArguments[0] = runId;
            for (int i = 0; i < parentBatch.size(); i++) {
                lookupArguments[i + 1] = parentBatch.get(i).rowNumber();
            }

            Map<Long, Long> parentIdsByRowNumber = new HashMap<>();
            jdbcTemplate.query(lookupSql, (RowCallbackHandler) rs -> {
                parentIdsByRowNumber.put(rs.getLong("row_num"), rs.getLong("id"));
            }, lookupArguments);

            List<Object[]> detailArguments = new ArrayList<>();
            for (RejectedRowDraft row : parentBatch) {
                Long rejectedRowId = parentIdsByRowNumber.get(row.rowNumber());
                if (rejectedRowId == null) {
                    throw new IllegalStateException("A rejected row could not be linked to its stored record.");
                }
                for (RuleFailureDetail detail : row.details()) {
                    detailArguments.add(new Object[]{
                            rejectedRowId,
                            detail.ruleId(),
                            detail.ruleType().name(),
                            detail.columnName(),
                            detail.columnIndex(),
                            detail.rejectedValue(),
                            detail.reason()
                    });
                }
            }

            String detailSql = """
                    INSERT INTO rejected_row_details
                        (rejected_row_id, rule_id, rule_type, column_name,
                         column_index, rejected_value, reason)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """;
            for (int detailStart = 0; detailStart < detailArguments.size(); detailStart += batchSize) {
                int detailEnd = Math.min(detailStart + batchSize, detailArguments.size());
                jdbcTemplate.batchUpdate(detailSql, detailArguments.subList(detailStart, detailEnd));
            }
        }
    }

    /** Returns the completion time after the guarded RUNNING-to-COMPLETED update. */
    public java.time.Instant findCompletedAt(Long runId) {
        Timestamp completedAt = jdbcTemplate.queryForObject(
                "SELECT completed_at FROM runs WHERE id = ? AND status = 'COMPLETED'",
                Timestamp.class,
                runId
        );
        if (completedAt == null) {
            throw new IllegalStateException("The completed run timestamp is unavailable.");
        }
        return completedAt.toInstant();
    }

    /** Moves an owned RUNNING run to FAILED without exposing SQL or CSV data. */
    public boolean failRunForUser(Long runId, Long userId) {
        if (!isPositive(runId) || !isPositive(userId)) {
            return false;
        }

        int changed = jdbcTemplate.update("""
                UPDATE runs r
                INNER JOIN datasets d ON d.id = r.dataset_id
                SET r.status = 'FAILED',
                    r.completed_at = CURRENT_TIMESTAMP,
                    r.passed_rows = 0,
                    r.failed_rows = 0,
                    r.quality_score = NULL
                WHERE r.id = ?
                  AND d.user_id = ?
                  AND r.status = 'RUNNING'
                """,
                runId,
                userId
        );
        return changed == 1;
    }

    private static boolean isPositive(Long value) {
        return value != null && value > 0;
    }
}
