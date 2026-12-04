package com.hackcamp.data_quality_sentinel.controller;

import com.hackcamp.data_quality_sentinel.service.CsvData;
import com.hackcamp.data_quality_sentinel.service.CsvImportService;
import com.hackcamp.data_quality_sentinel.service.DatasetService;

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
import java.util.Map;

@RestController
@RequestMapping("/api/datasets")
public class UploadController {

    // Temporary user ID until authentication is integrated.
    private static final Long TEST_USER_ID = 1L;

    private final CsvImportService csvImportService;
    private final DatasetService datasetService;

    public UploadController(
            CsvImportService csvImportService,
            DatasetService datasetService) {

        this.csvImportService = csvImportService;
        this.datasetService = datasetService;
    }

    @PostMapping("/upload")
    public ResponseEntity<?> uploadCsv(
            @RequestParam("file") MultipartFile file) {

        try {
            // 1. Check that a file was uploaded.
            if (file.isEmpty()) {
                return ResponseEntity.badRequest()
                        .body("Please upload a CSV file.");
            }

            // 2. Enforce the 5 MB file-size limit.
            if (file.getSize() > 5 * 1024 * 1024) {
                return ResponseEntity.badRequest()
                        .body("File cannot be larger than 5 MB.");
            }

            // 3. Check the file extension.
            String filename = file.getOriginalFilename();

            if (filename == null ||
                    !filename.toLowerCase().endsWith(".csv")) {
                return ResponseEntity.badRequest()
                        .body("Only CSV files are allowed.");
            }

            // 4. Read and validate the file contents.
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

            // 5. Calculate the SHA-256 file hash.
            String fileHash = calculateSha256(fileBytes);

            // 6. Parse and validate the CSV.
            CsvData csvData = csvImportService.readCsv(file);

            // 7. Save dataset metadata and import its contents.
            Long datasetId = datasetService.importDataset(
                    TEST_USER_ID,
                    filename,
                    fileHash,
                    csvData
            );

            // 8. Return the upload results.
            return ResponseEntity.ok(Map.of(
                    "message", "CSV uploaded successfully.",
                    "datasetId", datasetId,
                    "filename", filename,
                    "fileHash", fileHash,
                    "rowCount", csvData.getRows().size(),
                    "columnCount", csvData.getHeaders().size(),
                    "headers", csvData.getHeaders()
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
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("CSV upload failed. Please check the database and try again.");
        }
    }

    private String calculateSha256(byte[] fileBytes)
            throws NoSuchAlgorithmException {

        MessageDigest digest = MessageDigest.getInstance("SHA-256");

        byte[] hashBytes = digest.digest(fileBytes);

        return HexFormat.of().formatHex(hashBytes);
    }
}