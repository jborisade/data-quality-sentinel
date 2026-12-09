package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.model.QualityRule;
import com.hackcamp.data_quality_sentinel.model.RuleCreateRequest;
import com.hackcamp.data_quality_sentinel.model.RuleFormat;
import com.hackcamp.data_quality_sentinel.model.RuleParameters;
import com.hackcamp.data_quality_sentinel.model.RuleType;
import com.hackcamp.data_quality_sentinel.model.ValidatedRuleDefinition;
import com.hackcamp.data_quality_sentinel.service.RuleDefinitionValidator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuleDefinitionValidatorTests {

    private final RuleDefinitionValidator validator = new RuleDefinitionValidator();

    @Test
    void acceptsNotNullAndUniqueWithNoParameters() {
        ValidatedRuleDefinition notNull = validator.validate(
                new RuleCreateRequest("NOT_NULL", "email", Map.of()), 10L);
        ValidatedRuleDefinition unique = validator.validate(
                new RuleCreateRequest("UNIQUE", "customer_id", Map.of()), 10L);

        assertEquals(RuleType.NOT_NULL, notNull.type());
        assertEquals(RuleType.UNIQUE, unique.type());
        assertEquals(Map.of(), notNull.params().toConfig());
        assertEquals(Map.of(), unique.params().toConfig());
    }

    @Test
    void acceptsRangeAndKeepsExactDecimalValues() {
        ValidatedRuleDefinition definition = validator.validate(
                new RuleCreateRequest("RANGE", "amount", Map.of(
                        "min", new BigDecimal("-12345678901234567890.125"),
                        "max", new BigDecimal("99999999999999999999.875")
                )), 10L);

        assertEquals(new BigDecimal("-12345678901234567890.125"), definition.params().min());
        assertEquals(new BigDecimal("99999999999999999999.875"), definition.params().max());
        assertEquals(new BigDecimal("-12345678901234567890.125"), definition.params().toConfig().get("min"));
    }

    @Test
    void acceptsEqualRangeBounds() {
        ValidatedRuleDefinition definition = validator.validate(
                new RuleCreateRequest("RANGE", "age", Map.of("min", 18, "max", 18)), 10L);

        assertEquals(0, definition.params().min().compareTo(definition.params().max()));
    }

    @Test
    void rejectsReversedRangeBounds() {
        assertThrows(IllegalArgumentException.class, () -> validator.validate(
                new RuleCreateRequest("RANGE", "age", Map.of("min", 20, "max", 10)), 10L));
    }

    @Test
    void rejectsMissingRangeParameter() {
        assertThrows(IllegalArgumentException.class, () -> validator.validate(
                new RuleCreateRequest("RANGE", "age", Map.of("min", 10)), 10L));
    }

    @Test
    void rejectsNumericStringsAndNonFiniteRangeValues() {
        assertThrows(IllegalArgumentException.class, () -> validator.validate(
                new RuleCreateRequest("RANGE", "age", Map.of("min", "10", "max", 20)), 10L));
        assertThrows(IllegalArgumentException.class, () -> validator.validate(
                new RuleCreateRequest("RANGE", "age", Map.of("min", Double.NaN, "max", 20)), 10L));
        assertThrows(IllegalArgumentException.class, () -> validator.validate(
                new RuleCreateRequest("RANGE", "age", Map.of("min", Double.POSITIVE_INFINITY, "max", 20)), 10L));
    }

    @Test
    void rejectsExtraParametersInsteadOfIgnoringThem() {
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("min", 1);
        parameters.put("max", 5);
        parameters.put("sql", "DROP TABLE datasets");

        assertThrows(IllegalArgumentException.class, () -> validator.validate(
                new RuleCreateRequest("RANGE", "age", parameters), 10L));
    }

    @Test
    void acceptsOnlyEmailFormatAndProducesCanonicalConfig() {
        ValidatedRuleDefinition definition = validator.validate(
                new RuleCreateRequest("FORMAT", "email", Map.of("format", "EMAIL")), 10L);

        assertEquals(RuleFormat.EMAIL, definition.params().format());
        assertEquals(Map.of("format", "EMAIL"), definition.params().toConfig());
    }

    @Test
    void rejectsUnsupportedFormatValues() {
        assertThrows(IllegalArgumentException.class, () -> validator.validate(
                new RuleCreateRequest("FORMAT", "email", Map.of("format", "REGEX")), 10L));
        assertThrows(IllegalArgumentException.class, () -> validator.validate(
                new RuleCreateRequest("FORMAT", "email", Map.of("format", 123)), 10L));
    }

    @Test
    void acceptsForeignKeyToAnotherPositiveDataset() {
        ValidatedRuleDefinition definition = validator.validate(
                new RuleCreateRequest("FOREIGN_KEY", "account_id", Map.of(
                        "refDatasetId", 22,
                        "refColumn", "id"
                )), 10L);

        assertEquals(22L, definition.params().refDatasetId());
        assertEquals("id", definition.params().refColumn());
        assertEquals(22L, definition.params().toConfig().get("refDatasetId"));
        assertEquals("id", definition.params().toConfig().get("refColumn"));
    }

    @Test
    void rejectsForeignKeyToSameDataset() {
        assertThrows(IllegalArgumentException.class, () -> validator.validate(
                new RuleCreateRequest("FOREIGN_KEY", "account_id", Map.of(
                        "refDatasetId", 10,
                        "refColumn", "id"
                )), 10L));
    }

    @Test
    void rejectsInvalidForeignDatasetIdsAndColumns() {
        for (Object badId : new Object[] {0, -1, 2.5, "22", Double.NaN}) {
            assertThrows(IllegalArgumentException.class, () -> validator.validate(
                    new RuleCreateRequest("FOREIGN_KEY", "account_id", Map.of(
                            "refDatasetId", badId,
                            "refColumn", "id"
                    )), 10L));
        }

        assertThrows(IllegalArgumentException.class, () -> validator.validate(
                new RuleCreateRequest("FOREIGN_KEY", "account_id", Map.of(
                        "refDatasetId", 22,
                        "refColumn", "   "
                )), 10L));
    }

    @Test
    void rejectsMissingRequestTypeColumnAndParameterObject() {
        assertThrows(IllegalArgumentException.class, () -> validator.validate(null, 10L));
        assertThrows(IllegalArgumentException.class, () -> validator.validate(
                new RuleCreateRequest("made_up", "age", Map.of()), 10L));
        assertThrows(IllegalArgumentException.class, () -> validator.validate(
                new RuleCreateRequest("NOT_NULL", "   ", Map.of()), 10L));
        assertThrows(IllegalArgumentException.class, () -> validator.validate(
                new RuleCreateRequest("NOT_NULL", "age", null), 10L));
        assertThrows(IllegalArgumentException.class, () -> validator.validate(
                new RuleCreateRequest("NOT_NULL", "age", Map.of()), null));
    }

    @Test
    void responseRuleCopiesItsParameterMap() {
        Map<String, Object> input = new HashMap<>();
        input.put("format", "EMAIL");
        QualityRule response = new QualityRule(1L, RuleType.FORMAT, "email", input);
        input.put("format", "REGEX");

        assertEquals("EMAIL", response.params().get("format"));
        assertFalse(response.params().isEmpty());
        assertEquals(1L, response.id());
    }
}
