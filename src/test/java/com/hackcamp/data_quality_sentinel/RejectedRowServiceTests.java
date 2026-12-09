package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.model.RejectedEntry;
import com.hackcamp.data_quality_sentinel.model.RejectedPageResponse;
import com.hackcamp.data_quality_sentinel.repository.ValidationRunRepository;
import com.hackcamp.data_quality_sentinel.service.RejectedRowService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RejectedRowServiceTests {

    @Test
    void returnsOnlyTheRequestedPageAndCountsRowRuleEntries() {
        FakeRepository repository = new FakeRepository();
        repository.ownedCompleted = true;
        repository.total = 125;
        repository.rows = List.of(
                new RejectedEntry(61L, 4L, "email", "bad", "Invalid email"),
                new RejectedEntry(61L, 5L, "age", "-2", "Below minimum")
        );

        RejectedPageResponse response = new RejectedRowService(repository)
                .getRejectedEntriesForUser(91L, 7L, 2, 50).orElseThrow();

        assertEquals(91L, response.runId());
        assertEquals(2, response.page());
        assertEquals(50, response.pageSize());
        assertEquals(125L, response.total());
        assertEquals(2, response.rows().size());
        assertEquals(61L, response.rows().get(0).rowNumber());
        assertEquals(response.rows().get(0).rowNumber(), response.rows().get(1).rowNumber());
        assertEquals(50L, repository.requestedOffset);
        assertEquals(50, repository.requestedPageSize);
    }

    @Test
    void doesNotCountOrReadEntriesForUnownedOrIncompleteRuns() {
        FakeRepository repository = new FakeRepository();

        Optional<RejectedPageResponse> result = new RejectedRowService(repository)
                .getRejectedEntriesForUser(91L, 7L, 1, 50);

        assertTrue(result.isEmpty());
        assertFalse(repository.countCalled);
        assertFalse(repository.pageCalled);
    }

    @Test
    void outOfRangePageReturnsEmptyRowsWithoutQueryingTheDatabasePage() {
        FakeRepository repository = new FakeRepository();
        repository.ownedCompleted = true;
        repository.total = 20;

        RejectedPageResponse response = new RejectedRowService(repository)
                .getRejectedEntriesForUser(91L, 7L, 3, 10).orElseThrow();

        assertEquals(20L, response.total());
        assertTrue(response.rows().isEmpty());
        assertFalse(repository.pageCalled);
    }

    @Test
    void rejectsInvalidPageAndPageSize() {
        RejectedRowService service = new RejectedRowService(new FakeRepository());

        assertThrows(IllegalArgumentException.class,
                () -> service.getRejectedEntriesForUser(91L, 7L, 0, 50));
        assertThrows(IllegalArgumentException.class,
                () -> service.getRejectedEntriesForUser(91L, 7L, 1, 101));
    }

    private static final class FakeRepository extends ValidationRunRepository {
        private boolean ownedCompleted;
        private boolean countCalled;
        private boolean pageCalled;
        private long total;
        private long requestedOffset = -1;
        private int requestedPageSize;
        private List<RejectedEntry> rows = List.of();

        private FakeRepository() {
            super(null);
        }

        @Override
        public boolean runIsOwnedAndCompleted(Long runId, Long userId) {
            return ownedCompleted && Long.valueOf(91L).equals(runId) && Long.valueOf(7L).equals(userId);
        }

        @Override
        public long countRejectedEntriesForUser(Long runId, Long userId) {
            countCalled = true;
            return total;
        }

        @Override
        public List<RejectedEntry> findRejectedEntriesForUser(
                Long runId, Long userId, int pageSize, long offset) {
            pageCalled = true;
            requestedPageSize = pageSize;
            requestedOffset = offset;
            return rows;
        }
    }
}
