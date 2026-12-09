package com.hackcamp.data_quality_sentinel.controller;

import com.hackcamp.data_quality_sentinel.model.CleanPageResponse;
import com.hackcamp.data_quality_sentinel.model.DownloadFile;
import com.hackcamp.data_quality_sentinel.security.CurrentUserHelper;
import com.hackcamp.data_quality_sentinel.service.ExportService;
import com.hackcamp.data_quality_sentinel.service.RawDatasetNotAvailableException;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/** This class will send the downloads for a finished run (e.g., GET /api/runs/12/clean.csv). */
@RestController
@RequestMapping("/api/runs")
public class ExportController {

    private final ExportService exportService;
    private final CurrentUserHelper currentUserHelper;

    public ExportController(ExportService exportService, CurrentUserHelper currentUserHelper) {
        this.exportService = exportService;
        this.currentUserHelper = currentUserHelper;
    }

    /** GET /api/runs/{runId}/clean?page=1&pageSize=50: a preview page of the clean rows. */
    @GetMapping("/{runId}/clean")
    public ResponseEntity<?> getCleanRows(
            @PathVariable Long runId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "50") int pageSize) {
        Long userId = currentUserHelper.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Please log in to view clean rows."));
        }
        if (runId == null || runId <= 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid run ID."));
        }

        try {
            Optional<CleanPageResponse> response = exportService.cleanPageForUser(runId, userId, page, pageSize);
            if (response.isEmpty()) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("error", "Run not found or you do not have access to it."));
            }
            return ResponseEntity.ok(response.get());
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
        } catch (RawDatasetNotAvailableException exception) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "The uploaded data for this run is no longer available."));
        }
    }

    /** GET /api/runs/{runId}/clean.csv: only the rows that passed every rule. */
    @GetMapping("/{runId}/clean.csv")
    public ResponseEntity<?> downloadCleanCsv(@PathVariable Long runId) {
        Long userId = currentUserHelper.getCurrentUserId();
        return download(runId, userId, () -> exportService.cleanCsvForUser(runId, userId));
    }

    /** GET /api/runs/{runId}/report.pdf: the saved report as a PDF. */
    @GetMapping("/{runId}/report.pdf")
    public ResponseEntity<?> downloadReportPdf(@PathVariable Long runId) {
        Long userId = currentUserHelper.getCurrentUserId();
        return download(runId, userId, () -> exportService.reportPdfForUser(runId, userId));
    }

    private ResponseEntity<?> download(Long runId, Long userId, Supplier<Optional<DownloadFile>> builder) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Please log in to download this file."));
        }
        if (runId == null || runId <= 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid run ID."));
        }

        try {
            Optional<DownloadFile> file = builder.get();
            if (file.isEmpty()) {
                // Same answer for a missing run, another user's run and an unfinished run
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("error", "Run not found or you do not have access to it."));
            }

            DownloadFile download = file.get();
            HttpHeaders headers = new HttpHeaders();
            headers.setContentDisposition(ContentDisposition.attachment().filename(download.fileName()).build());
            headers.setCacheControl(CacheControl.noStore());
            headers.set("X-Content-Type-Options", "nosniff");
            return ResponseEntity.ok()
                    .headers(headers)
                    .contentType(MediaType.parseMediaType(download.contentType()))
                    .body(download.content());
        } catch (RawDatasetNotAvailableException exception) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "The uploaded data for this run is no longer available."));
        }
    }
}
