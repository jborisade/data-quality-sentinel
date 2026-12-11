package com.hackcamp.data_quality_sentinel.controller;

import com.hackcamp.data_quality_sentinel.model.AuditAction;
import com.hackcamp.data_quality_sentinel.service.AuditService;
import com.hackcamp.data_quality_sentinel.logging.SafeLogThrowable;
import com.hackcamp.data_quality_sentinel.model.DatasetSummary;
import com.hackcamp.data_quality_sentinel.security.CurrentUserHelper;
import com.hackcamp.data_quality_sentinel.service.CsvData;
import com.hackcamp.data_quality_sentinel.service.CsvImportService;
import com.hackcamp.data_quality_sentinel.service.DatasetService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
import java.util.Map;

@RestController
@RequestMapping("/api/datasets")
public class UploadController {

    private static final Logger logger = LoggerFactory.getLogger(UploadController.class);
    private static final long MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L;
    private static final int MAX_FILENAME_LENGTH = 255;
    private static final String GENERIC_UPLOAD_ERROR = "CSV upload failed. Please try again.";

    private final CsvImportService csvImportService;
    private final DatasetService datasetService;
    private final CurrentUserHelper currentUserHelper;
    private final AuditService auditService;

    public UploadController(
            CsvImportService csvImportService,
            DatasetService datasetService,
            CurrentUserHelper currentUserHelper,
            AuditService auditService) {

        this.csvImportService = csvImportService;
        this.datasetService = datasetService;
        this.currentUserHelper = currentUserHelper;
        this.auditService = auditService;
    }

    /**
     * Lists datasets belonging to the currently signed-in user. The user ID
     * is obtained from the server-side session, never from the browser.
     */
    @GetMapping
    public ResponseEntity<?> listDatasets() {
        Long userId = currentUserHelper.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Please log in to view your datasets."));
        }

