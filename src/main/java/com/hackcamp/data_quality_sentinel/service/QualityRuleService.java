package com.hackcamp.data_quality_sentinel.service;

import com.hackcamp.data_quality_sentinel.model.ActiveRuleSnapshot;
import com.hackcamp.data_quality_sentinel.model.QualityRule;
import com.hackcamp.data_quality_sentinel.model.RuleCreateRequest;
import com.hackcamp.data_quality_sentinel.model.RuleType;
import com.hackcamp.data_quality_sentinel.model.ValidatedRuleDefinition;
import com.hackcamp.data_quality_sentinel.repository.QualityRuleRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/** Application logic for creating and retrieving a user's quality rules. */
@Service
public class QualityRuleService {

    private final QualityRuleRepository ruleRepository;
    private final RuleDefinitionValidator ruleDefinitionValidator;

    public QualityRuleService(
            QualityRuleRepository ruleRepository,
            RuleDefinitionValidator ruleDefinitionValidator) {
        this.ruleRepository = ruleRepository;
        this.ruleDefinitionValidator = ruleDefinitionValidator;
    }

    /**
     * Returns empty when the dataset is missing or belongs to another user.
     * Both cases intentionally have the same API response.
     */
    public Optional<List<QualityRule>> listRulesForUser(Long datasetId, Long userId) {
        if (!ruleRepository.datasetBelongsToUser(datasetId, userId)) {
            return Optional.empty();
        }
        return Optional.of(ruleRepository.findRulesByDatasetAndUser(datasetId, userId));
    }

    /**
     * Returns the full active-rule snapshot for validation, including each
     * source column's stable 1-based position in the raw dataset table.
     */
    public Optional<List<ActiveRuleSnapshot>> listActiveRuleSnapshotsForUser(
            Long datasetId,
            Long userId) {
        if (!ruleRepository.datasetBelongsToUser(datasetId, userId)) {
            return Optional.empty();
        }
        return Optional.of(ruleRepository.findActiveRuleSnapshotsByDatasetAndUser(datasetId, userId));
    }

    /** Returns false for a missing rule or one belonging to another user. */
    public boolean deleteRuleForUser(Long ruleId, Long userId) {
        return ruleRepository.deleteRuleForUser(ruleId, userId);
    }

    /**
     * Validates and stores a rule. Dataset and foreign-reference ownership are
     * checked on the server; client dropdown contents are never trusted.
     */
    public Optional<QualityRule> createRuleForUser(
            Long datasetId,
            Long userId,
            RuleCreateRequest request) {

        if (!ruleRepository.datasetBelongsToUser(datasetId, userId)) {
            return Optional.empty();
        }

        ValidatedRuleDefinition definition =
                ruleDefinitionValidator.validate(request, datasetId);

        Long sourceColumnId = ruleRepository.findColumnIdByName(datasetId, definition.column())
                .orElseThrow(() -> new IllegalArgumentException(
                        "The selected column does not exist in this dataset."));

        if (definition.type() == RuleType.FOREIGN_KEY) {
            Long referenceDatasetId = definition.params().refDatasetId();
            if (!ruleRepository.datasetBelongsToUser(referenceDatasetId, userId)) {
                // Do not disclose whether another user's dataset exists.
                throw new ReferencedDatasetNotAvailableException();
            }

            boolean referenceColumnExists = ruleRepository
                    .findColumnIdByName(referenceDatasetId, definition.params().refColumn())
                    .isPresent();
            if (!referenceColumnExists) {
                throw new IllegalArgumentException(
                        "The selected reference column does not exist in the reference dataset.");
            }
        }

        if (definition.type() == RuleType.CROSS_COLUMN) {
            String otherColumn = (String) definition.params().settings().get("otherColumn");
            if (otherColumn.equals(definition.column())) {
                throw new IllegalArgumentException("Compare the column with a different column.");
            }
            // findColumnIdByName also refuses a name used by two columns.
            if (ruleRepository.findColumnIdByName(datasetId, otherColumn).isEmpty()) {
                throw new IllegalArgumentException("The other column does not exist in this dataset.");
            }
        }

        Long ruleId = ruleRepository.insertRule(
                datasetId,
                sourceColumnId,
                definition.type(),
                definition.column(),
                definition.params().toConfig()
        );

        return Optional.of(new QualityRule(
                ruleId,
                definition.type(),
                definition.column(),
                definition.params().toConfig()
        ));
    }
}
