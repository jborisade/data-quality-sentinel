package com.hackcamp.data_quality_sentinel.service;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import com.hackcamp.data_quality_sentinel.model.ActiveRuleSnapshot;
import com.hackcamp.data_quality_sentinel.model.CompletedRunResponse;
import com.hackcamp.data_quality_sentinel.model.RejectedRowDraft;
import com.hackcamp.data_quality_sentinel.model.RawDatasetRow;
import com.hackcamp.data_quality_sentinel.model.RuleFailureDetail;
import com.hackcamp.data_quality_sentinel.model.RuleParameters;
import com.hackcamp.data_quality_sentinel.model.RuleResultSummary;
import com.hackcamp.data_quality_sentinel.model.RuleType;
import com.hackcamp.data_quality_sentinel.model.RunStartResponse;
import com.hackcamp.data_quality_sentinel.model.RunReportLookup;
import com.hackcamp.data_quality_sentinel.model.RunStatus;
import com.hackcamp.data_quality_sentinel.model.RunHistoryItem;
import com.hackcamp.data_quality_sentinel.model.ValidationRunPreparation;
import com.hackcamp.data_quality_sentinel.repository.RawDatasetRepository;
import com.hackcamp.data_quality_sentinel.repository.ValidationRunRepository;
import com.hackcamp.data_quality_sentinel.rules.Rule;
import com.hackcamp.data_quality_sentinel.rules.RuleFactory;
import com.hackcamp.data_quality_sentinel.rules.UniqueRule;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Coordinates run preparation, rule execution and result persistence. */
@Service
public class ValidationRunService {

    private static final int BATCH_SIZE = 1_000;

    private final ValidationRunRepository runRepository;
    private final QualityRuleService qualityRuleService;
    private final RawDatasetRepository rawDatasetRepository;
    private final RuleFactory ruleFactory;
    private final JsonMapper jsonMapper;

    public ValidationRunService(
            ValidationRunRepository runRepository,
            QualityRuleService qualityRuleService,
            RawDatasetRepository rawDatasetRepository,
            RuleFactory ruleFactory,
            JsonMapper jsonMapper) {
        this.runRepository = runRepository;
        this.qualityRuleService = qualityRuleService;
        this.rawDatasetRepository = rawDatasetRepository;
        this.ruleFactory = ruleFactory;
        this.jsonMapper = jsonMapper;
    }

    /**
     * Returns the completed run history for a dataset owned by the signed-in
     * user. Optional.empty() means the dataset is missing or not owned; an
     * owned dataset with no completed runs returns an empty list.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<List<RunHistoryItem>> listCompletedRunsForUser(
            Long datasetId, Long userId) {
        if (datasetId == null || datasetId <= 0 || userId == null || userId <= 0) {
            return java.util.Optional.empty();
        }
        if (!runRepository.datasetBelongsToUser(datasetId, userId)) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(
                runRepository.findCompletedRunsForDatasetAndUser(datasetId, userId));
    }

    /**
     * Loads a saved run report only for the owner of its dataset. The status
     * is returned separately so the controller can distinguish RUNNING and
     * FAILED attempts from a missing or non-owned run without exposing data.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<RunReportLookup> getRunReportForUser(Long runId, Long userId) {
        if (runId == null || runId <= 0 || userId == null || userId <= 0) {
            return java.util.Optional.empty();
        }

        java.util.Optional<RunStatus> status = runRepository.findRunStatusForUser(runId, userId);
        if (status.isEmpty()) {
            return java.util.Optional.empty();
        }

        RunStatus runStatus = status.orElseThrow();
        if (runStatus != RunStatus.COMPLETED) {
            return java.util.Optional.of(new RunReportLookup(runStatus, null));
        }

        return runRepository.findCompletedRunForUser(runId, userId)
                .map(report -> new RunReportLookup(runStatus, report));
    }

    /**
     * Checks source ownership, all active rule configurations, foreign-key
     * reference ownership/columns and actual raw-row count before a RUNNING
     * record is created. Unsupported types are never silently treated as passing.
     */
    @Transactional
    public java.util.Optional<ValidationRunPreparation> prepareRunForUser(Long datasetId, Long userId) {
        if (!runRepository.datasetBelongsToUser(datasetId, userId)) {
            return java.util.Optional.empty();
        }

        List<ActiveRuleSnapshot> activeRules = qualityRuleService
                .listActiveRuleSnapshotsForUser(datasetId, userId)
                .orElseThrow(() -> new IllegalStateException("Dataset ownership changed while starting the run."));

        if (activeRules.isEmpty()) {
            throw new NoActiveRulesException();
        }
        validateSupportedRules(activeRules);
        // Check reference ownership and column configuration before creating
        // a RUNNING record. The rules table is not trusted as authority.
        resolveForeignKeyColumns(datasetId, userId, activeRules);

        // Count the stored raw records, not just the dataset metadata value.
        long totalRows = rawDatasetRepository.countRows(datasetId);
        if (totalRows == 0) {
            throw new EmptyDatasetException();
        }

        RunStartResponse run = runRepository.createRunningRun(datasetId, totalRows, activeRules.size());
        return java.util.Optional.of(new ValidationRunPreparation(run, activeRules));
    }

