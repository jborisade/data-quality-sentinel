-- ==========================================
-- DATA QUALITY SENTINEL
-- Database schema
-- ==========================================

-- The JDBC connection URL selects the target database.
-- ==========================================
-- 1. USERS TABLE
-- ==========================================

CREATE TABLE IF NOT EXISTS users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    last_login_at TIMESTAMP NULL
);
-- ==========================================
-- 2. DATASETS TABLE
-- ==========================================

CREATE TABLE IF NOT EXISTS datasets (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    filename VARCHAR(255) NOT NULL,
    file_hash CHAR(64) NOT NULL,
    row_count INT DEFAULT 0,
    column_count INT DEFAULT 0,
    status VARCHAR(30) DEFAULT 'UPLOADED',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_datasets_user
        FOREIGN KEY (user_id)
        REFERENCES users(id)
        ON DELETE CASCADE
);
-- ==========================================
-- 3. DATASET COLUMNS TABLE
-- ==========================================

CREATE TABLE IF NOT EXISTS dataset_columns (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    dataset_id BIGINT NOT NULL,
    column_name VARCHAR(255) NOT NULL,
    column_index INT NOT NULL,
    data_type VARCHAR(50),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_dataset_columns_dataset
        FOREIGN KEY (dataset_id)
        REFERENCES datasets(id)
        ON DELETE CASCADE,

    UNIQUE (dataset_id, column_index)
);
-- ==========================================
-- 4. COLUMN PROFILES TABLE
-- ==========================================

CREATE TABLE IF NOT EXISTS column_profiles (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    dataset_column_id BIGINT NOT NULL,
    total_count BIGINT DEFAULT 0,
    null_count BIGINT DEFAULT 0,
    distinct_count BIGINT DEFAULT 0,
    min_value VARCHAR(255),
    max_value VARCHAR(255),
    mean_value DECIMAL(20, 6),
    profiled_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_column_profiles_column
        FOREIGN KEY (dataset_column_id)
        REFERENCES dataset_columns(id)
        ON DELETE CASCADE
);
-- ==========================================
-- 5. RULES TABLE
-- ==========================================

CREATE TABLE IF NOT EXISTS rules (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    dataset_id BIGINT NOT NULL,
    dataset_column_id BIGINT,
    rule_name VARCHAR(100) NOT NULL,
    rule_type VARCHAR(50) NOT NULL,
    rule_config JSON,
    description TEXT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_rules_dataset
        FOREIGN KEY (dataset_id)
        REFERENCES datasets(id)
        ON DELETE CASCADE,

    CONSTRAINT fk_rules_column
        FOREIGN KEY (dataset_column_id)
        REFERENCES dataset_columns(id)
        ON DELETE CASCADE
);
-- ==========================================
-- 6. RUNS TABLE
-- ==========================================

CREATE TABLE IF NOT EXISTS runs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    dataset_id BIGINT NOT NULL,
    started_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP NULL,
    status VARCHAR(30) DEFAULT 'RUNNING',
    total_rows INT DEFAULT 0,
    passed_rows INT DEFAULT 0,
    failed_rows INT DEFAULT 0,
    quality_score DECIMAL(5, 2),

    CONSTRAINT fk_runs_dataset
        FOREIGN KEY (dataset_id)
        REFERENCES datasets(id)
        ON DELETE CASCADE
);
-- ==========================================
-- 7. RULE RESULTS TABLE
-- ==========================================

CREATE TABLE IF NOT EXISTS rule_results (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    run_id BIGINT NOT NULL,
    rule_id BIGINT NOT NULL,
    passed_count BIGINT DEFAULT 0,
    failed_count BIGINT DEFAULT 0,
    status VARCHAR(30) NOT NULL,
    failure_message TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_rule_results_run
        FOREIGN KEY (run_id)
        REFERENCES runs(id)
        ON DELETE CASCADE,

    CONSTRAINT fk_rule_results_rule
        FOREIGN KEY (rule_id)
        REFERENCES rules(id)
        ON DELETE CASCADE,

    CONSTRAINT uq_rule_results_run_rule UNIQUE (run_id, rule_id)
);
-- ==========================================
-- 8. REJECTED ROWS TABLE
-- ==========================================

CREATE TABLE IF NOT EXISTS rejected_rows (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    run_id BIGINT NOT NULL,
    dataset_id BIGINT NOT NULL,
    row_num BIGINT NOT NULL,
    row_data JSON NOT NULL,
    rejection_reason TEXT NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_rejected_rows_run
        FOREIGN KEY (run_id)
        REFERENCES runs(id)
        ON DELETE CASCADE,

    CONSTRAINT fk_rejected_rows_dataset
        FOREIGN KEY (dataset_id)
        REFERENCES datasets(id)
        ON DELETE CASCADE,

    CONSTRAINT uq_rejected_rows_run_row UNIQUE (run_id, row_num)
);
-- ==========================================
-- 9. AUDIT LOG TABLE
-- ==========================================

CREATE TABLE IF NOT EXISTS audit_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT,
    dataset_id BIGINT,
    action VARCHAR(100) NOT NULL,
    details TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_audit_user
        FOREIGN KEY (user_id)
        REFERENCES users(id)
        ON DELETE SET NULL,

    CONSTRAINT fk_audit_dataset
        FOREIGN KEY (dataset_id)
        REFERENCES datasets(id)
        ON DELETE SET NULL
);
-- ==========================================
-- 10. REJECTED ROW DETAILS
-- One record for each failed source-row/rule pair.
-- ==========================================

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

    CONSTRAINT uq_rejected_detail_parent_rule UNIQUE (rejected_row_id, rule_id),
    INDEX idx_rejected_detail_rule (rule_id)
);
