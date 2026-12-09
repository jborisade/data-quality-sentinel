package com.hackcamp.data_quality_sentinel.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Idempotently adds the soft-delete flag to existing databases. Fresh
 * databases already receive the column from schema.sql.
 */
@Component
public class RuleSoftDeleteSchemaMigration implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    public RuleSoftDeleteSchemaMigration(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer columnCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = 'rules'
                  AND COLUMN_NAME = 'is_active'
                """, Integer.class);

        if (columnCount == null || columnCount == 0) {
            jdbcTemplate.execute(
                    "ALTER TABLE rules ADD COLUMN is_active BOOLEAN NOT NULL DEFAULT TRUE"
            );
        }
    }
}
