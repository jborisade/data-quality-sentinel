
-- Extend rejected rows to support quality rule failures.
-- Run once on an existing database without these columns.

ALTER TABLE rejected_rows
    ADD COLUMN rule_id BIGINT NULL AFTER row_num,
    ADD COLUMN column_name VARCHAR(255) NULL AFTER rule_id,
    ADD COLUMN bad_value TEXT NULL AFTER column_name;
