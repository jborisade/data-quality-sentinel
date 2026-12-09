package com.hackcamp.data_quality_sentinel.repository; //location of thr class file.

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import com.hackcamp.data_quality_sentinel.model.RuleDefinition;

/**
 * This class will save, find and delete the rules inside of the rules table.
 * It is the only class that writes SQL for the rules table.
 * 
 * @Repository tells Spring to create this class for us and give it the
 *             JdbcTemplate.
 */
@Repository
public class RuleRepository {
    private final JdbcTemplate db; // the connection to the database, given to us by Spring

    public RuleRepository(JdbcTemplate db) {
        this.db = db;
    }

    /*
     * The mapper turns one row of the rules table (SQL) into one RuleDefinition
     * object (Java).
     * rs is the current row, like $row in PHP, and i is its position (not used
     * here).
     */
    private static final RowMapper<RuleDefinition> MAPPER = (rs, i) -> {
        RuleDefinition def = new RuleDefinition();
        def.setId(rs.getLong("id"));
        def.setDatasetId(rs.getLong("dataset_id"));
        def.setColumnId(rs.getLong("dataset_column_id"));
        def.setName(rs.getString("rule_name"));
        def.setType(rs.getString("rule_type"));
        def.setParams(rs.getString("rule_config"));
        return def;
    };

    /*
     * Saves a new rule inside of the rules table.
     * Each ? is filled in order by the values after the SQL.
     */
    public void save(RuleDefinition def) {
        // Protects against SQL injection because it is a prepared statement
        db.update(
                "INSERT INTO rules (dataset_id, dataset_column_id, rule_name, rule_type, rule_config) VALUES (?, ?, ?, ?, ?)",
                def.getDatasetId(), def.getColumnId(), def.getName(), def.getType(), def.getParams());
    }

    /*
     * Gives back all the rules of one dataset, (e.g., every rule saved for dataset
     * 5).
     */
    public List<RuleDefinition> findByDatasetId(Long datasetId) {
        // Protects against SQL injection because it is a prepared statement
        return db.query("SELECT * FROM rules WHERE dataset_id = ?", MAPPER, datasetId);
    }

    /*
     * Deletes a rule, but only if it belongs to this dataset.
     * This stops someone from deleting another user's rule by changing the id in
     * the URL.
     */
    public void deleteById(Long datasetId, Long ruleId) {
        db.update("DELETE FROM rules WHERE id = ? AND dataset_id = ?", ruleId, datasetId); // Protects against SQL
                                                                                           // injection because it is a
                                                                                           // prepared statement
    }
}