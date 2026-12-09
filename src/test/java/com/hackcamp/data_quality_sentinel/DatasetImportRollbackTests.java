package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.repository.DatasetRepository;
import com.hackcamp.data_quality_sentinel.repository.RawDatasetRepository;
import com.hackcamp.data_quality_sentinel.service.CsvData;
import com.hackcamp.data_quality_sentinel.service.DatasetService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatasetImportRollbackTests {

    @Test
    void actualColumnMetadataWriterRejectsA300CharacterHeaderAfterPriorHeaderInsert() {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        RawDatasetRepository repository = new RawDatasetRepository(jdbc);

        assertThrows(IllegalArgumentException.class, () -> repository.saveColumnHeaders(
                73L,
                List.of("valid_header", "H".repeat(300))
        ));

        assertEquals(1, jdbc.updateCount,
                "The first valid header is inserted before the 300-character header is rejected.");
    }

    @Test
    void rawTableDropUsesOnlyTheValidatedNumericDatasetId() {
        RecordingJdbcTemplate jdbc = new RecordingJdbcTemplate();
        RawDatasetRepository repository = new RawDatasetRepository(jdbc);

        repository.dropRawTable(73L);
        assertEquals("DROP TABLE IF EXISTS `ds_73_raw`", jdbc.executedSql);

        assertThrows(IllegalArgumentException.class, () -> repository.dropRawTable(0L));
        assertEquals("DROP TABLE IF EXISTS `ds_73_raw`", jdbc.executedSql,
                "An invalid ID must not be interpolated into a DROP statement.");
    }

    @Test
    void removesRawTableColumnMetadataAndDatasetWhenHeaderIsLongerThanSchemaLimit() {
        List<String> actions = new ArrayList<>();
        RecordingDatasetRepository datasets = new RecordingDatasetRepository(actions);
        HeaderFailingRawDatasetRepository raw = new HeaderFailingRawDatasetRepository(actions);
        raw.metadataState = datasets;
        DatasetService service = new DatasetService(datasets, raw);
        IllegalArgumentException expectedFailure = new IllegalArgumentException(
                "CSV header exceeds the maximum length of 255 characters.");
        raw.headerFailure = expectedFailure;

        CsvData csv = new CsvData(
                List.of("valid_header", "H".repeat(300)),
                List.of(List.of("value-1", "value-2"))
        );

        IllegalArgumentException actualFailure = assertThrows(IllegalArgumentException.class,
                () -> service.importDataset(7L, "test.csv", "a".repeat(64), csv));

        assertSame(expectedFailure, actualFailure,
                "The original import exception must be rethrown unchanged.");
        assertFalse(datasets.datasetExists, "The datasets row should be removed.");
        assertFalse(datasets.columnMetadataExists,
                "Any column metadata inserted before the failing header should be removed.");
        assertFalse(raw.rawTableExists, "The generated ds_<id>_raw table should be dropped.");
        assertEquals(List.of(
                "create_raw_table",
                "insert_column_metadata",
                "drop_raw_table",
                "delete_dataset_columns",
                "delete_dataset"
        ), actions, "Cleanup should run in the required order after partial import.");
    }

    @Test
    void continuesCleanupAndPreservesOriginalFailureWhenOneCleanupActionFails() {
        List<String> actions = new ArrayList<>();
        RecordingDatasetRepository datasets = new RecordingDatasetRepository(actions);
        HeaderFailingRawDatasetRepository raw = new HeaderFailingRawDatasetRepository(actions);
        raw.metadataState = datasets;
        DatasetService service = new DatasetService(datasets, raw);
        IllegalStateException originalFailure = new IllegalStateException("simulated row insert failure");
        raw.failDuringRows = originalFailure;
        raw.failWhenDropping = true;

        CsvData csv = new CsvData(
                List.of("first", "second"),
                List.of(List.of("one", "two"))
        );

        RuntimeException actualFailure = assertThrows(RuntimeException.class,
                () -> service.importDataset(7L, "test.csv", "b".repeat(64), csv));

        assertSame(originalFailure, actualFailure);
        assertTrue(raw.rawTableExists,
                "The fake raw table remains only because the simulated DROP failed.");
        assertFalse(datasets.columnMetadataExists,
                "Metadata cleanup must continue after the DROP failure.");
        assertFalse(datasets.datasetExists,
                "Dataset cleanup must continue after the DROP failure.");
        assertEquals(List.of(
                "create_raw_table",
                "insert_column_metadata",
                "insert_rows",
                "drop_raw_table",
                "delete_dataset_columns",
                "delete_dataset"
        ), actions);
    }

    private static final class RecordingJdbcTemplate extends JdbcTemplate {
        private int updateCount;
        private String executedSql;

        @Override
        public int update(String sql, Object... args) {
            updateCount++;
            return 1;
        }

        @Override
        public void execute(String sql) {
            executedSql = sql;
        }
    }

    private static final class RecordingDatasetRepository extends DatasetRepository {
        private final List<String> actions;
        private boolean datasetExists;
        private boolean columnMetadataExists;

        private RecordingDatasetRepository(List<String> actions) {
            super(null);
            this.actions = actions;
        }

        @Override
        public Long saveDataset(Long userId, String filename, String fileHash) {
            datasetExists = true;
            return 73L;
        }

        @Override
        public int deleteDatasetColumns(Long datasetId, Long userId) {
            actions.add("delete_dataset_columns");
            columnMetadataExists = false;
            return 1;
        }

        @Override
        public int deleteDataset(Long datasetId, Long userId) {
            actions.add("delete_dataset");
            datasetExists = false;
            return 1;
        }
    }

    private static final class HeaderFailingRawDatasetRepository extends RawDatasetRepository {
        private final List<String> actions;
        private boolean rawTableExists;
        private RuntimeException headerFailure;
        private RuntimeException failDuringRows;
        private boolean failWhenDropping;
        private RecordingDatasetRepository metadataState;

        private HeaderFailingRawDatasetRepository(List<String> actions) {
            super(null);
            this.actions = actions;
        }

        @Override
        public void createRawTable(Long datasetId, int columnCount) {
            actions.add("create_raw_table");
            rawTableExists = true;
        }

        @Override
        public void saveColumnHeaders(Long datasetId, List<String> headers) {
            actions.add("insert_column_metadata");
            for (String header : headers) {
                if (header.length() > 255 && headerFailure != null) {
                    throw headerFailure;
                }
                // Record a successful metadata insert for each earlier header.
                metadataState.columnMetadataExists = true;
            }
        }

        @Override
        public void insertRows(Long datasetId, CsvData csvData) {
            actions.add("insert_rows");
            if (failDuringRows != null) {
                throw failDuringRows;
            }
        }

        @Override
        public void dropRawTable(Long datasetId) {
            actions.add("drop_raw_table");
            if (failWhenDropping) {
                throw new IllegalStateException("simulated DROP failure");
            }
            rawTableExists = false;
        }
    }
}
