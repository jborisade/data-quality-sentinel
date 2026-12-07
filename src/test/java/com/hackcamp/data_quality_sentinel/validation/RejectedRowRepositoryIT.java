package com.hackcamp.data_quality_sentinel.validation;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class RejectedRowRepositoryIT {

    @Test
    void testDatabaseStorage() {

        DriverManagerDataSource dataSource =
                new DriverManagerDataSource();

        dataSource.setDriverClassName(
                "com.mysql.cj.jdbc.Driver");

        dataSource.setUrl(
                "jdbc:mysql://localhost:3306/data_quality_sentinel");

        dataSource.setUsername("root");
        dataSource.setPassword(
                System.getenv().getOrDefault("DQ_TEST_DB_PASSWORD", ""));

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);

        RejectedRowRepository repository =
                new RejectedRowRepository(jdbc);

        TransactionTemplate transaction =
                new TransactionTemplate(
                        new DataSourceTransactionManager(dataSource));

        Long rolledBackRunId = transaction.execute(status -> {

            jdbc.update("""
                    INSERT INTO users (email, password_hash)
                    VALUES (CONCAT(UUID(), '@example.test'),
                            'TEST_ACCOUNT_DISABLED')
                    """);

            long userId = jdbc.queryForObject(
                    "SELECT LAST_INSERT_ID()", Long.class);

            jdbc.update("""
                    INSERT INTO datasets
                    (user_id, filename, file_hash,
                     row_count, column_count)
                    VALUES (?, 'integration_test.csv',
                            SHA2(UUID(), 256), 5, 3)
                    """, userId);

            long datasetId = jdbc.queryForObject(
                    "SELECT LAST_INSERT_ID()", Long.class);

            jdbc.update("""
                    INSERT INTO runs (dataset_id, total_rows)
                    VALUES (?, 5)
                    """, datasetId);

            long runId = jdbc.queryForObject(
                    "SELECT LAST_INSERT_ID()", Long.class);

            List<RejectedRow> rejected = List.of(
                    new RejectedRow(
                            2, 1L, "email", null,
                            "Missing email"),

                    new RejectedRow(
                            2, 2L, "customer_id", "101",
                            "Duplicate customer ID"),

                    new RejectedRow(
                            4, null, "Entire row", null,
                            "Incorrect column count")
            );

            Map<Integer, List<String>> originalRows = Map.of(
                    2, List.of("101", "John", ""),
                    4, List.of("103", "David")
            );

            repository.saveAll(
                    runId, datasetId, rejected, originalRows);

            List<RejectedRow> saved =
                    repository.findByRunId(runId);

            assertEquals(rejected, saved);

            RejectedRowService service =
                    new RejectedRowService();

            assertEquals(2L, service.countRejectedRows(saved));

            String originalName = jdbc.queryForObject("""
                    SELECT JSON_UNQUOTE(
                        JSON_EXTRACT(row_data, '$[1]'))
                    FROM rejected_rows
                    WHERE run_id = ? AND rule_id = 1
                    """, String.class, runId);

            assertEquals("John", originalName);

            // Create another run to test separation
            jdbc.update("""
                    INSERT INTO runs (dataset_id, total_rows)
                    VALUES (?, 5)
                    """, datasetId);

            long secondRunId = jdbc.queryForObject(
                    "SELECT LAST_INSERT_ID()", Long.class);

            assertTrue(
                    repository.findByRunId(secondRunId).isEmpty());

            assertEquals(3,
                    repository.findByRunId(runId).size());

            // Remove temporary test records
            status.setRollbackOnly();

            return runId;
        });

        assertNotNull(rolledBackRunId);

        assertTrue(
                repository.findByRunId(rolledBackRunId).isEmpty());
    }
}
