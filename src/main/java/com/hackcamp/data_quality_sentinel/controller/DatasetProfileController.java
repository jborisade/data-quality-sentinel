package com.hackcamp.data_quality_sentinel.controller;

import com.hackcamp.data_quality_sentinel.model.DatasetProfile;
import com.hackcamp.data_quality_sentinel.security.CurrentUserHelper;
import com.hackcamp.data_quality_sentinel.service.DatasetService;
import com.hackcamp.data_quality_sentinel.service.RawDatasetNotAvailableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Optional;

/** HTTP endpoint for owner-checked dataset metadata and column statistics. */
@RestController
@RequestMapping("/api/datasets")
public class DatasetProfileController {

    private final DatasetService datasetService;
    private final CurrentUserHelper currentUserHelper;

    public DatasetProfileController(
            DatasetService datasetService,
            CurrentUserHelper currentUserHelper) {
        this.datasetService = datasetService;
        this.currentUserHelper = currentUserHelper;
    }

    /** Returns dataset metadata and calculated column statistics. */
    @GetMapping("/{datasetId}/profile")
    public ResponseEntity<?> getDatasetProfile(@PathVariable Long datasetId) {
        Long userId = currentUserHelper.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Please log in to view this dataset profile."));
        }

        if (datasetId == null || datasetId <= 0) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Invalid dataset ID."));
        }

        try {
            Optional<DatasetProfile> profile = datasetService.getProfileForUser(datasetId, userId);
            if (profile.isEmpty()) {
                // Use the same response for a missing dataset and another user's dataset.
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("error", "Dataset not found or you do not have access to it."));
            }

            return ResponseEntity.ok(profile.get());
        } catch (RawDatasetNotAvailableException exception) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "The uploaded dataset data is not available for profiling. Please upload the CSV again."));
        }
    }
}
