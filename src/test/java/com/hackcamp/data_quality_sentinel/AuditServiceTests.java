package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.model.AuditAction;
import com.hackcamp.data_quality_sentinel.model.AuditEntry;
import com.hackcamp.data_quality_sentinel.model.User;
import com.hackcamp.data_quality_sentinel.repository.AuditLogRepository;
import com.hackcamp.data_quality_sentinel.repository.UserRepository;
import com.hackcamp.data_quality_sentinel.service.AuditService;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks the audit log saves the right lines and keeps them safe (e.g., masked emails). */
class AuditServiceTests {

    private final FakeAuditRepository audit = new FakeAuditRepository();
    private final AuditService service = new AuditService(audit, new FakeUserRepository());

    @Test
    void recordsWhoDidWhat() {
        service.record(3L, 12L, AuditAction.RULE_CREATED, "rule 7: RANGE on age");
        assertEquals(1, audit.lines.size());
        assertEquals(List.of(3L, 12L, "RULE_CREATED", "rule 7: RANGE on age"), audit.lines.get(0));
    }

    @Test
    void loginLinesFindTheUserButMaskTheEmail() {
        service.recordForEmail("  Anna.Smith@Example.com ", AuditAction.LOGIN_SUCCESS, null);
        assertEquals(List.of(3L, "LOGIN_SUCCESS", "email an***@example.com"),
                List.of(audit.lines.get(0).get(0), audit.lines.get(0).get(2), audit.lines.get(0).get(3)));

        service.recordForEmail("nobody@example.com", AuditAction.LOGIN_FAILED, null);
        assertNull(audit.lines.get(1).get(0));
        assertEquals("email no***@example.com", audit.lines.get(1).get(3));
    }

    @Test
    void detailsCannotForgeExtraLinesOrFloodTheLog() {
        service.record(3L, null, AuditAction.DATASET_UPLOADED, "file a.csv\nLOGIN_SUCCESS admin");
        assertFalse(((String) audit.lines.get(0).get(3)).contains("\n"));

        service.record(3L, null, AuditAction.DATASET_UPLOADED, "x".repeat(5_000));
        assertEquals(AuditService.MAX_DETAILS_LENGTH + 3, ((String) audit.lines.get(1).get(3)).length());
    }

    @Test
    void aBrokenLogNeverBreaksTheUsersAction() {
        audit.broken = true;
        assertDoesNotThrow(() -> service.record(3L, null, AuditAction.RUN_COMPLETED, "run 1"));
    }

    @Test
    void usersOnlyReadTheirOwnLatest50Lines() {
        service.recentForUser(3L);
        assertEquals(3L, audit.askedUserId);
        assertEquals(50, audit.askedLimit);
    }

    @Test
    void maskEmailHandlesOddInput() {
        assertEquals("(none)", AuditService.maskEmail(null));
        assertEquals("a***@x.com", AuditService.maskEmail("a@x.com"));
        assertTrue(AuditService.maskEmail("not-an-email").endsWith("***"));
    }

    private static final class FakeAuditRepository extends AuditLogRepository {
        private final List<List<Object>> lines = new ArrayList<>();
        private boolean broken;
        private Long askedUserId;
        private int askedLimit;

        FakeAuditRepository() {
            super(null);
        }

        @Override
        public void insert(Long userId, Long datasetId, String action, String details) {
            if (broken) {
                throw new IllegalStateException("database down");
            }
            List<Object> line = new ArrayList<>();
            line.add(userId);
            line.add(datasetId);
            line.add(action);
            line.add(details);
            lines.add(line);
        }

        @Override
        public List<AuditEntry> findRecentForUser(Long userId, int limit) {
            askedUserId = userId;
            askedLimit = limit;
            return List.of();
        }
    }

    private static final class FakeUserRepository extends UserRepository {
        FakeUserRepository() {
            super(null);
        }

        @Override
        public Optional<User> findByEmail(String email) {
            return "anna.smith@example.com".equals(email)
                    ? Optional.of(new User(3L, email, "hash", null, null))
                    : Optional.empty();
        }
    }
}
