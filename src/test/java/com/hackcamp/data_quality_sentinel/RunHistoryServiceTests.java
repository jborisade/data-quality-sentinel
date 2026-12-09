package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.model.RunHistoryItem;
import com.hackcamp.data_quality_sentinel.repository.ValidationRunRepository;
import com.hackcamp.data_quality_sentinel.service.ValidationRunService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RunHistoryServiceTests {

    @Test
    void returnsCompletedHistoryForAnOwnedDataset() {
        FakeRunRepository repository = new FakeRunRepository();
        repository.owned = true;
        repository.history = List.of(
                new RunHistoryItem(42L, Instant.parse("2026-12-07T10:00:00Z"), new BigDecimal("92.50")),
                new RunHistoryItem(41L, Instant.parse("2026-12-06T10:00:00Z"), new BigDecimal("81.25"))
        );

        var result = service(repository).listCompletedRunsForUser(12L, 7L);

        assertTrue(result.isPresent());
        assertEquals(repository.history, result.orElseThrow());
        assertTrue(repository.historyQueryCalled);
    }

    @Test
    void returnsEmptyOptionalForDatasetNotOwnedByUser() {
        FakeRunRepository repository = new FakeRunRepository();

        var result = service(repository).listCompletedRunsForUser(12L, 7L);

        assertTrue(result.isEmpty());
        assertFalse(repository.historyQueryCalled);
    }

    @Test
    void returnsEmptyListWhenOwnedDatasetHasNoCompletedRuns() {
        FakeRunRepository repository = new FakeRunRepository();
        repository.owned = true;

        var result = service(repository).listCompletedRunsForUser(12L, 7L);

        assertTrue(result.isPresent());
        assertEquals(List.of(), result.orElseThrow());
        assertTrue(repository.historyQueryCalled);
    }

    @Test
    void rejectsInvalidIdentifiersWithoutQueryingRepository() {
        FakeRunRepository repository = new FakeRunRepository();

        assertTrue(service(repository).listCompletedRunsForUser(0L, 7L).isEmpty());
        assertTrue(service(repository).listCompletedRunsForUser(12L, null).isEmpty());
        assertFalse(repository.historyQueryCalled);
    }

    private static ValidationRunService service(FakeRunRepository repository) {
        // The history method uses only the run repository. Other collaborators
        // are null here so these focused tests do not need a database or Spring.
        return new ValidationRunService(repository, null, null, null, null);
    }

    private static final class FakeRunRepository extends ValidationRunRepository {
        private boolean owned;
        private boolean historyQueryCalled;
        private List<RunHistoryItem> history = List.of();

        private FakeRunRepository() {
            super(null);
        }

        @Override
        public boolean datasetBelongsToUser(Long datasetId, Long userId) {
            return owned && Long.valueOf(12L).equals(datasetId) && Long.valueOf(7L).equals(userId);
        }

        @Override
        public List<RunHistoryItem> findCompletedRunsForDatasetAndUser(Long datasetId, Long userId) {
            historyQueryCalled = true;
            return history;
        }
    }
}
