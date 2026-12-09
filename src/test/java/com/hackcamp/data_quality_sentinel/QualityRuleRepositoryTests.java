package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.model.ActiveRuleSnapshot;
import com.hackcamp.data_quality_sentinel.model.RuleType;
import com.hackcamp.data_quality_sentinel.repository.QualityRuleRepository;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QualityRuleRepositoryTests {

    @Test
    void readsDateRangeConfigAsOnlyTheTypedIsoDateParameters() {
        StubJdbcTemplate jdbcTemplate = new StubJdbcTemplate(
                "DATE_RANGE",
                "{\"minDate\":\"2024-01-01\",\"maxDate\":\"2024-12-31\",\"untrusted\":\"ignored\"}",
                "order_date",
                3,
                81L
        );
        QualityRuleRepository repository = new QualityRuleRepository(
                jdbcTemplate, JsonMapper.builder().build());

        List<ActiveRuleSnapshot> snapshots = repository.findActiveRuleSnapshotsByDatasetAndUser(12L, 7L);

        assertEquals(1, snapshots.size());
        assertEquals(RuleType.DATE_RANGE, snapshots.get(0).type());
        assertEquals("order_date", snapshots.get(0).columnName());
        assertEquals(3, snapshots.get(0).columnIndex());
        assertEquals(Map.of("minDate", "2024-01-01", "maxDate", "2024-12-31"), snapshots.get(0).params());
        assertParameterizedOwnershipQuery(jdbcTemplate);
    }

    @Test
    void readsDateFormatAsTheAllowListedFormatParameter() {
        StubJdbcTemplate jdbcTemplate = new StubJdbcTemplate(
                "FORMAT", "{\"format\":\"DATE\"}", "signup_date", 2, 82L);
        QualityRuleRepository repository = new QualityRuleRepository(
                jdbcTemplate, JsonMapper.builder().build());

        List<ActiveRuleSnapshot> snapshots = repository.findActiveRuleSnapshotsByDatasetAndUser(12L, 7L);

        assertEquals(1, snapshots.size());
        assertEquals(RuleType.FORMAT, snapshots.get(0).type());
        assertEquals(Map.of("format", "DATE"), snapshots.get(0).params());
        assertParameterizedOwnershipQuery(jdbcTemplate);
    }

    private static void assertParameterizedOwnershipQuery(StubJdbcTemplate jdbcTemplate) {
        assertTrue(jdbcTemplate.lastSql.contains("r.dataset_id = ?"));
        assertTrue(jdbcTemplate.lastSql.contains("d.user_id = ?"));
        assertEquals(List.of(12L, 7L), jdbcTemplate.lastArguments);
    }

    /** Returns one deterministic row without requiring Mockito or a database. */
    private static final class StubJdbcTemplate extends JdbcTemplate {
        private final String ruleType;
        private final String ruleConfig;
        private final String columnName;
        private final int columnIndex;
        private final long ruleId;
        private String lastSql;
        private List<Object> lastArguments = List.of();

        private StubJdbcTemplate(
                String ruleType,
                String ruleConfig,
                String columnName,
                int columnIndex,
                long ruleId) {
            this.ruleType = ruleType;
            this.ruleConfig = ruleConfig;
            this.columnName = columnName;
            this.columnIndex = columnIndex;
            this.ruleId = ruleId;
        }

        @Override
        public <T> List<T> query(String sql, RowMapper<T> rowMapper, Object... args) {
            lastSql = sql;
            lastArguments = List.of(args);

            InvocationHandler handler = (proxy, method, methodArgs) -> switch (method.getName()) {
                case "getLong" -> ruleId;
                case "getInt" -> columnIndex;
                case "getString" -> switch ((String) methodArgs[0]) {
                    case "rule_type" -> ruleType;
                    case "rule_config" -> ruleConfig;
                    case "column_name" -> columnName;
                    default -> throw new UnsupportedOperationException("Unexpected result column.");
                };
                default -> throw new UnsupportedOperationException("Unexpected ResultSet method.");
            };
            ResultSet resultSet = (ResultSet) Proxy.newProxyInstance(
                    ResultSet.class.getClassLoader(),
                    new Class<?>[]{ResultSet.class},
                    handler
            );

            try {
                return List.of(rowMapper.mapRow(resultSet, 0));
            } catch (java.sql.SQLException exception) {
                throw new IllegalStateException("Unable to map the stubbed rule row.", exception);
            }
        }
    }
}
