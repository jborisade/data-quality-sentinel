package com.hackcamp.data_quality_sentinel.controller;

import com.hackcamp.data_quality_sentinel.security.CurrentUserHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

import java.util.Map;

/**
 * Handles multipart binding and size failures raised by Spring before
 * UploadController is invoked, returning safe JSON responses without parsing
 * exception messages into logs or client responses.
 */
@RestControllerAdvice
public class UploadExceptionHandler {

    private static final Logger logger = LoggerFactory.getLogger(UploadExceptionHandler.class);
    private static final long CONFIGURED_MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L;

    private final CurrentUserHelper currentUserHelper;

    public UploadExceptionHandler(CurrentUserHelper currentUserHelper) {
        this.currentUserHelper = currentUserHelper;
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, String>> handleMaxUploadSizeExceeded(
            MaxUploadSizeExceededException exception) {

        String userId = resolveUserIdSafely();

        // Spring rejects the multipart request before a MultipartFile is
        // available, so the exact uploaded-file size is not reliably known.
        logger.warn(
                "event=upload_rejected userId={} reason=file_size_exceeded fileSizeBytes=-1 rejectionSource=multipart_resolver configuredLimitBytes={}",
                userId,
                CONFIGURED_MAX_FILE_SIZE_BYTES
        );

        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(Map.of("error", "File cannot be larger than 5 MB."));
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<Map<String, String>> handleMissingMultipartPart(
            MissingServletRequestPartException exception) {

        logger.warn(
                "event=upload_rejected userId={} reason=missing_file fileSizeBytes=-1 rejectionSource=multipart_binding",
                resolveUserIdSafely()
        );
        return ResponseEntity.badRequest()
                .body(Map.of("error", "Please upload a CSV file."));
    }

    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<Map<String, String>> handleMalformedMultipartRequest(
            MultipartException exception) {

        logger.warn(
                "event=upload_rejected userId={} reason=invalid_multipart_request fileSizeBytes=-1",
                resolveUserIdSafely()
        );
        return ResponseEntity.badRequest()
                .body(Map.of("error", "Unable to process the uploaded file. Please try again."));
    }

    private String resolveUserIdSafely() {
        try {
            Long userId = currentUserHelper.getCurrentUserId();
            return userId == null ? "unknown" : userId.toString();
        } catch (RuntimeException ignored) {
            // A failure while resolving the actor must not hide the original
            // multipart rejection or expose authentication/database details.
            return "unknown";
        }
    }
}