        List<DatasetSummary> datasets = datasetService.listDatasetsForUser(userId);
        return ResponseEntity.ok(datasets);
    }

    @PostMapping
    public ResponseEntity<?> uploadCsv(
            @RequestParam(value = "file", required = false) MultipartFile file) {

        Long userId = null;
        long fileSizeBytes = safeFileSize(file);
        String stage = "user_resolution";

        try {
            // Resolve ownership from the authenticated server-side session.
            // Never accept a user ID supplied by the upload request.
            userId = currentUserHelper.getCurrentUserId();
            if (userId == null) {
                logRejection(userId, fileSizeBytes, "unauthenticated_user");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "Please log in before uploading a dataset."));
            }

            // A missing multipart field is allowed through argument binding so
            // it can be logged consistently here instead of being rejected first.
            if (file == null) {
                logRejection(userId, -1L, "missing_file");
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Please upload a CSV file."));
            }

            fileSizeBytes = safeFileSize(file);

            // 1. Check that a file was uploaded.
            if (file.isEmpty()) {
                logRejection(userId, fileSizeBytes, "empty_file");
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Please upload a CSV file."));
            }

            // 2. Enforce the 5 MB file-size limit.
            if (fileSizeBytes > MAX_FILE_SIZE_BYTES) {
                logRejection(userId, fileSizeBytes, "file_size_exceeded");
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "File cannot be larger than 5 MB."));
            }

            // 3. Normalise the client-supplied filename before checking its
            // length or extension. Some clients send a full local path rather
            // than just the filename. The normalised base name is the only name
            // stored in the datasets table and returned to the browser.
            String filename = normaliseFilename(file.getOriginalFilename());
            if (filename == null || filename.isBlank()) {
                logRejection(userId, fileSizeBytes, "empty_filename");
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Filename must not be empty."));
            }

            // The schema defines datasets.filename as VARCHAR(255). Count
            // Unicode code points to match database character-length semantics.
            if (filename.codePointCount(0, filename.length()) > MAX_FILENAME_LENGTH) {
                logRejection(userId, fileSizeBytes, "filename_too_long");
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Filename cannot exceed 255 characters."));
            }

            String lowercaseFilename = filename.toLowerCase(java.util.Locale.ROOT);
            if (!lowercaseFilename.endsWith(".csv")) {
                logRejection(userId, fileSizeBytes, "invalid_file_extension");
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Only CSV files are allowed."));
            }

            // A filename such as ".csv" has a valid extension but no actual
            // name. Check the stem separately so whitespace-only stems are
            // rejected as well (for example, "   .csv").
            String filenameStem = filename.substring(0, filename.length() - ".csv".length());
            if (filenameStem.isBlank()) {
                logRejection(userId, fileSizeBytes, "filename_missing_stem");
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Filename must contain a name before the .csv extension."));
            }

            // 4. Read and validate the file contents. Content is used only in
            // memory and is never included in any log statement.
            stage = "file_read";
            byte[] fileBytes = file.getBytes();

            String content = new String(fileBytes, StandardCharsets.UTF_8);
            if (!Arrays.equals(fileBytes, content.getBytes(StandardCharsets.UTF_8))) {
                logRejection(userId, fileSizeBytes, "invalid_utf8_encoding");
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "File must contain valid UTF-8 text."));
            }

            if (content.indexOf('\0') >= 0) {
                logRejection(userId, fileSizeBytes, "binary_content_detected");
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "File contains invalid binary content."));
            }

            // 5. Calculate the SHA-256 file hash.
            stage = "file_hash";
            String fileHash = calculateSha256(fileBytes);

            // 6. Parse and validate the CSV. Validation exceptions use fixed,
            // safe client messages below; exception details are not logged.
            stage = "csv_parse";
            CsvData csvData = csvImportService.readCsv(file);

            // 7. Save dataset metadata and import its contents.
            stage = "dataset_import";
            Long datasetId = datasetService.importDataset(
                    userId,
                    filename,
                    fileHash,
                    csvData
            );

            auditService.record(userId, datasetId, AuditAction.DATASET_UPLOADED,
                    "file " + filename + ", " + csvData.getRows().size() + " rows");

            // 8. Return the existing successful-upload response shape.
            return ResponseEntity.ok(Map.of(
                    "message", "CSV uploaded successfully.",
                    "id", datasetId,
                    "name", filename,
                    "filename", filename,
                    "fileHash", fileHash,
                    "rowCount", csvData.getRows().size(),
                    "columnCount", csvData.getHeaders().size(),
                    "headers", csvData.getHeaders()
            ));

        } catch (CsvImportService.HeaderValidationException e) {
            // Header-validation messages are fixed by CsvImportService and do
            // not contain submitted header text, so they are safe to return.
            logRejection(userId, fileSizeBytes, "csv_header_validation_error");
            return ResponseEntity.badRequest()
                    .body(Map.of("error", e.getMessage()));

        } catch (IllegalArgumentException e) {
            // Validation failures are expected rejections. Do not log
            // e.getMessage(): a future parser message could include data.
            String rejectionReason = switch (stage) {
                case "csv_parse" -> "csv_validation_error";
                case "dataset_import" -> "dataset_import_validation_error";
                default -> "upload_validation_error";
            };
            logRejection(userId, fileSizeBytes, rejectionReason);
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "CSV validation failed. Please check the file format and try again."));

        } catch (IOException e) {
            if ("csv_parse".equals(stage)) {
                // Keep the existing 500 status for parser/read IO failures while
                // recording the rejection reason without exposing parser text.
                logRejection(userId, fileSizeBytes, "csv_parsing_error");
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                        .body(Map.of("error", "Unable to read the uploaded file."));
            }

            logUnexpectedUploadError(userId, fileSizeBytes, stage, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", GENERIC_UPLOAD_ERROR));

        } catch (NoSuchAlgorithmException e) {
            logUnexpectedUploadError(userId, fileSizeBytes, stage, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", GENERIC_UPLOAD_ERROR));

        } catch (Exception e) {
            // This includes unexpected import/database failures. Stack frames and
            // exception types are logged, but exception messages are redacted to
            // prevent SQL/parser messages from containing uploaded CSV values.
            logUnexpectedUploadError(userId, fileSizeBytes, stage, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", GENERIC_UPLOAD_ERROR));
        }
    }


    /**
     * Calculates a SHA-256 fingerprint for the uploaded file bytes.
     * The hexadecimal result is stored with the dataset metadata.
     */
    private static String calculateSha256(byte[] fileBytes)
            throws NoSuchAlgorithmException {

        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(fileBytes);
        return HexFormat.of().formatHex(hash);
    }

    /**
     * Returns a trimmed base filename, accepting either Windows or Unix path
     * separators. A null input remains null so the caller can log a rejection.
     * The submitted path itself is never persisted or logged.
     */
    private static String normaliseFilename(String submittedFilename) {
        if (submittedFilename == null) {
            return null;
        }

        int lastForwardSlash = submittedFilename.lastIndexOf('/');
        int lastBackslash = submittedFilename.lastIndexOf('\\');
        int lastSeparator = Math.max(lastForwardSlash, lastBackslash);
        String baseFilename = submittedFilename.substring(lastSeparator + 1);
        return baseFilename.strip();
    }

    private void logRejection(Long userId, long fileSizeBytes, String reason) {
        logger.warn(
                "event=upload_rejected userId={} reason={} fileSizeBytes={}",
                userId == null ? "unknown" : userId,
                reason,
                fileSizeBytes
        );
    }

    private void logUnexpectedUploadError(
            Long userId,
            long fileSizeBytes,
            String stage,
            Exception exception) {

        logger.error(
                "event=upload_failed userId={} fileSizeBytes={} stage={} exceptionType={} (sanitised stack trace follows)",
                userId == null ? "unknown" : userId,
                fileSizeBytes,
                stage,
                exception.getClass().getName(),
                SafeLogThrowable.withoutMessages(exception)
        );
    }

    /**
     * Multipart implementations should always provide a size, but returning -1
     * keeps logging safe if the file reference or its size is unavailable.
     */
    private long safeFileSize(MultipartFile file) {
        if (file == null) {
            return -1L;
        }
        try {
            return file.getSize();
        } catch (RuntimeException ignored) {
            return -1L;
        }
    }

}
