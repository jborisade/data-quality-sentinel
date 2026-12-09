package com.hackcamp.data_quality_sentinel.repository;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.hackcamp.data_quality_sentinel.model.ActiveRuleSnapshot;
import com.hackcamp.data_quality_sentinel.model.QualityRule;
import com.hackcamp.data_quality_sentinel.model.RuleType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Database operations for saved quality-rule definitions. */
@Repository
public class QualityRuleRepository {

    private final JdbcTemplate jdbcTemplate;
    private final JsonMapper jsonMapper;

    public QualityRuleRepository(JdbcTemplate jdbcTemplate, JsonMapper jsonMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.jsonMapper = jsonMapper;
    }

    /**
     * Checks ownership without revealing whether a dataset exists for another
     * user. The user ID must come from the authenticated server-side session.
     */
    public boolean datasetBelongsToUser(Long datasetId, Long userId) {
        if (datasetId == null || datasetId <= 0 || userId == null || userId <= 0) {
            return false;
        }

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM datasets WHERE id = ? AND user_id = ?",
                Integer.class,
                datasetId,
                userId
        );
        return count != null && count > 0;
    }

    /**
     * Finds a stored column ID by its exact original CSV header. Exact binary
     * comparison avoids a case-insensitive database collation selecting a
     * different header. Duplicate header names are rejected because this API
     * identifies a column by name rather than by its numeric position.
     */
    public Optional<Long> findColumnIdByName(Long datasetId, String columnName) {
        if (datasetId == null || datasetId <= 0 || columnName == null) {
            return Optional.empty();
        }

        List<Long> ids = jdbcTemplate.query(
                "SELECT id FROM dataset_columns " +
                        "WHERE dataset_id = ? AND BINARY column_name = BINARY ? " +
                        "ORDER BY column_index LIMIT 2",
                (rs, rowNum) -> rs.getLong("id"),
                datasetId,
                columnName
        );

        if (ids.size() > 1) {
            throw new IllegalArgumentException(
                    "This dataset contains duplicate column names. Rename the duplicate CSV headers and upload it again."
            );
        }

        return ids.stream().findFirst();
    }

    /** Archives a rule only when its parent dataset belongs to the supplied user. */
    public boolean deleteRuleForUser(Long ruleId, Long userId) {
        if (ruleId == null || ruleId <= 0 || userId == null || userId <= 0) {
            return false;
        }
        int changed = jdbcTemplate.update("""
                UPDATE rules r
                INNER JOIN datasets d ON d.id = r.dataset_id
                SET r.is_active = FALSE
                WHERE r.id = ? AND d.user_id = ? AND r.is_active = TRUE
                """, ruleId, userId);
        return changed == 1;
    }

    /** Stores a rule definition in the existing rules table. */
    public Long insertRule(
            Long datasetId,
            Long datasetColumnId,
            RuleType type,
            String columnName,
            Map<String, Object> parameters) {

        String configJson = writeConfig(parameters);
        String ruleName = buildRuleName(type, columnName);

        String sql = """
                INSERT INTO rules
                    (dataset_id, dataset_column_id, rule_name, rule_type, rule_config, description)
                VALUES (?, ?, ?, ?, ?, NULL)
                """;

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    sql,
                    Statement.RETURN_GENERATED_KEYS
            );
            statement.setLong(1, datasetId);
            statement.setLong(2, datasetColumnId);
            statement.setString(3, ruleName);
            statement.setString(4, type.name());
            statement.setString(5, configJson);
            return statement;
        }, keyHolder);

        Number generatedKey = keyHolder.getKey();
        if (generatedKey == null) {
            throw new IllegalStateException("The database did not return an ID for the new rule.");
        }
        return generatedKey.longValue();
    }

    /** Returns saved active rules only when their dataset is owned by the user. */
    public List<QualityRule> findRulesByDatasetAndUser(Long datasetId, Long userId) {
        return findActiveRuleSnapshotsByDatasetAndUser(datasetId, userId).stream()
                .map(rule -> new QualityRule(rule.ruleId(), rule.type(), rule.columnName(), rule.params()))
                .toList();
    }

    /**
     * Loads the full active-rule definition needed by the validation executor.
     * The numeric column position comes from stored dataset metadata, never
     * from a CSV header being inserted into SQL.
     */
    public List<ActiveRuleSnapshot> findActiveRuleSnapshotsByDatasetAndUser(
            Long datasetId,
            Long userId) {
        String sql = """
                SELECT r.id, r.rule_type, r.rule_config,
                       dc.column_name, dc.column_index
                FROM rules r
                INNER JOIN datasets d ON d.id = r.dataset_id
                INNER JOIN dataset_columns dc ON dc.id = r.dataset_column_id
                WHERE r.dataset_id = ?
                  AND d.user_id = ?
                  AND r.is_active = TRUE
                ORDER BY r.created_at ASC, r.id ASC
                """;

        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            RuleType type = parseRuleType(rs.getString("rule_type"));
            Map<String, Object> parameters = readConfig(rs.getString("rule_config"), type);

            return new ActiveRuleSnapshot(
                    rs.getLong("id"),
                    type,
                    rs.getString("column_name"),
                    rs.getInt("column_index"),
                    parameters
            );
        }, datasetId, userId);
    }

    private String writeConfig(Map<String, Object> parameters) {
        try {
            return jsonMapper.writeValueAsString(parameters == null ? Map.of() : parameters);
        } catch (JacksonException exception) {
            throw new IllegalStateException("Unable to save the quality-rule parameters.", exception);
        }
    }

    /**
     * Reads only the known parameter keys for a stored rule. This keeps the
     * API response aligned with the fixed rule contract, even if old/corrupt
     * JSON contains unrelated properties.
     */
    private Map<String, Object> readConfig(String json, RuleType type) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }

        try {
            JsonNode root = jsonMapper.readTree(json);
            if (root == null || !root.isObject()) {
                throw new IllegalStateException("A stored rule has invalid JSON parameters.");
            }

            Map<String, Object> values = new LinkedHashMap<>();
            switch (type) {
                case NOT_NULL, UNIQUE -> {
                    // These rules intentionally have no parameters.
                }
                case RANGE -> {
                    putDecimalIfPresent(root, values, "min");
                    putDecimalIfPresent(root, values, "max");
                }
                case DATE_RANGE -> {
                    putTextIfPresent(root, values, "minDate");
                    putTextIfPresent(root, values, "maxDate");
                }
                case FORMAT -> putTextIfPresent(root, values, "format");
                case FOREIGN_KEY -> {
                    putLongIfPresent(root, values, "refDatasetId");
                    putTextIfPresent(root, values, "refColumn");
                }
                // The newer rules: without these lines their settings were saved but never read back
                case DATA_TYPE -> putTextIfPresent(root, values, "dataType");
                case LENGTH -> {
                    putLongIfPresent(root, values, "minLength");
                    putLongIfPresent(root, values, "maxLength");
                }
                case PATTERN -> {
                    putTextIfPresent(root, values, "pattern");
                    putTextIfPresent(root, values, "regex");
                }
                case ALLOWED_VALUES -> putTextListIfPresent(root, values, "values");
                case DATE -> {
                    putTextIfPresent(root, values, "format");
                    putBooleanIfPresent(root, values, "notInFuture");
                }
                case CROSS_COLUMN -> {
                    putTextIfPresent(root, values, "otherColumn");
                    putTextIfPresent(root, values, "operator");
                }
            }
            return Map.copyOf(values);
        } catch (JacksonException exception) {
            throw new IllegalStateException("A stored rule contains invalid JSON parameters.", exception);
        }
    }

    private static void putDecimalIfPresent(
            JsonNode root,
            Map<String, Object> values,
            String key) {
        JsonNode value = root.get(key);
        if (value != null && value.isNumber()) {
            values.put(key, value.decimalValue());
        }
    }

    private static void putLongIfPresent(
            JsonNode root,
            Map<String, Object> values,
            String key) {
        JsonNode value = root.get(key);
        if (value != null && value.isIntegralNumber() && value.canConvertToLong()) {
            values.put(key, value.longValue());
        }
    }

    private static void putBooleanIfPresent(
            JsonNode root,
            Map<String, Object> values,
            String key) {
        JsonNode value = root.get(key);
        if (value != null && value.isBoolean()) {
            values.put(key, value.booleanValue());
        }
    }

    /** Reads a list of text only; any non-text item makes the whole list unreadable (and the rule is refused later). */
    private static void putTextListIfPresent(
            JsonNode root,
            Map<String, Object> values,
            String key) {
        JsonNode value = root.get(key);
        if (value == null || !value.isArray()) {
            return;
        }
        List<String> items = new java.util.ArrayList<>();
        for (JsonNode item : value) {
            if (!item.isTextual()) {
                return;
            }
            items.add(item.textValue());
        }
        values.put(key, List.copyOf(items));
    }

    private static void putTextIfPresent(
            JsonNode root,
            Map<String, Object> values,
            String key) {
        JsonNode value = root.get(key);
        if (value != null && value.isTextual()) {
            values.put(key, value.textValue());
        }
    }

    private static RuleType parseRuleType(String value) {
        try {
            return RuleType.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new IllegalStateException("A stored rule has an unsupported rule type.", exception);
        }
    }

    private static String buildRuleName(RuleType type, String columnName) {
        String fullName = type.getDisplayName() + " - " + columnName;
        // rules.rule_name is VARCHAR(100); keep the value inside that limit.
        return fullName.length() <= 100 ? fullName : fullName.substring(0, 100);
    }
}
