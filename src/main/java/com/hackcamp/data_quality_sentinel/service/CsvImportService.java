package com.hackcamp.data_quality_sentinel.service;

import com.hackcamp.data_quality_sentinel.validation.CsvValidationService;
import com.hackcamp.data_quality_sentinel.validation.ValidationResult;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@Service
public class CsvImportService {

    private final CsvValidationService csvValidationService;

    public CsvImportService(CsvValidationService csvValidationService) {
        this.csvValidationService = csvValidationService;
    }

    public ValidationResult validateCsv(MultipartFile file)
            throws IOException {
        return csvValidationService.validate(file);
    }

    // Used by the background upload job.
    public ValidationResult validateCsv(byte[] fileBytes)
            throws IOException {
        return csvValidationService.validate(fileBytes);
    }
}