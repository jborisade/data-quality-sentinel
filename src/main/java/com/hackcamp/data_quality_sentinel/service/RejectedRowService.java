package com.hackcamp.data_quality_sentinel.service;

import com.hackcamp.data_quality_sentinel.model.RejectedEntry;
import com.hackcamp.data_quality_sentinel.model.RejectedPageResponse;
import com.hackcamp.data_quality_sentinel.repository.ValidationRunRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/** Retrieves only the requested page of rejected entries for an owned run. */
@Service
public class RejectedRowService {

    public static final int DEFAULT_PAGE_SIZE = 50;
    public static final int MAX_PAGE_SIZE = 100;

    private final ValidationRunRepository runRepository;

    public RejectedRowService(ValidationRunRepository runRepository) {
        this.runRepository = runRepository;
    }

    @Transactional(readOnly = true)
    public Optional<RejectedPageResponse> getRejectedEntriesForUser(
            Long runId, Long userId, int page, int pageSize) {
        if (runId == null || runId <= 0 || userId == null || userId <= 0) {
            return Optional.empty();
        }
        if (page < 1) {
            throw new IllegalArgumentException("Page must be 1 or higher.");
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Page size must be between 1 and 100.");
        }

        // A run must be completed and owned by this user. The same ownership
        // predicate is repeated inside the count and page queries as defence
        // in depth, rather than trusting this first check alone.
        if (!runRepository.runIsOwnedAndCompleted(runId, userId)) {
            return Optional.empty();
        }

        long total = runRepository.countRejectedEntriesForUser(runId, userId);
        long offset = Math.multiplyExact((long) page - 1L, pageSize);
        List<RejectedEntry> rows = offset >= total
                ? List.of()
                : runRepository.findRejectedEntriesForUser(runId, userId, pageSize, offset);

        return Optional.of(new RejectedPageResponse(runId, page, pageSize, total, rows));
    }
}
