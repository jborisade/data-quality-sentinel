package com.hackcamp.data_quality_sentinel.service;

import com.hackcamp.data_quality_sentinel.repository.DatasetRepository;
import com.hackcamp.data_quality_sentinel.repository.RawDatasetRepository;
import org.springframework.stereotype.Service;

@Service
public class DatasetService {

    private final DatasetRepository datasetRepository;
    private final RawDatasetRepository rawDatasetRepository;

    public DatasetService(
            DatasetRepository datasetRepository,
            RawDatasetRepository rawDatasetRepository) {

        this.datasetRepository = datasetRepository;
        this.rawDatasetRepository = rawDatasetRepository;
    }

    // Save dataset information in the database.
    public Long saveDataset(
            Long userId,
            String filename,
            String fileHash) {

        return datasetRepository.saveDataset(
                userId,
                filename,
                fileHash
        );
    }

    // Save the dataset and import its CSV contents.
    public Long importDataset(
            Long userId,
            String filename,
            String fileHash,
            CsvData csvData) {

        // Step 1: Save dataset metadata and retrieve its ID.
        Long datasetId = saveDataset(
                userId,
                filename,
                fileHash
        );

        // Step 2: Create the raw table and import CSV contents.
        rawDatasetRepository.importCsv(datasetId, csvData);

        return datasetId;
    }
}