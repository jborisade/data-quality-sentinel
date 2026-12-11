package com.hackcamp.data_quality_sentinel.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** This class will create the audit_log table on start-up if the database doesn't have it yet (same shape as schema.sql). */
@Component
public class AuditLogSchemaMigration implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    public AuditLogSchemaMigration(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS audit_log (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    user_id BIGINT,
                    dataset_id BIGINT,
                    action VARCHAR(100) NOT NULL,
                    details TEXT,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    CONSTRAINT fk_audit_user FOREIGN KEY (user_id)
                        REFERENCES users(id) ON DELETE SET NULL,
                    CONSTRAINT fk_audit_dataset FOREIGN KEY (dataset_id)
                        REFERENCES datasets(id) ON DELETE SET NULL
                )
                """);
    }
}
