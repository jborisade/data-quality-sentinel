package com.hackcamp.data_quality_sentinel.service;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

@Service
public class UploadJobService {

    private static final Logger logger =
            LoggerFactory.getLogger(UploadJobService.class);

    private final ExecutorService executor =
            Executors.newFixedThreadPool(3);

    private final Set<Long> usersWithRunningJobs =
            ConcurrentHashMap.newKeySet();

    private final Map<String, JobStatus> jobStatuses =
            new ConcurrentHashMap<>();

    public boolean submitJob(
            UploadJob job,
            Consumer<UploadJob> processor) {

        Long userId = job.getUserId();

        // Only one active upload job per user.
        if (!usersWithRunningJobs.add(userId)) {
            return false;
        }

        Instant submittedAt = Instant.now();

        jobStatuses.put(
                job.getJobId(),
                new JobStatus(
                        job.getJobId(),
                        userId,
                        "QUEUED",
                        "Upload job is waiting to be processed.",
                        submittedAt,
                        null,
                        null
                )
        );

        try {
            executor.submit(() -> {

                Instant startedAt = Instant.now();

                jobStatuses.put(
                        job.getJobId(),
                        new JobStatus(
                                job.getJobId(),
                                userId,
                                "RUNNING",
                                "Upload job is being processed.",
                                submittedAt,
                                startedAt,
                                null
                        )
                );

                try {
                    logger.info(
                            "Starting upload job {} for user {}",
                            job.getJobId(),
                            userId
                    );

                    processor.accept(job);

                    jobStatuses.put(
                            job.getJobId(),
                            new JobStatus(
                                    job.getJobId(),
                                    userId,
                                    "COMPLETED",
                                    "Upload job completed successfully.",
                                    submittedAt,
                                    startedAt,
                                    Instant.now()
                            )
                    );

                    logger.info(
                            "Completed upload job {}",
                            job.getJobId()
                    );

                } catch (Exception e) {

                    logger.error(
                            "Upload job {} failed",
                            job.getJobId(),
                            e
                    );

                    jobStatuses.put(
                            job.getJobId(),
                            new JobStatus(
                                    job.getJobId(),
                                    userId,
                                    "FAILED",
                                    "Upload processing failed.",
                                    submittedAt,
                                    startedAt,
                                    Instant.now()
                            )
                    );

                } finally {
                    usersWithRunningJobs.remove(userId);
                }
            });

            return true;

        } catch (RejectedExecutionException e) {

            usersWithRunningJobs.remove(userId);

            jobStatuses.put(
                    job.getJobId(),
                    new JobStatus(
                            job.getJobId(),
                            userId,
                            "FAILED",
                            "Upload job could not be queued.",
                            submittedAt,
                            null,
                            Instant.now()
                    )
            );

            throw e;
        }
    }

    public boolean hasRunningJob(Long userId) {
        return usersWithRunningJobs.contains(userId);
    }

    public JobStatus getJobStatus(String jobId) {
        return jobStatuses.get(jobId);
    }

    public record JobStatus(
            String jobId,
            Long userId,
            String status,
            String message,
            Instant submittedAt,
            Instant startedAt,
            Instant completedAt
    ) {
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
    }
}