    /**
     * Executes every rule type using bounded source/reference scans. Duplicate
     * groups and foreign-key lookup sets are prepared before the source scan;
     * rejected rows and details are written in batches. Result writes and the
     * RUNNING-to-COMPLETED change happen in one transaction.
     */
    @Transactional
    public CompletedRunResponse executePreparedRunForUser(
            ValidationRunPreparation preparation,
            Long userId) {

        if (preparation == null || preparation.run() == null
                || preparation.run().runId() == null || preparation.run().runId() <= 0
                || userId == null || userId <= 0) {
            throw new IllegalArgumentException("Invalid validation run.");
        }

        RunStartResponse run = preparation.run();
        List<ActiveRuleSnapshot> activeRules = preparation.activeRules();
        validateSupportedRules(activeRules);

        if (!runRepository.runIsOwnedAndRunning(run.runId(), userId)) {
            throw new IllegalStateException("The validation run is no longer available.");
        }

        List<String> columnNames = rawDatasetRepository.findColumnNames(run.datasetId());
        validateRuleColumns(activeRules, columnNames);

        Map<Long, ReferenceColumn> referenceColumns = resolveForeignKeyColumns(
                run.datasetId(), userId, activeRules);
        Map<Long, Set<String>> foreignKeyValuesByRule = loadForeignKeyValues(
                activeRules, referenceColumns);

        Map<Integer, Set<String>> duplicateValuesByColumn = findDuplicateValues(
                run.datasetId(), columnNames.size(), activeRules, run.totalRows());

        // Build one Rule object per saved rule (e.g., a RangeRule for "age 0 to 120").
        List<Rule> checks = new ArrayList<>(activeRules.size());
        for (ActiveRuleSnapshot rule : activeRules) {
            checks.add(ruleFactory.create(rule, columnNames,
                    duplicateValuesByColumn.get(rule.columnIndex()),
                    foreignKeyValuesByRule.get(rule.ruleId())));
        }

        Map<Long, Long> failedCountsByRule = new LinkedHashMap<>();
        for (ActiveRuleSnapshot rule : activeRules) {
            failedCountsByRule.put(rule.ruleId(), 0L);
        }

        long processedRows = 0;
        long failedRows = 0;
        long afterRowNumber = 0;

        while (true) {
            List<RawDatasetRow> batch = rawDatasetRepository.findRowsAfter(
                    run.datasetId(), afterRowNumber, BATCH_SIZE, columnNames.size());
            if (batch.isEmpty()) {
                break;
            }

            List<RejectedRowDraft> rejectedBatch = new ArrayList<>();
            for (RawDatasetRow row : batch) {
                List<RuleFailureDetail> rowFailures = new ArrayList<>();

                for (int ruleNumber = 0; ruleNumber < activeRules.size(); ruleNumber++) {
                    ActiveRuleSnapshot rule = activeRules.get(ruleNumber);
                    String value = row.values().get(rule.columnIndex() - 1);
                    String reason = checks.get(ruleNumber).check(row.values());
                    if (reason != null) {
                        failedCountsByRule.compute(rule.ruleId(), (key, count) -> count + 1);
                        rowFailures.add(new RuleFailureDetail(
                                rule.ruleId(),
                                rule.type(),
                                rule.columnName(),
                                rule.columnIndex(),
                                value,
                                reason
                        ));
                    }
                }

                if (!rowFailures.isEmpty()) {
                    failedRows++;
                    String rejectionReason = rowFailures.stream()
                            // Each reason already names its column (e.g., "email is empty").
                            .map(RuleFailureDetail::reason)
                            .reduce((first, second) -> first + "; " + second)
                            .orElse("Row failed validation.");
                    rejectedBatch.add(new RejectedRowDraft(
                            row.rowNumber(),
                            serializeRow(row, columnNames),
                            rejectionReason,
                            rowFailures
                    ));
                }
                processedRows++;
            }

            // The repository inserts one rejected_rows parent per source row
            // and one detail for every failed rule on that row.
            runRepository.insertRejectedRows(run.runId(), run.datasetId(), rejectedBatch);
            afterRowNumber = batch.get(batch.size() - 1).rowNumber();
        }

        if (processedRows != run.totalRows()) {
            throw new IllegalStateException("The stored dataset changed while the validation run was executing.");
        }

        long passedRows = run.totalRows() - failedRows;
        List<RuleResultSummary> ruleResults = new ArrayList<>(activeRules.size());
        for (ActiveRuleSnapshot rule : activeRules) {
            long failed = failedCountsByRule.getOrDefault(rule.ruleId(), 0L);
            ruleResults.add(new RuleResultSummary(
                    rule.ruleId(),
                    rule.type().name(),
                    rule.columnName(),
                    run.totalRows() - failed,
                    failed
            ));
        }

        // Store result summaries only after the full scan has succeeded.
        runRepository.insertRuleResults(run.runId(), ruleResults);

        BigDecimal score = BigDecimal.valueOf(passedRows)
                .multiply(new BigDecimal("100"))
                .divide(BigDecimal.valueOf(run.totalRows()), 2, RoundingMode.HALF_UP);

        if (!runRepository.completeRunForUser(
                run.runId(), userId, run.totalRows(), passedRows, failedRows, score)) {
            throw new IllegalStateException("The validation run could not be completed.");
        }

        return new CompletedRunResponse(
                run.runId(),
                run.datasetId(),
                run.startedAt(),
                runRepository.findCompletedAt(run.runId()),
                com.hackcamp.data_quality_sentinel.model.RunStatus.COMPLETED,
                score,
                run.totalRows(),
                passedRows,
                failedRows,
                ruleResults
        );
    }

