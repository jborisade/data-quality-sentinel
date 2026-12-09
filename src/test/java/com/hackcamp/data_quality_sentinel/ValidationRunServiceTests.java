package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.model.ActiveRuleSnapshot;
import com.hackcamp.data_quality_sentinel.model.RunStartResponse;
import com.hackcamp.data_quality_sentinel.model.RunStatus;
import com.hackcamp.data_quality_sentinel.model.RuleType;
import com.hackcamp.data_quality_sentinel.model.ValidationRunPreparation;
import com.hackcamp.data_quality_sentinel.repository.RawDatasetRepository;
import com.hackcamp.data_quality_sentinel.repository.ValidationRunRepository;
import com.hackcamp.data_quality_sentinel.rules.RuleFactory;
import com.hackcamp.data_quality_sentinel.service.EmptyDatasetException;
import com.hackcamp.data_quality_sentinel.service.NoActiveRulesException;
import com.hackcamp.data_quality_sentinel.service.QualityRuleService;
import com.hackcamp.data_quality_sentinel.service.RuleDefinitionValidator;
import com.hackcamp.data_quality_sentinel.service.ValidationRunService;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ValidationRunServiceTests {

    @Test
    void createsRunningRunOnlyAfterOwnershipRulesAndRowsAreChecked() {
        FakeRunRepository runs = new FakeRunRepository();
        runs.owned = true;
        FakeRuleRepository rules = new FakeRuleRepository();
        rules.activeRules = List.of(new ActiveRuleSnapshot(8L, RuleType.NOT_NULL, "email", 1, Map.of()));
        FakeRawDatasetRepository raw = new FakeRawDatasetRepository();
        raw.rowCount = 25;

        ValidationRunService service = service(runs, rules, raw);
        ValidationRunPreparation preparation = service.prepareRunForUser(12L, 7L).orElseThrow();

        assertEquals(91L, preparation.run().runId());
        assertEquals(12L, preparation.run().datasetId());
        assertEquals(RunStatus.RUNNING, preparation.run().status());
        assertEquals(25L, preparation.run().totalRows());
        assertEquals(1, preparation.run().activeRuleCount());
        assertEquals(1, preparation.activeRules().size());
        assertEquals(1, preparation.activeRules().get(0).columnIndex());
        assertTrue(runs.createCalled);
    }

    @Test
    void refusesDatasetNotOwnedByCurrentUserBeforeReadingRowsOrRules() {
        FakeRunRepository runs = new FakeRunRepository();
        FakeRuleRepository rules = new FakeRuleRepository();
        FakeRawDatasetRepository raw = new FakeRawDatasetRepository();
        ValidationRunService service = service(runs, rules, raw);

        assertTrue(service.prepareRunForUser(12L, 7L).isEmpty());
        assertFalse(runs.createCalled);
        assertFalse(raw.countCalled);
        assertFalse(rules.listCalled);
    }

    @Test
    void refusesToStartWhenThereAreNoActiveRules() {
        FakeRunRepository runs = new FakeRunRepository();
        runs.owned = true;
        FakeRuleRepository rules = new FakeRuleRepository();
        FakeRawDatasetRepository raw = new FakeRawDatasetRepository();
        raw.rowCount = 25;
        ValidationRunService service = service(runs, rules, raw);

        assertThrows(NoActiveRulesException.class, () -> service.prepareRunForUser(12L, 7L));
        assertFalse(runs.createCalled);
    }

    @Test
    void acceptsEmailFormatRulesAndCreatesRun() {
        FakeRunRepository runs = new FakeRunRepository();
        runs.owned = true;
        FakeRuleRepository rules = new FakeRuleRepository();
        rules.activeRules = List.of(new ActiveRuleSnapshot(8L, RuleType.FORMAT, "email", 1,
                Map.of("format", "EMAIL")));
        FakeRawDatasetRepository raw = new FakeRawDatasetRepository();
        raw.rowCount = 25;
        ValidationRunService service = service(runs, rules, raw);

        ValidationRunPreparation preparation = service.prepareRunForUser(12L, 7L).orElseThrow();

        assertTrue(runs.createCalled);
        assertTrue(raw.countCalled);
        assertEquals(RuleType.FORMAT, preparation.activeRules().get(0).type());
    }

    @Test
    void invalidSavedEmailFormatIsRejectedBeforeCreatingRun() {
        FakeRunRepository runs = new FakeRunRepository();
        runs.owned = true;
        FakeRuleRepository rules = new FakeRuleRepository();
        rules.activeRules = List.of(new ActiveRuleSnapshot(8L, RuleType.FORMAT, "email", 1,
                Map.of("format", "PHONE")));
        FakeRawDatasetRepository raw = new FakeRawDatasetRepository();
        raw.rowCount = 25;

        ValidationRunService service = service(runs, rules, raw);
        assertThrows(IllegalArgumentException.class, () -> service.prepareRunForUser(12L, 7L));
        assertFalse(runs.createCalled);
        assertFalse(raw.countCalled);
    }

    @Test
    void acceptsRangeRulesAndCreatesRunAfterCheckingBounds() {
        FakeRunRepository runs = new FakeRunRepository();
        runs.owned = true;
        FakeRuleRepository rules = new FakeRuleRepository();
        rules.activeRules = List.of(new ActiveRuleSnapshot(8L, RuleType.RANGE, "age", 1,
                Map.of("min", new BigDecimal("0"), "max", new BigDecimal("120"))));
        FakeRawDatasetRepository raw = new FakeRawDatasetRepository();
        raw.rowCount = 25;

        ValidationRunPreparation preparation = service(runs, rules, raw)
                .prepareRunForUser(12L, 7L).orElseThrow();

        assertTrue(runs.createCalled);
        assertEquals(RuleType.RANGE, preparation.activeRules().get(0).type());
    }

    @Test
    void invalidSavedRangeBoundsAreRejectedBeforeCreatingRun() {
        FakeRunRepository runs = new FakeRunRepository();
        runs.owned = true;
        FakeRuleRepository rules = new FakeRuleRepository();
        rules.activeRules = List.of(new ActiveRuleSnapshot(8L, RuleType.RANGE, "age", 1, Map.of()));
        FakeRawDatasetRepository raw = new FakeRawDatasetRepository();
        raw.rowCount = 25;

        ValidationRunService service = service(runs, rules, raw);
        assertThrows(IllegalArgumentException.class, () -> service.prepareRunForUser(12L, 7L));
        assertFalse(runs.createCalled);
    }

    @Test
    void acceptsForeignKeyWhenReferenceDatasetAndColumnAreOwned() {
        FakeRunRepository runs = new FakeRunRepository();
        runs.owned = true;
        runs.referenceOwned = true;
        FakeRuleRepository rules = new FakeRuleRepository();
        rules.activeRules = List.of(new ActiveRuleSnapshot(8L, RuleType.FOREIGN_KEY,
                "account_id", 1, Map.of("refDatasetId", 22L, "refColumn", "id")));
        FakeRawDatasetRepository raw = new FakeRawDatasetRepository();
        raw.rowCount = 25;
        raw.headersByDataset.put(22L, List.of("id", "name"));

        ValidationRunPreparation preparation = service(runs, rules, raw)
                .prepareRunForUser(12L, 7L).orElseThrow();

        assertTrue(runs.createCalled);
        assertEquals(RuleType.FOREIGN_KEY, preparation.activeRules().get(0).type());
        assertTrue(raw.referenceHeadersRead);
    }

    @Test
    void executesForeignKeyAgainstOwnedReferenceValuesAndStoresOrphanedRows() {
        FakeRunRepository runs = new FakeRunRepository();
        runs.owned = true;
        runs.referenceOwned = true;
        runs.completeResult = true;
        FakeRuleRepository rules = new FakeRuleRepository();
        FakeRawDatasetRepository raw = new FakeRawDatasetRepository();
        runs.referenceOwned = true;
        raw.rowCount = 4;
        raw.rowCountsByDataset.put(22L, 4L);
        raw.headersByDataset.put(22L, List.of("id", "description"));
        raw.rowsByDataset.put(12L, List.of(
                new com.hackcamp.data_quality_sentinel.model.RawDatasetRow(1L, List.of("A100", "first")),
                new com.hackcamp.data_quality_sentinel.model.RawDatasetRow(2L, List.of("C300", "orphan")),
                new com.hackcamp.data_quality_sentinel.model.RawDatasetRow(3L, List.of("", "missing")),
                new com.hackcamp.data_quality_sentinel.model.RawDatasetRow(4L, List.of("a100", "case mismatch"))
        ));
        raw.rowsByDataset.put(22L, List.of(
                new com.hackcamp.data_quality_sentinel.model.RawDatasetRow(1L, List.of("A100")),
                new com.hackcamp.data_quality_sentinel.model.RawDatasetRow(2L, List.of("B200")),
                new com.hackcamp.data_quality_sentinel.model.RawDatasetRow(3L, List.of("A100")),
                new com.hackcamp.data_quality_sentinel.model.RawDatasetRow(4L, List.of("   "))
        ));

        ActiveRuleSnapshot foreignKey = new ActiveRuleSnapshot(8L, RuleType.FOREIGN_KEY,
                "account_id", 1, Map.of("refDatasetId", 22L, "refColumn", "id"));
        ValidationRunPreparation preparation = new ValidationRunPreparation(
                new RunStartResponse(91L, 12L, Instant.parse("2026-12-07T16:00:00Z"),
                        RunStatus.RUNNING, 4L, 1),
                List.of(foreignKey));

        var completed = service(runs, rules, raw).executePreparedRunForUser(preparation, 7L);

        assertEquals(4L, completed.totalRows());
        assertEquals(2L, completed.passedRows());
        assertEquals(2L, completed.failedRows());
        assertEquals(new BigDecimal("50.00"), completed.score());
        assertEquals(1, runs.savedRuleResults.size());
        assertEquals(2L, runs.savedRuleResults.get(0).failed());
        assertEquals(List.of(2L, 4L), runs.savedRejectedRows.stream()
                .map(com.hackcamp.data_quality_sentinel.model.RejectedRowDraft::rowNumber).toList());
        assertEquals("account_id 'C300' is not in the other dataset",
                runs.savedRejectedRows.get(0).details().get(0).reason());
    }

    @Test
    void rejectsForeignKeyReferenceNotOwnedBeforeCreatingRun() {
        FakeRunRepository runs = new FakeRunRepository();
        runs.owned = true;
        FakeRuleRepository rules = new FakeRuleRepository();
        rules.activeRules = List.of(new ActiveRuleSnapshot(8L, RuleType.FOREIGN_KEY,
                "account_id", 1, Map.of("refDatasetId", 22L, "refColumn", "id")));
        FakeRawDatasetRepository raw = new FakeRawDatasetRepository();
        raw.rowCount = 25;

        assertThrows(com.hackcamp.data_quality_sentinel.service.ReferencedDatasetNotAvailableException.class,
                () -> service(runs, rules, raw).prepareRunForUser(12L, 7L));
        assertFalse(runs.createCalled);
        assertFalse(raw.referenceHeadersRead);
    }

    @Test
    void rejectsMissingReferenceColumnBeforeCreatingRun() {
        FakeRunRepository runs = new FakeRunRepository();
        runs.owned = true;
        runs.referenceOwned = true;
        FakeRuleRepository rules = new FakeRuleRepository();
        rules.activeRules = List.of(new ActiveRuleSnapshot(8L, RuleType.FOREIGN_KEY,
                "account_id", 1, Map.of("refDatasetId", 22L, "refColumn", "missing_id")));
        FakeRawDatasetRepository raw = new FakeRawDatasetRepository();
        raw.rowCount = 25;
        raw.headersByDataset.put(22L, List.of("id", "name"));

        assertThrows(IllegalArgumentException.class,
                () -> service(runs, rules, raw).prepareRunForUser(12L, 7L));
        assertFalse(runs.createCalled);
    }

    @Test
    void refusesToStartWhenRawDatasetHasNoRows() {
        FakeRunRepository runs = new FakeRunRepository();
        runs.owned = true;
        FakeRuleRepository rules = new FakeRuleRepository();
        rules.activeRules = List.of(new ActiveRuleSnapshot(8L, RuleType.NOT_NULL, "email", 1, Map.of()));
        FakeRawDatasetRepository raw = new FakeRawDatasetRepository();
        raw.rowCount = 0;
        ValidationRunService service = service(runs, rules, raw);

        assertThrows(EmptyDatasetException.class, () -> service.prepareRunForUser(12L, 7L));
        assertFalse(runs.createCalled);
    }

    @Test
    void rejectsInconsistentCountsBeforeCompletingRun() {
        FakeRunRepository runs = new FakeRunRepository();
        ValidationRunService service = service(runs, new FakeRuleRepository(), new FakeRawDatasetRepository());

        assertThrows(IllegalArgumentException.class, () -> service.completeRunForUser(
                91L, 7L, 10, 7, 2, new BigDecimal("70.00")));
        assertFalse(runs.completeCalled);
    }

    @Test
    void roundsScoreToTwoDecimalPlacesWhenCompletingRun() {
        FakeRunRepository runs = new FakeRunRepository();
        runs.completeResult = true;
        ValidationRunService service = service(runs, new FakeRuleRepository(), new FakeRawDatasetRepository());

        assertTrue(service.completeRunForUser(
                91L, 7L, 10, 7, 3, new BigDecimal("70.126")));
        assertEquals(new BigDecimal("70.13"), runs.savedScore);
    }

    @Test
    void failureCanOnlyBeRecordedThroughTheRepositoryStateGuard() {
        FakeRunRepository runs = new FakeRunRepository();
        runs.failResult = true;
        ValidationRunService service = service(runs, new FakeRuleRepository(), new FakeRawDatasetRepository());

        assertTrue(service.failRunForUser(91L, 7L));
        assertEquals(91L, runs.failedRunId);
        assertEquals(7L, runs.failedUserId);
    }

    private static ValidationRunService service(
            FakeRunRepository runs,
            FakeRuleRepository rules,
            FakeRawDatasetRepository raw) {
        return new ValidationRunService(
                runs,
                new QualityRuleService(rules, new RuleDefinitionValidator()),
                raw,
                new RuleFactory(),
                JsonMapper.builder().build()
        );
    }

    private static final class FakeRunRepository extends ValidationRunRepository {
        private boolean owned;
        private boolean referenceOwned;
        private boolean createCalled;
        private boolean completeCalled;
        private boolean failResult;
        private boolean completeResult;
        private Long failedRunId;
        private Long failedUserId;
        private BigDecimal savedScore;
        private List<com.hackcamp.data_quality_sentinel.model.RuleResultSummary> savedRuleResults = List.of();
        private final List<com.hackcamp.data_quality_sentinel.model.RejectedRowDraft> savedRejectedRows = new java.util.ArrayList<>();

        private FakeRunRepository() {
            super(null);
        }

        @Override
        public boolean datasetBelongsToUser(Long datasetId, Long userId) {
            boolean sourceOwned = Long.valueOf(12L).equals(datasetId) && owned;
            boolean targetOwned = Long.valueOf(22L).equals(datasetId) && referenceOwned;
            return (sourceOwned || targetOwned) && Long.valueOf(7L).equals(userId);
        }

        @Override
        public RunStartResponse createRunningRun(Long datasetId, long totalRows, int activeRuleCount) {
            createCalled = true;
            return new RunStartResponse(91L, datasetId, Instant.parse("2026-12-07T16:00:00Z"),
                    RunStatus.RUNNING, totalRows, activeRuleCount);
        }

        @Override
        public boolean runIsOwnedAndRunning(Long runId, Long userId) {
            return Long.valueOf(91L).equals(runId) && Long.valueOf(7L).equals(userId);
        }

        @Override
        public void insertRuleResults(Long runId, List<com.hackcamp.data_quality_sentinel.model.RuleResultSummary> results) {
            savedRuleResults = List.copyOf(results);
        }

        @Override
        public void insertRejectedRows(Long runId, Long datasetId,
                List<com.hackcamp.data_quality_sentinel.model.RejectedRowDraft> rejectedRows) {
            savedRejectedRows.addAll(rejectedRows);
        }

        @Override
        public java.time.Instant findCompletedAt(Long runId) {
            return Instant.parse("2026-12-07T16:01:00Z");
        }

        @Override
        public boolean completeRunForUser(
                Long runId, Long userId, long totalRows, long passedRows,
                long failedRows, BigDecimal qualityScore) {
            completeCalled = true;
            savedScore = qualityScore;
            return completeResult;
        }

        @Override
        public boolean failRunForUser(Long runId, Long userId) {
            failedRunId = runId;
            failedUserId = userId;
            return failResult;
        }
    }

    private static final class FakeRuleRepository extends com.hackcamp.data_quality_sentinel.repository.QualityRuleRepository {
        private List<ActiveRuleSnapshot> activeRules = List.of();
        private boolean listCalled;

        private FakeRuleRepository() {
            super(null, null);
        }

        @Override
        public boolean datasetBelongsToUser(Long datasetId, Long userId) {
            return Long.valueOf(12L).equals(datasetId) && Long.valueOf(7L).equals(userId);
        }

        @Override
        public List<ActiveRuleSnapshot> findActiveRuleSnapshotsByDatasetAndUser(Long datasetId, Long userId) {
            listCalled = true;
            return activeRules;
        }
    }

    private static final class FakeRawDatasetRepository extends RawDatasetRepository {
        private long rowCount;
        private boolean countCalled;
        private boolean referenceHeadersRead;
        private final Map<Long, List<String>> headersByDataset = new java.util.HashMap<>();
        private final Map<Long, Long> rowCountsByDataset = new java.util.HashMap<>();
        private final Map<Long, List<com.hackcamp.data_quality_sentinel.model.RawDatasetRow>> rowsByDataset = new java.util.HashMap<>();

        private FakeRawDatasetRepository() {
            super(null);
        }

        @Override
        public long countRows(Long datasetId) {
            countCalled = true;
            return rowCountsByDataset.getOrDefault(datasetId, rowCount);
        }

        @Override
        public List<com.hackcamp.data_quality_sentinel.model.RawDatasetRow> findRowsAfter(
                Long datasetId, long afterRowNumber, int batchSize, int columnCount) {
            return rowsByDataset.getOrDefault(datasetId, List.of()).stream()
                    .filter(row -> row.rowNumber() > afterRowNumber)
                    .limit(batchSize)
                    .toList();
        }

        @Override
        public List<com.hackcamp.data_quality_sentinel.model.RawDatasetRow> findColumnRowsAfter(
                Long datasetId, long afterRowNumber, int batchSize, int columnIndex) {
            return rowsByDataset.getOrDefault(datasetId, List.of()).stream()
                    .filter(row -> row.rowNumber() > afterRowNumber)
                    .limit(batchSize)
                    .map(row -> new com.hackcamp.data_quality_sentinel.model.RawDatasetRow(
                            row.rowNumber(),
                            java.util.Collections.singletonList(row.values().get(columnIndex - 1))))
                    .toList();
        }

        @Override
        public List<String> findColumnNames(Long datasetId) {
            if (Long.valueOf(22L).equals(datasetId)) {
                referenceHeadersRead = true;
                return headersByDataset.getOrDefault(datasetId, List.of());
            }
            return List.of("account_id", "name");
        }
    }
}
