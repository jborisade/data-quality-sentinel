package com.hackcamp.data_quality_sentinel.model;

/** This enum will list the only actions the audit log can record (e.g., DATASET_UPLOADED). */
public enum AuditAction {
    LOGIN_SUCCESS,
    LOGIN_FAILED,
    ACCOUNT_LOCKED,
    LOGOUT,
    DATASET_UPLOADED,
    RULE_CREATED,
    RULE_ARCHIVED,
    RUN_COMPLETED,
    RUN_FAILED,
    ACCESS_DENIED
}
