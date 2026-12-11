package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.security.CurrentUserHelper;
import com.hackcamp.data_quality_sentinel.service.CsvImportService;
import com.hackcamp.data_quality_sentinel.service.DatasetService;
import com.hackcamp.data_quality_sentinel.service.CsvData;
import com.hackcamp.data_quality_sentinel.controller.UploadController;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class UploadControllerTests {

    private static final String VALID_CSV = "Name,Email\nShane,shane@example.com\n";

    @Test
    void stripsWindowsClientPathAndPersistsOnlyBaseFilename() {
        RecordingDatasetService datasets = new RecordingDatasetService();
        UploadController controller = controller(datasets);
        MockMultipartFile file = csvFile("C:\\fakepath\\test.csv", VALID_CSV);

        ResponseEntity<?> response = controller.uploadCsv(file);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("test.csv", datasets.importedFilename);
        assertEquals("test.csv", body(response).get("filename"));
        assertEquals("test.csv", body(response).get("name"));
        assertEquals(
                "20876e0981391c4f06edcd905f48bd8e975e1d310007d7ed77d8b8fa710499a7",
                body(response).get("fileHash"));
        assertEquals(
                "20876e0981391c4f06edcd905f48bd8e975e1d310007d7ed77d8b8fa710499a7",
                datasets.importedFileHash);
    }

    @Test
    void stripsUnixClientPathAndPersistsOnlyBaseFilename() {
        RecordingDatasetService datasets = new RecordingDatasetService();
        UploadController controller = controller(datasets);
        MockMultipartFile file = csvFile("/tmp/uploads/test.csv", VALID_CSV);

        ResponseEntity<?> response = controller.uploadCsv(file);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("test.csv", datasets.importedFilename);
    }

    @Test
    void rejects300CharacterFilenameWithBadRequestAndClearMessage() {
        RecordingDatasetService datasets = new RecordingDatasetService();
        UploadController controller = controller(datasets);
        String longFilename = "a".repeat(296) + ".csv"; // 300 characters total

        ResponseEntity<?> response = controller.uploadCsv(csvFile(longFilename, VALID_CSV));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("Filename cannot exceed 255 characters.", body(response).get("error"));
        assertNull(datasets.importedFilename, "Invalid filenames must be rejected before dataset import.");
    }

    @Test
    void rejectsBareCsvFilenameWithBadRequestAndClearMessage() {
        RecordingDatasetService datasets = new RecordingDatasetService();
        UploadController controller = controller(datasets);

        ResponseEntity<?> response = controller.uploadCsv(csvFile(".csv", VALID_CSV));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals(
                "Filename must contain a name before the .csv extension.",
                body(response).get("error"));
        assertNull(datasets.importedFilename, "A bare extension must not reach dataset import.");
    }

    @Test
    void rejectsWhitespaceOnlyStemBeforeCsvExtension() {
        RecordingDatasetService datasets = new RecordingDatasetService();
        UploadController controller = controller(datasets);

        ResponseEntity<?> response = controller.uploadCsv(csvFile("   .csv", VALID_CSV));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals(
                "Filename must contain a name before the .csv extension.",
                body(response).get("error"));
        assertNull(datasets.importedFilename);
    }


    @Test
    void rejectsBlankBaseFilenameAfterPathStripping() {
        RecordingDatasetService datasets = new RecordingDatasetService();
        UploadController controller = controller(datasets);

        ResponseEntity<?> response = controller.uploadCsv(csvFile("C:\\fakepath\\", VALID_CSV));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("Filename must not be empty.", body(response).get("error"));
        assertNull(datasets.importedFilename);
    }

    @Test
    void checksLengthAfterStrippingLongClientDirectoryPath() {
        RecordingDatasetService datasets = new RecordingDatasetService();
        UploadController controller = controller(datasets);
        String clientPath = "d".repeat(300) + "/test.csv";

        ResponseEntity<?> response = controller.uploadCsv(csvFile(clientPath, VALID_CSV));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("test.csv", datasets.importedFilename);
    }

    @Test
    void acceptsFilenameAt255CharacterLimit() {
        RecordingDatasetService datasets = new RecordingDatasetService();
        UploadController controller = controller(datasets);
        String maximumLengthFilename = "a".repeat(251) + ".csv";

        ResponseEntity<?> response = controller.uploadCsv(csvFile(maximumLengthFilename, VALID_CSV));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(maximumLengthFilename, datasets.importedFilename);
    }

    @Test
    void acceptsNormalCsvFilenameAndImportsDataset() {
        RecordingDatasetService datasets = new RecordingDatasetService();
        UploadController controller = controller(datasets);

        ResponseEntity<?> response = controller.uploadCsv(csvFile("normal.csv", VALID_CSV));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("normal.csv", datasets.importedFilename);
        assertEquals(42L, body(response).get("id"));
    }

    private static UploadController controller(RecordingDatasetService datasets) {
        return new UploadController(
                new CsvImportService(),
                datasets,
                new AuthenticatedCurrentUserHelper(),
                // No database here: the audit service just logs a warning and carries on
                new com.hackcamp.data_quality_sentinel.service.AuditService(null, null));
    }

    private static MockMultipartFile csvFile(String originalFilename, String contents) {
        return new MockMultipartFile(
                "file",
                originalFilename,
                "text/csv",
                contents.getBytes(StandardCharsets.UTF_8));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> body(ResponseEntity<?> response) {
        return (Map<String, Object>) response.getBody();
    }

    private static final class AuthenticatedCurrentUserHelper extends CurrentUserHelper {
        private AuthenticatedCurrentUserHelper() {
            super(null);
        }

        @Override
        public Long getCurrentUserId() {
            return 7L;
        }
    }

    private static final class RecordingDatasetService extends DatasetService {
        private String importedFilename;
        private String importedFileHash;

        private RecordingDatasetService() {
            super(null, null);
        }

        @Override
        public Long importDataset(Long userId, String filename, String fileHash, CsvData csvData) {
            importedFilename = filename;
            importedFileHash = fileHash;
            assertEquals(7L, userId);
            assertEquals(List.of("Name", "Email"), csvData.getHeaders());
            return 42L;
        }
    }
}
