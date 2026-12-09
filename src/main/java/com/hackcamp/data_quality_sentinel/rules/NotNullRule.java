package com.hackcamp.data_quality_sentinel.rules; //location of the file

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import com.hackcamp.data_quality_sentinel.model.ColumnRef;
import com.hackcamp.data_quality_sentinel.model.Failure;

/**
 * This class is responsible to make a row or a value fail if there is a blank
 * or only space, only
 * if it is applied.
 */
public class NotNullRule implements Rule {

    /**
     * This method specifies the type of the rule used.
     * 
     * @returns String "NOT_NULL"
     */
    @Override
    public String getType() {
        return "NOT_NULL";
    }

    /**
     * This method returns the column ref that is not abiding by the rule.
     * 
     * @returns String
     */
    @Override
    public String describe(ColumnRef col) {
        return col.displayName() + " must not be empty";
    }

    @Override
    public List<Failure> check(JdbcTemplate db, String table, ColumnRef col) {
        // Names can't use ? (only values can), so check them against a safe pattern
        // first.
        // c must look like c3, and t must look like ds_5_raw. Anything else is refused.
        String c = SqlNames.column(col.getSafeName());
        String t = SqlNames.table(table);

        // AS v = nickname for the checked column, so we can always read it as "v"
        String sql = "SELECT row_num " + c + " As v FROM " + t +
                " WHERE " + c + " IS NULL OR TRIM( " + c + ") = ''";

        // db.query runs the SQL and calls the arrow part once per row found.
        // rs = the current row (like $row in PHP), i = its position (not used here).
        // Each bad row becomes one Failure.
        return db.query(sql, (rs, i) -> new Failure(
                rs.getInt("row_num"),
                rs.getString("v"),
                col.displayName() + " is empty"));
    }

}
