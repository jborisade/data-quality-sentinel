package com.hackcamp.data_quality_sentinel.service;

import java.time.Instant;
import java.util.UUID;

public class UploadJob {

    private final String jobId;
    private final Long userId;
    private final String filename;
    private final byte[] fileBytes;
    private final Instant submittedAt;

    public UploadJob(Long userId, String filename, byte[] fileBytes) {
        this.jobId = UUID.randomUUID().toString();
        this.userId = userId;
        this.filename = filename;
        this.fileBytes = fileBytes.clone();
        this.submittedAt = Instant.now();
    }

    public String getJobId() {
        return jobId;
    }

    public Long getUserId() {
        return userId;
    }

    public String getFilename() {
        return filename;
    }

    public byte[] getFileBytes() {
        return fileBytes.clone();
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }
}