package com.hackcamp.data_quality_sentinel.model; //location of the class file

/**
 * This class will represent one rule that the user has saved for a dataset
 * (e.g., "the email column must not be empty").
 * It is one row of the rules table in the database.
 * It is a normal class and not a final one, because the repository needs the
 * setters to fill it in.
 */
public class RuleDefinition {
    private Long id; // the id of the rule in the database
    private Long datasetId; // which uploaded file the rule belongs to (dataset_id)
    private Long columnId; // which column the rule checks (dataset_column_id)
    private String name; // the name of the rule, it can't be empty (rule_name)
    private String type; // the type of rule, (e.g., "NOT_NULL" or "UNIQUE")
    private String params; // extra settings in JSON, (e.g., {"min": 0}), only used from iteration 2

    public Long getId() {
        return this.id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getDatasetId() {
        return this.datasetId;
    }

    public void setDatasetId(Long datasetId) {
        this.datasetId = datasetId;
    }

    public Long getColumnId() {
        return this.columnId;
    }

    public void setColumnId(Long columnId) {
        this.columnId = columnId;
    }

    public String getName() {
        return this.name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getType() {
        return this.type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getParams() {
        return this.params;
    }

    public void setParams(String params) {
        this.params = params;
    }
}