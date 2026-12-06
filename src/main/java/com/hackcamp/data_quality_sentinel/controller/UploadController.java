package com.hackcamp.data_quality_sentinel.controller;

import com.hackcamp.data_quality_sentinel.repository.RunRepository;
import com.hackcamp.data_quality_sentinel.repository.RejectedRowRepository;
import com.hackcamp.data_quality_sentinel.service.CsvData;
import com.hackcamp.data_quality_sentinel.service.CsvImportService;
import com.hackcamp.data_quality_sentinel.service.DatasetService;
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
import java.util.Map;

@RestController
@RequestMapping("/api/datasets")
public class UploadController {

    private static final Long TEST_USER_ID = 1L;

    private final CsvImportService csvImportService;
    private final DatasetService datasetService;
    private final RunRepository runRepository;
    private final RejectedRowRepository rejectedRowRepository;
    private final RejectedRowService rejectedRowService;

    public UploadController(
            CsvImportService csvImportService,
            DatasetService datasetService,
            RunRepository runRepository,
            RejectedRowRepository rejectedRowRepository) {

        this.csvImportService = csvImportService;
        this.datasetService = datasetService;
        this.runRepository = runRepository;
        this.rejectedRowRepository = rejectedRowRepository;
        this.rejectedRowService = new RejectedRowService();
    }

    @PostMapping("/upload")
    public ResponseEntity<?> uploadCsv(
            @RequestParam("file") MultipartFile file) {

        try {
            if (file.isEmpty()) {
                return ResponseEntity.badRequest()
                        .body("Please upload a CSV file.");
            }

            if (file.getSize() > 5 * 1024 * 1024) {
                return ResponseEntity.badRequest()
                        .body("File cannot be larger than 5 MB.");
            }

            String filename = file.getOriginalFilename();

            if (filename == null ||
                    !filename.toLowerCase().endsWith(".csv")) {
                return ResponseEntity.badRequest()
                        .body("Only CSV files are allowed.");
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

            ValidationResult validationResult =
                    csvImportService.validateCsv(file);

           CsvData csvData = new CsvData(
        validationResult.headers,
        validationResult.validData,
        validationResult.validRowNumbers
);

            Long datasetId = datasetService.importDataset(
                    TEST_USER_ID,
                    filename,
                    fileHash,
                    csvData
            );

            Long runId = runRepository.createRun(datasetId);

            List<RejectedRow> rejectedRows =
                    rejectedRowService.collectBrokenRows(
                            validationResult
                    );

            if (!rejectedRows.isEmpty()) {
                rejectedRowRepository.saveRejectedRows(
                        runId,
                        datasetId,
                        rejectedRows
                );
            }

            runRepository.completeRun(
                    runId,
                    validationResult.totalRows,
                    validationResult.validRows,
                    validationResult.brokenRows
            );

            return ResponseEntity.ok(Map.ofEntries(
                    Map.entry("message",
                            "CSV uploaded and validated successfully."),
                    Map.entry("datasetId", datasetId),
                    Map.entry("runId", runId),
                    Map.entry("filename", filename),
                    Map.entry("fileHash", fileHash),
                    Map.entry("totalRows", validationResult.totalRows),
                    Map.entry("validRows", validationResult.validRows),
                    Map.entry("rejectedRows", validationResult.brokenRows),
                    Map.entry("cleanedValues", validationResult.cleanedValues),
                    Map.entry("columnCount", validationResult.headers.size()),
                    Map.entry("headers", validationResult.headers)
            ));

        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(e.getMessage());

        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Unable to read the uploaded file.");

        } catch (NoSuchAlgorithmException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Unable to calculate file hash.");

        } catch (Exception e) {
            e.printStackTrace();

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("CSV upload failed. Please check the application logs.");
        }
    }

    private String calculateSha256(byte[] fileBytes)
            throws NoSuchAlgorithmException {

        MessageDigest digest = MessageDigest.getInstance("SHA-256");

        byte[] hashBytes = digest.digest(fileBytes);

        return HexFormat.of().formatHex(hashBytes);
    }
}