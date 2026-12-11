package com.hackcamp.data_quality_sentinel.repository;

import com.hackcamp.data_quality_sentinel.model.AuditEntry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;

/** This class will save and read audit log lines in the audit_log table (e.g., who uploaded which file). */
@Repository
public class AuditLogRepository {

    private final JdbcTemplate jdbcTemplate;

    public AuditLogRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insert(Long userId, Long datasetId, String action, String details) {
        jdbcTemplate.update(
                "INSERT INTO audit_log (user_id, dataset_id, action, details) VALUES (?, ?, ?, ?)",
                userId, datasetId, action, details);
    }

    /** Only the signed-in user's own lines, newest first. */
    public List<AuditEntry> findRecentForUser(Long userId, int limit) {
        return jdbcTemplate.query("""
                SELECT id, action, dataset_id, details, created_at
                FROM audit_log
                WHERE user_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT ?
                """, (rs, rowNum) -> {
            Timestamp created = rs.getTimestamp("created_at");
            // Read the dataset id as an object so an empty value stays null (not 0)
            Long datasetId = rs.getObject("dataset_id", Long.class);
            return new AuditEntry(
                    rs.getLong("id"),
                    rs.getString("action"),
                    datasetId,
                    rs.getString("details"),
                    created == null ? null : created.toInstant());
        }, userId, limit);
    }

    /** For UK GDPR retention: removes lines older than the given number of days. */
    public int deleteOlderThanDays(int days) {
        return jdbcTemplate.update(
                "DELETE FROM audit_log WHERE created_at < (CURRENT_TIMESTAMP - INTERVAL ? DAY)", days);
    }
}
