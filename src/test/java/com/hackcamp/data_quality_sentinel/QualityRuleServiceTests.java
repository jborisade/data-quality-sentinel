package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.model.QualityRule;
import com.hackcamp.data_quality_sentinel.model.RuleCreateRequest;
import com.hackcamp.data_quality_sentinel.model.RuleType;
import com.hackcamp.data_quality_sentinel.repository.QualityRuleRepository;
import com.hackcamp.data_quality_sentinel.service.QualityRuleService;
import com.hackcamp.data_quality_sentinel.service.ReferencedDatasetNotAvailableException;
import com.hackcamp.data_quality_sentinel.service.RuleDefinitionValidator;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QualityRuleServiceTests {

    @Test
    void refusesToListRulesForDatasetNotOwnedByUser() {
        FakeRuleRepository repository = new FakeRuleRepository();
        QualityRuleService service = new QualityRuleService(repository, new RuleDefinitionValidator());

        assertTrue(service.listRulesForUser(12L, 7L).isEmpty());
    }

    @Test
    void listsRulesOnlyAfterDatasetOwnershipIsConfirmed() {
        FakeRuleRepository repository = new FakeRuleRepository();
        repository.ownedDatasetIds.add(12L);
        repository.savedRules = List.of(new QualityRule(5L, RuleType.NOT_NULL, "email", Map.of()));
        QualityRuleService service = new QualityRuleService(repository, new RuleDefinitionValidator());

        List<QualityRule> rules = service.listRulesForUser(12L, 7L).orElseThrow();

        assertEquals(1, rules.size());
        assertEquals(5L, rules.get(0).id());
        assertEquals("email", rules.get(0).column());
    }

    @Test
    void createsRuleUsingColumnStoredForOwnedDataset() {
        FakeRuleRepository repository = new FakeRuleRepository();
        repository.ownedDatasetIds.add(12L);
        repository.columnIds.put("12\u0000email", 33L);
        QualityRuleService service = new QualityRuleService(repository, new RuleDefinitionValidator());

        QualityRule created = service.createRuleForUser(
                12L,
                7L,
                new RuleCreateRequest("NOT_NULL", "email", Map.of())
        ).orElseThrow();

        assertEquals(44L, created.id());
        assertEquals(RuleType.NOT_NULL, created.type());
        assertEquals("email", created.column());
        assertEquals(33L, repository.insertedColumnId);
        assertEquals(12L, repository.insertedDatasetId);
    }

    @Test
    void rejectsColumnThatIsNotInTheDataset() {
        FakeRuleRepository repository = new FakeRuleRepository();
        repository.ownedDatasetIds.add(12L);
        QualityRuleService service = new QualityRuleService(repository, new RuleDefinitionValidator());

        assertThrows(IllegalArgumentException.class, () -> service.createRuleForUser(
                12L,
                7L,
                new RuleCreateRequest("NOT_NULL", "not_a_column", Map.of())
        ));
        assertFalse(repository.insertCalled);
    }

    @Test
    void foreignKeyMustReferenceAnotherDatasetOwnedByTheSameUser() {
        FakeRuleRepository repository = new FakeRuleRepository();
        repository.ownedDatasetIds.add(12L);
        repository.columnIds.put("12\u0000account_id", 34L);
        repository.columnIds.put("20\u0000id", 80L);
        QualityRuleService service = new QualityRuleService(repository, new RuleDefinitionValidator());

        assertThrows(ReferencedDatasetNotAvailableException.class, () -> service.createRuleForUser(
                12L,
                7L,
                new RuleCreateRequest("FOREIGN_KEY", "account_id", Map.of(
                        "refDatasetId", 20,
                        "refColumn", "id"
                ))
        ));
        assertFalse(repository.insertCalled);

        repository.ownedDatasetIds.add(20L);
        QualityRule created = service.createRuleForUser(
                12L,
                7L,
                new RuleCreateRequest("FOREIGN_KEY", "account_id", Map.of(
                        "refDatasetId", 20,
                        "refColumn", "id"
                ))
        ).orElseThrow();

        assertEquals(RuleType.FOREIGN_KEY, created.type());
        assertEquals(20L, created.params().get("refDatasetId"));
        assertEquals("id", created.params().get("refColumn"));
        assertTrue(repository.insertCalled);
    }

    @Test
    void deletesRuleThroughRepositoryOwnershipCheck() {
        FakeRuleRepository repository = new FakeRuleRepository();
        repository.deleteResult = true;
        QualityRuleService service = new QualityRuleService(repository, new RuleDefinitionValidator());

        assertTrue(service.deleteRuleForUser(5L, 7L));
        assertEquals(5L, repository.deletedRuleId);
        assertEquals(7L, repository.deletedUserId);
    }

    @Test
    void reportsFalseWhenRuleIsNotOwnedByUser() {
        FakeRuleRepository repository = new FakeRuleRepository();
        repository.deleteResult = false;
        QualityRuleService service = new QualityRuleService(repository, new RuleDefinitionValidator());

        assertFalse(service.deleteRuleForUser(5L, 7L));
    }

    private static final class FakeRuleRepository extends QualityRuleRepository {
        private final Set<Long> ownedDatasetIds = new java.util.HashSet<>();
        private final Map<String, Long> columnIds = new java.util.HashMap<>();
        private List<QualityRule> savedRules = List.of();
        private boolean insertCalled;
        private boolean deleteResult;
        private Long deletedRuleId;
        private Long deletedUserId;
        private Long insertedDatasetId;
        private Long insertedColumnId;

        private FakeRuleRepository() {
            super(null, null);
        }

        @Override
        public boolean datasetBelongsToUser(Long datasetId, Long userId) {
            return datasetId != null && ownedDatasetIds.contains(datasetId) && Long.valueOf(7L).equals(userId);
        }

        @Override
        public Optional<Long> findColumnIdByName(Long datasetId, String columnName) {
            return Optional.ofNullable(columnIds.get(datasetId + "\u0000" + columnName));
        }

        @Override
        public Long insertRule(
                Long datasetId,
                Long datasetColumnId,
                RuleType type,
                String columnName,
                Map<String, Object> parameters) {
            insertCalled = true;
            insertedDatasetId = datasetId;
            insertedColumnId = datasetColumnId;
            return 44L;
        }

        @Override
        public boolean deleteRuleForUser(Long ruleId, Long userId) {
            deletedRuleId = ruleId;
            deletedUserId = userId;
            return deleteResult;
        }

        @Override
        public List<QualityRule> findRulesByDatasetAndUser(Long datasetId, Long userId) {
            return savedRules;
        }
    }
}
