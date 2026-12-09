package com.hackcamp.data_quality_sentinel.service;

import com.hackcamp.data_quality_sentinel.logging.SafeLogThrowable;
import com.hackcamp.data_quality_sentinel.model.DatasetProfile;
import com.hackcamp.data_quality_sentinel.model.DatasetSummary;
import com.hackcamp.data_quality_sentinel.model.ProfileColumn;
import com.hackcamp.data_quality_sentinel.repository.DatasetRepository;
import com.hackcamp.data_quality_sentinel.repository.RawDatasetRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class DatasetService {

    private static final Logger logger = LoggerFactory.getLogger(DatasetService.class);

    private final DatasetRepository datasetRepository;
    private final RawDatasetRepository rawDatasetRepository;

    public DatasetService(
            DatasetRepository datasetRepository,
            RawDatasetRepository rawDatasetRepository) {

        this.datasetRepository = datasetRepository;
        this.rawDatasetRepository = rawDatasetRepository;
    }

    // List only the datasets owned by the supplied authenticated user.
    public List<DatasetSummary> listDatasetsForUser(Long userId) {
        return datasetRepository.findSummariesByUserId(userId);
    }

    /**
     * Retrieves profile metadata and calculates statistics only after confirming ownership.
     */
    public Optional<DatasetProfile> getProfileForUser(Long datasetId, Long userId) {
        // First check ownership using the datasets table. Do not inspect the raw
        // table until the authenticated user has been confirmed as its owner.
        Optional<DatasetProfile> profile =
                datasetRepository.findProfileByIdAndUserId(datasetId, userId);

        if (profile.isEmpty()) {
            return Optional.empty();
        }

        DatasetProfile dataset = profile.get();
        List<ProfileColumn> columns = rawDatasetRepository.calculateColumnStatistics(
                datasetId,
                dataset.columns()
        );

        return Optional.of(new DatasetProfile(
                dataset.datasetId(),
                dataset.name(),
                dataset.rowCount(),
                columns
        ));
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

        // MySQL implicitly commits around DDL such as CREATE TABLE. A normal
        // @Transactional rollback therefore cannot remove every artifact from
        // a partially completed import. Keep the workflow's stages explicit and
        // perform compensating cleanup if anything fails after the ID exists.
        String stage = "raw_table_creation";
        try {
            rawDatasetRepository.createRawTable(datasetId, csvData.getHeaders().size());

            stage = "column_metadata_insertion";
            rawDatasetRepository.saveColumnHeaders(datasetId, csvData.getHeaders());

            stage = "raw_row_insertion";
            rawDatasetRepository.insertRows(datasetId, csvData);

            // Keep the dataset summary counts in sync with the imported CSV.
            stage = "dataset_count_update";
            datasetRepository.updateDatasetCounts(
                    datasetId,
                    csvData.getRows().size(),
                    csvData.getHeaders().size()
            );

            return datasetId;
        } catch (RuntimeException | Error importFailure) {
            cleanupFailedImport(datasetId, userId, stage);
            throw importFailure;
        }
    }

    /**
     * Best-effort compensating cleanup for a partially imported dataset.
     * Each cleanup action is independent so one failure does not prevent the
     * remaining artifacts from being removed. The original import exception
     * is always rethrown by the caller.
     */
    private void cleanupFailedImport(Long datasetId, Long userId, String failedStage) {
        cleanupStep(datasetId, userId, failedStage, "drop_raw_table",
                () -> rawDatasetRepository.dropRawTable(datasetId));
        cleanupStep(datasetId, userId, failedStage, "delete_dataset_columns",
                () -> datasetRepository.deleteDatasetColumns(datasetId, userId));
        cleanupStep(datasetId, userId, failedStage, "delete_dataset_record",
                () -> datasetRepository.deleteDataset(datasetId, userId));
    }

    private void cleanupStep(
            Long datasetId,
            Long userId,
            String failedStage,
            String cleanupStage,
            Runnable cleanupAction) {

        try {
            cleanupAction.run();
        } catch (RuntimeException | Error cleanupFailure) {
            // Exception messages are intentionally omitted: JDBC messages can
            // contain SQL parameters, including uploaded header/cell values.
            logger.error(
                    "event=dataset_import_cleanup_failed datasetId={} userId={} failedStage={} cleanupStage={} exceptionType={} (sanitised stack trace follows)",
                    datasetId,
                    userId == null ? "unknown" : userId,
                    failedStage,
                    cleanupStage,
                    cleanupFailure.getClass().getName(),
                    SafeLogThrowable.withoutMessages(cleanupFailure)
            );
        }
    }

}
