package com.hackcamp.data_quality_sentinel.rules; //location of the class file

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import com.hackcamp.data_quality_sentinel.model.ColumnRef;
import com.hackcamp.data_quality_sentinel.model.Failure;

/**
 * This class is responsible to make a row or a value fail if there is multiple
 * value that are the same, only
 * if the user use it.
 */
public class UniqueRule implements Rule {

    /**
     * This method specifies the type of the rule used.
     * 
     * @returns String "UNIQUE"
     */
    @Override
    public String getType() {
        return "UNIQUE";
    }

    /**
     * This method returns the column ref that is not abiding by the rule.
     * 
     * @returns String
     */
    @Override
    public String describe(ColumnRef col) {
        return col.displayName() + " must be unique";
    }

    @Override
    public List<Failure> check(JdbcTemplate db, String table, ColumnRef col) {
        // Names can't use ? (only values can), so check them against a safe pattern
        // first.
        // c must look like c3, and t must look like ds_5_raw. Anything else is refused.
        String c = SqlNames.column(col.getSafeName());
        String t = SqlNames.table(table);

        String sql = "SELECT row_num, " + c + " AS v FROM " + t
                + " WHERE " + c + " IN (SELECT " + c + " FROM " + t
                + " WHERE " + c + " IS NOT NULL GROUP BY " + c + " HAVING COUNT(*) > 1)";
                
        return db.query(sql, (rs, i) -> new Failure(
                rs.getInt("row_num"),
                rs.getString("v"),
                col.displayName() + " '" + rs.getString("v") + "' appears more than once"));
    }
}