    /**
     * Builds duplicate-value sets by column so every occurrence in a duplicate
     * group fails. Only columns with a UNIQUE rule are retained in memory.
     */
    private Map<Integer, Set<String>> findDuplicateValues(
            Long datasetId,
            int columnCount,
            List<ActiveRuleSnapshot> rules,
            long expectedRows) {

        Set<Integer> uniqueColumns = new LinkedHashSet<>();
        for (ActiveRuleSnapshot rule : rules) {
            if (rule.type() == RuleType.UNIQUE) {
                uniqueColumns.add(rule.columnIndex());
            }
        }
        if (uniqueColumns.isEmpty()) {
            return Map.of();
        }

        Map<Integer, Set<String>> seenByColumn = new HashMap<>();
        Map<Integer, Set<String>> duplicatesByColumn = new HashMap<>();
        for (Integer columnIndex : uniqueColumns) {
            seenByColumn.put(columnIndex, new HashSet<>());
            duplicatesByColumn.put(columnIndex, new HashSet<>());
        }

        long afterRowNumber = 0;
        long scannedRows = 0;
        while (true) {
            List<RawDatasetRow> batch = rawDatasetRepository.findRowsAfter(
                    datasetId, afterRowNumber, BATCH_SIZE, columnCount);
            if (batch.isEmpty()) {
                break;
            }

            for (RawDatasetRow row : batch) {
                for (Integer columnIndex : uniqueColumns) {
                    // " A2" and "A2" are the same value; empty cells are skipped.
                    String key = UniqueRule.key(row.values().get(columnIndex - 1));
                    if (key != null && !seenByColumn.get(columnIndex).add(key)) {
                        duplicatesByColumn.get(columnIndex).add(key);
                    }
                }
                scannedRows++;
            }
            afterRowNumber = batch.get(batch.size() - 1).rowNumber();
        }

        if (scannedRows != expectedRows) {
            throw new IllegalStateException("The stored dataset changed while the validation run was executing.");
        }
        return duplicatesByColumn;
    }

