package com.hackcamp.data_quality_sentinel.controller;

import com.hackcamp.data_quality_sentinel.model.RejectedPageResponse;
import com.hackcamp.data_quality_sentinel.security.CurrentUserHelper;
import com.hackcamp.data_quality_sentinel.service.RejectedRowService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Optional;

/** Read-only, ownership-scoped endpoint for a completed run's rejected entries. */
@RestController
@RequestMapping("/api/runs")
public class RejectedRowController {

    private final RejectedRowService rejectedRowService;
    private final CurrentUserHelper currentUserHelper;

    public RejectedRowController(
            RejectedRowService rejectedRowService, CurrentUserHelper currentUserHelper) {
        this.rejectedRowService = rejectedRowService;
        this.currentUserHelper = currentUserHelper;
    }

    /** GET /api/runs/{runId}/rejected?page=1&pageSize=50 */
    @GetMapping("/{runId}/rejected")
    public ResponseEntity<?> getRejectedRows(
            @PathVariable Long runId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "50") int pageSize) {

        Long userId = currentUserHelper.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Please log in to view rejected rows."));
        }
        if (runId == null || runId <= 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid run ID."));
        }

        try {
            Optional<RejectedPageResponse> response = rejectedRowService
                    .getRejectedEntriesForUser(runId, userId, page, pageSize);
            if (response.isEmpty()) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("error", "Run not found or you do not have access to it."));
            }
            return ResponseEntity.ok(response.get());
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
        }
    }
}
