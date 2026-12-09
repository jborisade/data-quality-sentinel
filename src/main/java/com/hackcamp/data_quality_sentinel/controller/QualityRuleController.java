package com.hackcamp.data_quality_sentinel.controller;

import com.hackcamp.data_quality_sentinel.model.QualityRule;
import com.hackcamp.data_quality_sentinel.model.RuleCreateRequest;
import com.hackcamp.data_quality_sentinel.security.CurrentUserHelper;
import com.hackcamp.data_quality_sentinel.service.QualityRuleService;
import com.hackcamp.data_quality_sentinel.service.ReferencedDatasetNotAvailableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** HTTP endpoints for creating, listing and archiving quality-rule definitions. */
@RestController
@RequestMapping("/api")
public class QualityRuleController {

    private static final String DATASET_NOT_FOUND =
            "Dataset not found or you do not have access to it.";

    private final QualityRuleService qualityRuleService;
    private final CurrentUserHelper currentUserHelper;

    public QualityRuleController(
            QualityRuleService qualityRuleService,
            CurrentUserHelper currentUserHelper) {
        this.qualityRuleService = qualityRuleService;
        this.currentUserHelper = currentUserHelper;
    }

    /** GET /api/datasets/{datasetId}/rules */
    @GetMapping("/datasets/{datasetId}/rules")
    public ResponseEntity<?> listRules(@PathVariable Long datasetId) {
        Long userId = currentUserHelper.getCurrentUserId();
        if (userId == null) {
            return unauthorized();
        }
        if (!isPositiveId(datasetId)) {
            return badRequest("Invalid dataset ID.");
        }

        Optional<List<QualityRule>> rules =
                qualityRuleService.listRulesForUser(datasetId, userId);
        if (rules.isEmpty()) {
            return notFound(DATASET_NOT_FOUND);
        }

        return ResponseEntity.ok(rules.get());
    }

    /** POST /api/datasets/{datasetId}/rules */
    @PostMapping("/datasets/{datasetId}/rules")
    public ResponseEntity<?> createRule(
            @PathVariable Long datasetId,
            @RequestBody(required = false) RuleCreateRequest request) {

        Long userId = currentUserHelper.getCurrentUserId();
        if (userId == null) {
            return unauthorized();
        }
        if (!isPositiveId(datasetId)) {
            return badRequest("Invalid dataset ID.");
        }

        try {
            Optional<QualityRule> created =
                    qualityRuleService.createRuleForUser(datasetId, userId, request);
            if (created.isEmpty()) {
                return notFound(DATASET_NOT_FOUND);
            }
            return ResponseEntity.status(HttpStatus.CREATED).body(created.get());
        } catch (ReferencedDatasetNotAvailableException exception) {
            return notFound(exception.getMessage());
        } catch (IllegalArgumentException exception) {
            return badRequest(exception.getMessage());
        }
    }

    /** DELETE /api/rules/{ruleId} */
    @DeleteMapping("/rules/{ruleId}")
    public ResponseEntity<?> deleteRule(@PathVariable Long ruleId) {
        Long userId = currentUserHelper.getCurrentUserId();
        if (userId == null) {
            return unauthorized();
        }
        if (!isPositiveId(ruleId)) {
            return badRequest("Invalid rule ID.");
        }
        if (!qualityRuleService.deleteRuleForUser(ruleId, userId)) {
            return notFound("Rule not found or you do not have access to it.");
        }
        return ResponseEntity.noContent().build();
    }

    private static boolean isPositiveId(Long id) {
        return id != null && id > 0;
    }

    private static ResponseEntity<Map<String, String>> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("error", "Please log in to manage quality rules."));
    }

    private static ResponseEntity<Map<String, String>> badRequest(String message) {
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }

    private static ResponseEntity<Map<String, String>> notFound(String message) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", message));
    }
}