    /**
     * Checks every saved rule's settings before a RUNNING record is created.
     * A rule with a bad or unknown setting stops the run instead of passing silently.
     */
    private void validateSupportedRules(List<ActiveRuleSnapshot> rules) {
        for (ActiveRuleSnapshot rule : rules) {
            ruleFactory.checkSettings(rule);
        }
    }

    /**
     * Resolves every target against the authenticated user's datasets. This is
     * repeated during execution so a stored refDatasetId is never treated as
     * proof of access. Header matching is exact and rejects ambiguity.
     */
    private Map<Long, ReferenceColumn> resolveForeignKeyColumns(
            Long sourceDatasetId,
            Long userId,
            List<ActiveRuleSnapshot> rules) {

        Map<Long, ReferenceColumn> columnsByRule = new HashMap<>();
        Map<Long, List<String>> headersByDataset = new HashMap<>();
        Set<Long> checkedRawTables = new HashSet<>();

        for (ActiveRuleSnapshot rule : rules) {
            if (rule.type() != RuleType.FOREIGN_KEY) {
                continue;
            }

            RuleParameters parameters = RuleParameters.fromMap(
                    RuleType.FOREIGN_KEY, rule.params(), sourceDatasetId);
            Long referenceDatasetId = parameters.refDatasetId();

            if (!runRepository.datasetBelongsToUser(referenceDatasetId, userId)) {
                throw new ReferencedDatasetNotAvailableException();
            }

            List<String> referenceHeaders = headersByDataset.computeIfAbsent(
                    referenceDatasetId, rawDatasetRepository::findColumnNames);
            int referenceColumnIndex = findUnambiguousColumnIndex(
                    referenceHeaders, parameters.refColumn());

            if (checkedRawTables.add(referenceDatasetId)) {
                // countRows also verifies that the generated raw table exists.
                // An empty reference dataset is valid; all populated source
                // values will simply fail to find a match.
                rawDatasetRepository.countRows(referenceDatasetId);
            }

            columnsByRule.put(rule.ruleId(), new ReferenceColumn(
                    referenceDatasetId, referenceColumnIndex));
        }

        return Map.copyOf(columnsByRule);
    }

    private int findUnambiguousColumnIndex(List<String> headers, String columnName) {
        int foundIndex = -1;
        for (int index = 0; index < headers.size(); index++) {
            if (headers.get(index).equals(columnName)) {
                if (foundIndex != -1) {
                    throw new IllegalArgumentException(
                            "The reference dataset contains duplicate column names. Rename the duplicate headers and upload it again.");
                }
                foundIndex = index + 1;
            }
        }
        if (foundIndex == -1) {
            throw new IllegalArgumentException(
                    "The selected reference column does not exist in the reference dataset.");
        }
        return foundIndex;
    }

    /**
     * Loads each distinct referenced (dataset, column) pair once. Input is
     * scanned in batches of 1,000; only the non-missing reference keys remain
     * in memory. The current 50,000-row project limit keeps this practical.
     */
    private Map<Long, Set<String>> loadForeignKeyValues(
            List<ActiveRuleSnapshot> rules,
            Map<Long, ReferenceColumn> referenceColumns) {

        Map<ReferenceColumnKey, Set<String>> valuesByReference = new HashMap<>();
        Map<Long, Set<String>> valuesByRule = new HashMap<>();

        for (ActiveRuleSnapshot rule : rules) {
            if (rule.type() != RuleType.FOREIGN_KEY) {
                continue;
            }

            ReferenceColumn referenceColumn = referenceColumns.get(rule.ruleId());
            if (referenceColumn == null) {
                throw new IllegalStateException("A foreign-key reference was not resolved.");
            }

            ReferenceColumnKey key = new ReferenceColumnKey(
                    referenceColumn.datasetId(), referenceColumn.columnIndex());
            Set<String> referenceValues = valuesByReference.computeIfAbsent(
                    key, ignored -> readReferenceValues(referenceColumn));
            valuesByRule.put(rule.ruleId(), referenceValues);
        }

        return Map.copyOf(valuesByRule);
    }

