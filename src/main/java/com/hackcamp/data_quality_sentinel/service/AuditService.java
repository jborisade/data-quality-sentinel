package com.hackcamp.data_quality_sentinel.service;

import com.hackcamp.data_quality_sentinel.model.AuditAction;
import com.hackcamp.data_quality_sentinel.model.AuditEntry;
import com.hackcamp.data_quality_sentinel.repository.AuditLogRepository;
import com.hackcamp.data_quality_sentinel.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/** This class will write who did what to the audit log (e.g., "user 3 archived rule 12"). */
@Service
public class AuditService {

    public static final int MAX_DETAILS_LENGTH = 500;
    public static final int MAX_ENTRIES_SHOWN = 50;

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final AuditLogRepository auditLogRepository;
    private final UserRepository userRepository;

    public AuditService(AuditLogRepository auditLogRepository, UserRepository userRepository) {
        this.auditLogRepository = auditLogRepository;
        this.userRepository = userRepository;
    }

    /**
     * Saves one line. datasetId must be a dataset that exists (or null);
     * put an unknown id in the details instead.
     */
    public void record(Long userId, Long datasetId, AuditAction action, String details) {
        try {
            auditLogRepository.insert(userId, datasetId, action.name(), cleanDetails(details));
        } catch (RuntimeException exception) {
            // A logging problem must never stop the user's upload or run.
            log.warn("Could not write audit log line {}: {}", action, exception.getMessage());
        }
    }

    /** Used at login time, when we only know the email typed in. */
    public void recordForEmail(String email, AuditAction action, String details) {
        Long userId = null;
        try {
            if (email != null) {
                userId = userRepository.findByEmail(AuthService.normalizeEmail(email))
                        .map(user -> user.getId()).orElse(null);
            }
        } catch (RuntimeException exception) {
            log.warn("Could not look up user for audit line {}", action);
        }
        // The email is masked so the log doesn't keep full personal data (UK GDPR).
        String who = "email " + maskEmail(email);
        record(userId, null, action, details == null ? who : who + ", " + details);
    }

    public List<AuditEntry> recentForUser(Long userId) {
        return auditLogRepository.findRecentForUser(userId, MAX_ENTRIES_SHOWN);
    }

    /** "anna.smith@example.com" becomes "an***@example.com". */
    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "(none)";
        }
        String text = email.strip().toLowerCase(Locale.ROOT);
        int at = text.indexOf('@');
        if (at < 0) {
            return text.length() <= 2 ? "***" : text.substring(0, 2) + "***";
        }
        String start = text.substring(0, Math.min(2, at));
        return cleanDetails(start + "***" + text.substring(at));
    }

    /** Removes line breaks and control characters (log injection) and cuts long text. */
    public static String cleanDetails(String details) {
        if (details == null) {
            return null;
        }
        StringBuilder safe = new StringBuilder();
        details.codePoints()
                .map(c -> Character.isISOControl(c) ? ' ' : c)
                .forEach(safe::appendCodePoint);
        String text = safe.toString().strip();
        return text.length() > MAX_DETAILS_LENGTH ? text.substring(0, MAX_DETAILS_LENGTH) + "..." : text;
    }
}
