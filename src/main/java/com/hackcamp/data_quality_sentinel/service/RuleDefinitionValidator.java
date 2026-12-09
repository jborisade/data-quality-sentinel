package com.hackcamp.data_quality_sentinel.service;

import com.hackcamp.data_quality_sentinel.model.RuleCreateRequest;
import com.hackcamp.data_quality_sentinel.model.RuleParameters;
import com.hackcamp.data_quality_sentinel.model.RuleType;
import com.hackcamp.data_quality_sentinel.model.ValidatedRuleDefinition;
import org.springframework.stereotype.Component;

/**
 * Validates the request's fixed rule contract before any database write.
 * Database ownership and actual column-existence checks are deliberately
 * performed by the rule service/repository in the next chunk.
 */
@Component
public class RuleDefinitionValidator {

    private static final int MAX_COLUMN_NAME_LENGTH = 255;

    public ValidatedRuleDefinition validate(RuleCreateRequest request, Long sourceDatasetId) {
        if (request == null) {
            throw new IllegalArgumentException("A rule request is required.");
        }
        if (sourceDatasetId == null || sourceDatasetId <= 0) {
            throw new IllegalArgumentException("Invalid dataset ID.");
        }

        RuleType type = RuleType.fromValue(request.type());
        String column = request.column();

        if (column == null || column.isBlank()) {
            throw new IllegalArgumentException("Choose a column for this rule.");
        }
        if (column.length() > MAX_COLUMN_NAME_LENGTH) {
            throw new IllegalArgumentException("The column name is too long.");
        }

        RuleParameters parameters = RuleParameters.fromMap(type, request.params(), sourceDatasetId);
        return new ValidatedRuleDefinition(type, column, parameters);
    }
}