    private Set<String> readReferenceValues(ReferenceColumn referenceColumn) {
        long expectedRows = rawDatasetRepository.countRows(referenceColumn.datasetId());
        Set<String> referenceValues = new HashSet<>();
        long scannedRows = 0;
        long afterRowNumber = 0;

        while (true) {
            List<RawDatasetRow> batch = rawDatasetRepository.findColumnRowsAfter(
                    referenceColumn.datasetId(), afterRowNumber, BATCH_SIZE,
                    referenceColumn.columnIndex());
            if (batch.isEmpty()) {
                break;
            }

            for (RawDatasetRow row : batch) {
                // Trimmed like the source values, but still case-sensitive.
                String key = UniqueRule.key(row.values().get(0));
                if (key != null) {
                    referenceValues.add(key);
                }
                scannedRows++;
            }
            afterRowNumber = batch.get(batch.size() - 1).rowNumber();
        }

        if (scannedRows != expectedRows) {
            throw new IllegalStateException(
                    "The reference dataset changed while the validation run was executing.");
        }
        return referenceValues;
    }

    private record ReferenceColumn(Long datasetId, int columnIndex) {
    }

    private record ReferenceColumnKey(Long datasetId, int columnIndex) {
    }

    private void validateRuleColumns(List<ActiveRuleSnapshot> rules, List<String> columnNames) {
        for (ActiveRuleSnapshot rule : rules) {
            if (rule.columnIndex() < 1 || rule.columnIndex() > columnNames.size()
                    || !columnNames.get(rule.columnIndex() - 1).equals(rule.columnName())) {
                throw new IllegalStateException("A saved rule refers to a column that is no longer available.");
            }
        }
    }

    private String serializeRow(RawDatasetRow row, List<String> columnNames) {
        List<Map<String, Object>> values = new ArrayList<>(columnNames.size());
        for (int index = 0; index < columnNames.size(); index++) {
            Map<String, Object> cell = new LinkedHashMap<>();
            cell.put("columnIndex", index + 1);
            cell.put("column", columnNames.get(index));
            cell.put("value", row.values().get(index));
            values.add(cell);
        }

        Map<String, Object> rowData = new LinkedHashMap<>();
        rowData.put("values", values);
        try {
            return jsonMapper.writeValueAsString(rowData);
        } catch (JacksonException exception) {
            throw new IllegalStateException("A rejected row could not be saved.", exception);
        }
    }

    /** Guarded completion helper retained for focused lifecycle tests and service callers. */
    @Transactional
    public boolean completeRunForUser(
            Long runId,
            Long userId,
            long totalRows,
            long passedRows,
            long failedRows,
            BigDecimal qualityScore) {

        if (totalRows <= 0 || totalRows > Integer.MAX_VALUE
                || passedRows < 0 || passedRows > Integer.MAX_VALUE
                || failedRows < 0 || failedRows > Integer.MAX_VALUE
                || passedRows + failedRows != totalRows) {
            throw new IllegalArgumentException("Run row counts are inconsistent.");
        }
        if (qualityScore == null || qualityScore.compareTo(BigDecimal.ZERO) < 0
                || qualityScore.compareTo(new BigDecimal("100.00")) > 0) {
            throw new IllegalArgumentException("The quality score must be between 0 and 100.");
        }
        return runRepository.completeRunForUser(
                runId, userId, totalRows, passedRows, failedRows,
                qualityScore.setScale(2, RoundingMode.HALF_UP));
    }

    /** Moves an owned RUNNING run to FAILED after an execution transaction rolls back. */
    @Transactional
    public boolean failRunForUser(Long runId, Long userId) {
        return runRepository.failRunForUser(runId, userId);
    }
}
