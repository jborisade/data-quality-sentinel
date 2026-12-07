package com.hackcamp.data_quality_sentinel.rules; //location of the class file

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import com.hackcamp.data_quality_sentinel.model.Failure;
import com.hackcamp.data_quality_sentinel.model.ColumnRef;

public interface Rule {
    String getType(); // "NOT NULL", "UNIQUE", "RANGE", "MIN", "MAX"...

    String describe(ColumnRef col); // primary key must be unique

    // returns a list of failures, if any || also Jdbc will act as a
    // translator between Java and Sql
    List<Failure> check(JdbcTemplate db, String table, ColumnRef col);
}
