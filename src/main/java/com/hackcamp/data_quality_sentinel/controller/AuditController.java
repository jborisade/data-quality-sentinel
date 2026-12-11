package com.hackcamp.data_quality_sentinel.controller;

import com.hackcamp.data_quality_sentinel.security.CurrentUserHelper;
import com.hackcamp.data_quality_sentinel.service.AuditService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** This class will show users their own recent activity (e.g., GET /api/me/activity). */
@RestController
public class AuditController {

    private final AuditService auditService;
    private final CurrentUserHelper currentUserHelper;

    public AuditController(AuditService auditService, CurrentUserHelper currentUserHelper) {
        this.auditService = auditService;
        this.currentUserHelper = currentUserHelper;
    }

    /** Last 50 lines of the signed-in user's own log; nobody can read someone else's. */
    @GetMapping("/api/me/activity")
    public ResponseEntity<?> myActivity() {
        Long userId = currentUserHelper.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Please log in to view your activity."));
        }
        return ResponseEntity.ok(auditService.recentForUser(userId));
    }
}
