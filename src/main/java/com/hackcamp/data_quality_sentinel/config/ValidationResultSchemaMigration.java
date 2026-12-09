package com.hackcamp.data_quality_sentinel.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Adds the result/detail storage required by the validation executor. */
@Component
public class ValidationResultSchemaMigration implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    public ValidationResultSchemaMigration(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS rejected_row_details (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    rejected_row_id BIGINT NOT NULL,
                    rule_id BIGINT NOT NULL,
                    rule_type VARCHAR(50) NOT NULL,
                    column_name VARCHAR(255) NOT NULL,
                    column_index INT NOT NULL,
                    rejected_value LONGTEXT NULL,
                    reason TEXT NOT NULL,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    CONSTRAINT fk_rejected_detail_parent
                        FOREIGN KEY (rejected_row_id)
                        REFERENCES rejected_rows(id)
                        ON DELETE CASCADE,
                    CONSTRAINT fk_rejected_detail_rule
                        FOREIGN KEY (rule_id)
                        REFERENCES rules(id)
                        ON DELETE CASCADE,
                    UNIQUE KEY uq_rejected_detail_parent_rule (rejected_row_id, rule_id),
                    INDEX idx_rejected_detail_rule (rule_id)
                )
                """);

        ensureUniqueIndex("rule_results", "uq_rule_results_run_rule", "run_id, rule_id");
        ensureUniqueIndex("rejected_rows", "uq_rejected_rows_run_row", "run_id, row_num");
    }

    /** Adds an index only once, and refuses to hide pre-existing duplicate data. */
    private void ensureUniqueIndex(String table, String indexName, String columns) {
        Integer indexCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = ?
                  AND INDEX_NAME = ?
                """, Integer.class, table, indexName);

        if (indexCount != null && indexCount > 0) {
            return;
        }

        String duplicateSql = "SELECT COUNT(*) FROM (SELECT 1 FROM `" + table
                + "` GROUP BY " + columns + " HAVING COUNT(*) > 1) duplicates_found";
        Integer duplicateGroups = jdbcTemplate.queryForObject(duplicateSql, Integer.class);
        if (duplicateGroups != null && duplicateGroups > 0) {
            throw new IllegalStateException(
                    "Duplicate historical validation results prevent a required database index from being created.");
        }

        // table, index and column names are fixed constants supplied by this class.
        jdbcTemplate.execute("ALTER TABLE `" + table + "` ADD UNIQUE INDEX `"
                + indexName + "` (" + columns + ")");
    }
}
