package com.hackcamp.data_quality_sentinel.rules; //location of the class file

/**
 * This class will check table and column names before they go into the SQL
 * (e.g., "c3" is allowed, "email; DROP TABLE" is not).
 * Names can't use ? like values can, so this check protects against SQL
 * injection instead.
 */
public final class SqlNames {

    // only allows names like c1, c2, c3 ...
    public static String column(String name) {
        if (name == null || !name.matches("c\\d+")) {
            throw new IllegalArgumentException("Unsafe column name");
        }
        return name;
    }

    // only allows names like ds_5_raw, so a rule can only touch uploaded data
    public static String table(String name) {
        if (name == null || !name.matches("ds_\\d+_raw")) {
            throw new IllegalArgumentException("Unsafe table name");
        }
        return name;
    }
}
