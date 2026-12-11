package com.hackcamp.data_quality_sentinel.controller;

import com.hackcamp.data_quality_sentinel.model.AuditAction;
import com.hackcamp.data_quality_sentinel.service.AuditService;
import com.hackcamp.data_quality_sentinel.logging.SafeLogThrowable;
import com.hackcamp.data_quality_sentinel.model.CompletedRunResponse;
import com.hackcamp.data_quality_sentinel.model.RunHistoryItem;
import com.hackcamp.data_quality_sentinel.model.ValidationRunPreparation;
import com.hackcamp.data_quality_sentinel.security.CurrentUserHelper;
import com.hackcamp.data_quality_sentinel.service.EmptyDatasetException;
import com.hackcamp.data_quality_sentinel.service.NoActiveRulesException;
import com.hackcamp.data_quality_sentinel.service.RawDatasetNotAvailableException;
import com.hackcamp.data_quality_sentinel.service.ReferencedDatasetNotAvailableException;
import com.hackcamp.data_quality_sentinel.service.UnsupportedRuleTypesException;
import com.hackcamp.data_quality_sentinel.service.ValidationRunService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Lists completed run history and executes validation for owned datasets. */
@RestController
@RequestMapping("/api/datasets")
public class ValidationRunController {

    private static final Logger logger = LoggerFactory.getLogger(ValidationRunController.class);

    private static final String DATASET_NOT_FOUND =
            "Dataset not found or you do not have access to it.";

    private final ValidationRunService validationRunService;
    private final CurrentUserHelper currentUserHelper;
    private final AuditService auditService;

    public ValidationRunController(
            ValidationRunService validationRunService,
            CurrentUserHelper currentUserHelper,
            AuditService auditService) {
        this.validationRunService = validationRunService;
        this.currentUserHelper = currentUserHelper;
        this.auditService = auditService;
    }

    /**
     * GET /api/datasets/{datasetId}/runs
     *
     * Returns completed run summaries for the signed-in user's dataset.
     * An owned dataset with no completed runs returns an empty JSON array.
     */
    @GetMapping("/{datasetId}/runs")
    public ResponseEntity<?> listRuns(@PathVariable Long datasetId) {
        Long userId = currentUserHelper.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Please log in to view run history."));
        }

        if (datasetId == null || datasetId <= 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid dataset ID."));
        }

        var runs = validationRunService.listCompletedRunsForUser(datasetId, userId);
        if (runs.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", DATASET_NOT_FOUND));
        }

        List<RunHistoryItem> history = runs.get();
        return ResponseEntity.ok(history);
    }

    /**
     * POST /api/datasets/{datasetId}/runs
     *
     * Executes the fixed supported rule types synchronously and returns the
     * completed report. Foreign-key references are ownership-checked server-side.
     */
    @PostMapping("/{datasetId}/runs")
    public ResponseEntity<?> startRun(@PathVariable Long datasetId) {
        Long userId = currentUserHelper.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Please log in to validate this dataset."));
        }

        if (datasetId == null || datasetId <= 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid dataset ID."));
        }

        Optional<ValidationRunPreparation> preparation;
        try {
            preparation = validationRunService.prepareRunForUser(datasetId, userId);
        } catch (NoActiveRulesException | EmptyDatasetException | UnsupportedRuleTypesException
                 | ReferencedDatasetNotAvailableException exception) {
            return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
        } catch (RawDatasetNotAvailableException exception) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "The stored CSV data is not available. Please upload the CSV again."));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
        }

        if (preparation.isEmpty()) {
            auditService.record(userId, null, AuditAction.ACCESS_DENIED, "run checks on dataset " + datasetId);
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", DATASET_NOT_FOUND));
        }

        Long runId = preparation.get().run().runId();
        try {
            CompletedRunResponse completed = validationRunService.executePreparedRunForUser(
                    preparation.get(), userId);
            auditService.record(userId, datasetId, AuditAction.RUN_COMPLETED, "run " + runId
                    + ", score " + completed.score() + ", " + completed.totalRows() + " rows");
            return ResponseEntity.ok(completed);
        } catch (RuntimeException exception) {
            // Keep exception types and stack frames for server-side diagnosis,
            // but redact messages because SQL exceptions may include CSV values.
            // The executePreparedRunForUser transaction has rolled back before
            // this catch is reached, so the status update runs separately.
            logger.error(
                    "event=validation_run_execution_failed runId={} datasetId={} userId={} stage=execution",
                    runId,
                    datasetId,
                    userId,
                    SafeLogThrowable.withoutMessages(exception)
            );

            // Mark the already-created run as FAILED in a separate transaction.
            // Keep the client response generic even if this status update fails.
            try {
                boolean markedFailed = validationRunService.failRunForUser(runId, userId);
                if (!markedFailed) {
                    logger.error(
                            "event=validation_run_status_update_not_applied runId={} datasetId={} userId={} expectedStatus=RUNNING",
                            runId,
                            datasetId,
                            userId
                    );
                }
            } catch (RuntimeException statusException) {
                logger.error(
                        "event=validation_run_status_update_failed runId={} datasetId={} userId={} stage=mark_failed",
                        runId,
                        datasetId,
                        userId,
                        SafeLogThrowable.withoutMessages(statusException)
                );
            }

            auditService.record(userId, datasetId, AuditAction.RUN_FAILED, "run " + runId);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "The validation run could not be completed. Please try again."));
        }
    }
}
