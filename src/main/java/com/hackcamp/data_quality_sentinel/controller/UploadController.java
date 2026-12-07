package com.hackcamp.data_quality_sentinel.controller;

import com.hackcamp.data_quality_sentinel.repository.RunRepository;
import com.hackcamp.data_quality_sentinel.repository.RejectedRowRepository;
import com.hackcamp.data_quality_sentinel.security.CurrentUserHelper;
import com.hackcamp.data_quality_sentinel.service.CsvData;
import com.hackcamp.data_quality_sentinel.service.CsvImportService;
import com.hackcamp.data_quality_sentinel.service.DatasetService;
import com.hackcamp.data_quality_sentinel.service.UploadJob;
import com.hackcamp.data_quality_sentinel.service.UploadJobService;
import com.hackcamp.data_quality_sentinel.validation.RejectedRow;
import com.hackcamp.data_quality_sentinel.validation.RejectedRowService;
import com.hackcamp.data_quality_sentinel.validation.ValidationResult;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/datasets")
public class UploadController {

    private static final long MAX_FILE_SIZE = 5L * 1024 * 1024;

    private final CsvImportService csvImportService;
    private final DatasetService datasetService;
    private final RunRepository runRepository;
    private final RejectedRowRepository rejectedRowRepository;
    private final RejectedRowService rejectedRowService;
    private final UploadJobService uploadJobService;
    private final CurrentUserHelper currentUserHelper;

    public UploadController(
            CsvImportService csvImportService,
            DatasetService datasetService,
            RunRepository runRepository,
            RejectedRowRepository rejectedRowRepository,
            UploadJobService uploadJobService,
            CurrentUserHelper currentUserHelper) {

        this.csvImportService = csvImportService;
        this.datasetService = datasetService;
        this.runRepository = runRepository;
        this.rejectedRowRepository = rejectedRowRepository;
        this.uploadJobService = uploadJobService;
        this.currentUserHelper = currentUserHelper;

        this.rejectedRowService = new RejectedRowService();
    }

    @PostMapping("/upload")
    public ResponseEntity<?> uploadCsv(
            @RequestParam("file") MultipartFile file) {

        try {
            Long userId = currentUserHelper.getCurrentUserId();

            if (userId == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body("You must be logged in to upload a CSV file.");
            }

            if (file == null || file.isEmpty()) {
                return ResponseEntity.badRequest()
                        .body("Please upload a CSV file.");
            }

            if (file.getSize() > MAX_FILE_SIZE) {
                return ResponseEntity.badRequest()
                        .body("File cannot be larger than 5 MB.");
            }

            String suppliedName = file.getOriginalFilename();

            if (suppliedName == null ||
                    !suppliedName.toLowerCase(Locale.ROOT).endsWith(".csv")) {
                return ResponseEntity.badRequest()
                        .body("Only CSV files are allowed.");
            }

            // Remove any directory information from the supplied filename.
            String filename = suppliedName.replace('\\', '/');
            filename = filename.substring(filename.lastIndexOf('/') + 1);

            if (filename.isBlank()) {
                return ResponseEntity.badRequest()
                        .body("Invalid filename.");
            }

            byte[] fileBytes = file.getBytes();

            String content = new String(
                    fileBytes,
                    StandardCharsets.UTF_8
            );

            if (!Arrays.equals(
                    fileBytes,
                    content.getBytes(StandardCharsets.UTF_8))) {
                return ResponseEntity.badRequest()
                        .body("File must contain valid UTF-8 text.");
            }

            if (content.indexOf('\0') >= 0) {
                return ResponseEntity.badRequest()
                        .body("File contains invalid binary content.");
            }

            String fileHash = calculateSha256(fileBytes);

            UploadJob job = new UploadJob(
                    userId,
                    filename,
                    fileBytes
            );

            boolean accepted = uploadJobService.submitJob(
                    job,
                    submittedJob -> processUpload(submittedJob, fileHash)
            );

            if (!accepted) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body("You already have an upload queued or running.");
            }

            return ResponseEntity.accepted().body(Map.of(
                    "message", "CSV upload accepted for background processing.",
                    "jobId", job.getJobId(),
                    "status", "QUEUED"
            ));

        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Unable to read the uploaded file.");

        } catch (NoSuchAlgorithmException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Unable to calculate file hash.");

        } catch (Exception e) {
            e.printStackTrace();

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Unable to submit the upload job.");
        }
    }

    private void processUpload(
            UploadJob job,
            String fileHash) {

        Long runId = null;

        try {
            // Validate and clean the CSV in the background.
            ValidationResult validationResult =
                    csvImportService.validateCsv(job.getFileBytes());

            CsvData csvData = new CsvData(
                    validationResult.headers,
                    validationResult.validData,
                    validationResult.validRowNumbers
            );

            // Save dataset metadata and import valid rows.
            Long datasetId = datasetService.importDataset(
                    job.getUserId(),
                    job.getFilename(),
                    fileHash,
                    csvData
            );

            // Create validation run.
            runId = runRepository.createRun(datasetId);

            // Collect and save rejected rows.
            List<RejectedRow> rejectedRows =
                    rejectedRowService.collectBrokenRows(validationResult);

            if (!rejectedRows.isEmpty()) {
                rejectedRowRepository.saveRejectedRows(
                        runId,
                        datasetId,
                        rejectedRows
                );
            }

            // Mark the validation run as completed.
            runRepository.completeRun(
                    runId,
                    validationResult.totalRows,
                    validationResult.validRows,
                    validationResult.brokenRows
            );

        } catch (Exception e) {

            if (runId != null) {
                try {
                    runRepository.failRun(runId);
                } catch (Exception failureException) {
                    e.addSuppressed(failureException);
                }
            }

            throw new RuntimeException(
                    "Background CSV processing failed.",
                    e
            );
        }
    }

    @GetMapping("/jobs/{jobId}")
    public ResponseEntity<?> getJobStatus(
            @PathVariable String jobId) {

        Long userId = currentUserHelper.getCurrentUserId();

        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body("You must be logged in.");
        }

        UploadJobService.JobStatus status =
                uploadJobService.getJobStatus(jobId);

        if (status == null || !status.userId().equals(userId)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body("Upload job not found.");
        }

        return ResponseEntity.ok(Map.of(
                "jobId", status.jobId(),
                "status", status.status(),
                "message", status.message(),
                "submittedAt", status.submittedAt().toString(),
                "startedAt", status.startedAt() == null
                        ? ""
                        : status.startedAt().toString(),
                "completedAt", status.completedAt() == null
                        ? ""
                        : status.completedAt().toString()
        ));
    }

    private String calculateSha256(byte[] fileBytes)
            throws NoSuchAlgorithmException {

        MessageDigest digest = MessageDigest.getInstance("SHA-256");

        byte[] hashBytes = digest.digest(fileBytes);

        return HexFormat.of().formatHex(hashBytes);
    }
}