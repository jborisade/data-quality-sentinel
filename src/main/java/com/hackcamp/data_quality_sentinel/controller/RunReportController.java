package com.hackcamp.data_quality_sentinel.controller;

import com.hackcamp.data_quality_sentinel.model.RunReportLookup;
import com.hackcamp.data_quality_sentinel.model.RunStatus;
import com.hackcamp.data_quality_sentinel.security.CurrentUserHelper;
import com.hackcamp.data_quality_sentinel.service.ValidationRunService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Optional;

/** Read-only, ownership-scoped endpoint for a saved validation report. */
@RestController
@RequestMapping("/api/runs")
public class RunReportController {

    private final ValidationRunService validationRunService;
    private final CurrentUserHelper currentUserHelper;

    public RunReportController(
            ValidationRunService validationRunService,
            CurrentUserHelper currentUserHelper) {
        this.validationRunService = validationRunService;
        this.currentUserHelper = currentUserHelper;
    }

    /** GET /api/runs/{runId} */
    @GetMapping("/{runId}")
    public ResponseEntity<?> getRunReport(@PathVariable Long runId) {
        Long userId = currentUserHelper.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Please log in to view this report."));
        }

        if (runId == null || runId <= 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid run ID."));
        }

        Optional<RunReportLookup> lookup = validationRunService.getRunReportForUser(runId, userId);
        if (lookup.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Run not found or you do not have access to it."));
        }

        RunReportLookup result = lookup.orElseThrow();
        if (result.status() == RunStatus.RUNNING) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "This validation run is still running. Refresh the report when it finishes."));
        }
        if (result.status() == RunStatus.FAILED) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "This validation run failed, so no report is available."));
        }
        if (result.report() == null) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "The saved report could not be loaded. Please try again."));
        }

        return ResponseEntity.ok(result.report());
    }
}
