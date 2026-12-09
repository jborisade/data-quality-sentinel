package com.hackcamp.data_quality_sentinel.service; //location of the class file in the service folder.

import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import com.hackcamp.data_quality_sentinel.model.RuleResult;
import com.hackcamp.data_quality_sentinel.model.RunResult;
import com.hackcamp.data_quality_sentinel.repository.RuleRepository;
import com.hackcamp.data_quality_sentinel.rules.RuleFactory;
import com.hackcamp.data_quality_sentinel.model.Failure;
import com.hackcamp.data_quality_sentinel.model.ColumnRef;
import com.hackcamp.data_quality_sentinel.model.RuleDefinition;
import com.hackcamp.data_quality_sentinel.rules.Rule;


/**
 * This class will run every rule of a dataset and count how many rows passed
 * and failed
 * (e.g., 4 rows, 2 failed, score 50%).
 */
@Service
public class RuleEngine {

    private final JdbcTemplate db;
    private final RuleRepository repo;
    private final RuleFactory factory;

    // Spring gives us these automatically (dependency injection)
    public RuleEngine(JdbcTemplate db, RuleRepository repo, RuleFactory factory) {
        this.db = db;
        this.repo = repo;
        this.factory = factory;
    }

    public RunResult run(Long datasetId) {
        String table = "ds_" + datasetId + "_raw"; // datasetId is a number, so this name is always safe
        Integer total = db.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        int totalRows = (total == null) ? 0 : total;

        List<RuleResult> ruleResults = new ArrayList<>();
        List<Failure> allFailures = new ArrayList<>();

        // runs each rule the user saved for this dataset, one after the other
        for (RuleDefinition def : repo.findByDatasetId(datasetId)) {
            ColumnRef col = loadColumn(def.getColumnId());
            Rule rule = factory.create(def); // NotNullRule or UniqueRule
            List<Failure> failures = rule.check(db, table, col);
            ruleResults.add(new RuleResult(rule.describe(col), failures.size()));
            allFailures.addAll(failures);
        }

        // a row that breaks two rules still counts as one failed row
        long failedRows = allFailures.stream().map(Failure::getRowNum).distinct().count();
        return new RunResult(totalRows, totalRows - (int) failedRows, ruleResults, allFailures);
    }

    // finds the column's safe name (e.g., c2) and the user's header (e.g., email)
    private ColumnRef loadColumn(Long columnId) {
        ColumnRef col = db.queryForObject(
                "SELECT column_index, column_name FROM dataset_columns WHERE id = ?",
                (rs, i) -> new ColumnRef("c" + rs.getInt("column_index"), rs.getString("column_name")),
                columnId);
        // safety net: only names like c1, c2 ... can ever go into the SQL
        if (col == null || !col.getSafeName().matches("c\\d+")) {
            throw new IllegalStateException("Unsafe column name");
        }
        return col;
    }
}
