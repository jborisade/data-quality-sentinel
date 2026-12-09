package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.model.CompletedRunResponse;
import com.hackcamp.data_quality_sentinel.model.RuleResultSummary;
import com.hackcamp.data_quality_sentinel.model.RunReportLookup;
import com.hackcamp.data_quality_sentinel.model.RunStatus;
import com.hackcamp.data_quality_sentinel.repository.ValidationRunRepository;
import com.hackcamp.data_quality_sentinel.service.ValidationRunService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RunReportServiceTests {

    @Test
    void returnsFullSavedReportForCompletedRunOwnedByUser() {
        FakeRepository repository = new FakeRepository();
        repository.status = Optional.of(RunStatus.COMPLETED);
        repository.report = Optional.of(report());

        RunReportLookup lookup = service(repository).getRunReportForUser(42L, 7L).orElseThrow();

        assertEquals(RunStatus.COMPLETED, lookup.status());
        assertEquals(report(), lookup.report());
        assertTrue(repository.statusLookupCalled);
        assertTrue(repository.reportLookupCalled);
    }

    @Test
    void returnsRunningStatusWithoutTryingToLoadAReport() {
        FakeRepository repository = new FakeRepository();
        repository.status = Optional.of(RunStatus.RUNNING);

        RunReportLookup lookup = service(repository).getRunReportForUser(42L, 7L).orElseThrow();

        assertEquals(RunStatus.RUNNING, lookup.status());
        assertNull(lookup.report());
        assertFalse(repository.reportLookupCalled);
    }

    @Test
    void returnsFailedStatusWithoutTryingToLoadAReport() {
        FakeRepository repository = new FakeRepository();
        repository.status = Optional.of(RunStatus.FAILED);

        RunReportLookup lookup = service(repository).getRunReportForUser(42L, 7L).orElseThrow();

        assertEquals(RunStatus.FAILED, lookup.status());
        assertNull(lookup.report());
        assertFalse(repository.reportLookupCalled);
    }

    @Test
    void hidesMissingAndNonOwnedRuns() {
        FakeRepository repository = new FakeRepository();

        assertTrue(service(repository).getRunReportForUser(42L, 7L).isEmpty());
        assertFalse(repository.reportLookupCalled);
    }

    @Test
    void rejectsInvalidIdentifiersWithoutQueryingRepository() {
        FakeRepository repository = new FakeRepository();
        ValidationRunService service = service(repository);

        assertTrue(service.getRunReportForUser(0L, 7L).isEmpty());
        assertTrue(service.getRunReportForUser(42L, null).isEmpty());
        assertFalse(repository.statusLookupCalled);
    }

    private static CompletedRunResponse report() {
        return new CompletedRunResponse(
                42L,
                12L,
                Instant.parse("2026-12-07T10:00:00Z"),
                Instant.parse("2026-12-07T10:00:02Z"),
                RunStatus.COMPLETED,
                new BigDecimal("92.50"),
                100,
                92,
                8,
                List.of(new RuleResultSummary(3L, "NOT_NULL", "email", 96, 4))
        );
    }

    private static ValidationRunService service(FakeRepository repository) {
        // The report lookup only needs the run repository in these focused tests.
        return new ValidationRunService(repository, null, null, null, null);
    }

    private static final class FakeRepository extends ValidationRunRepository {
        private Optional<RunStatus> status = Optional.empty();
        private Optional<CompletedRunResponse> report = Optional.empty();
        private boolean statusLookupCalled;
        private boolean reportLookupCalled;

        private FakeRepository() {
            super(null);
        }

        @Override
        public Optional<RunStatus> findRunStatusForUser(Long runId, Long userId) {
            statusLookupCalled = true;
            if (!Long.valueOf(42L).equals(runId) || !Long.valueOf(7L).equals(userId)) {
                return Optional.empty();
            }
            return status;
        }

        @Override
        public Optional<CompletedRunResponse> findCompletedRunForUser(Long runId, Long userId) {
            reportLookupCalled = true;
            return report;
        }
    }
}
