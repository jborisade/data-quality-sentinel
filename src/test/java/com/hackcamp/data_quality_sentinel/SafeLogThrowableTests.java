package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.logging.SafeLogThrowable;
import org.junit.jupiter.api.Test;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SafeLogThrowableTests {

    @Test
    void redactsExceptionMessagesButRetainsCauseTypesAndStackFrames() {
        SQLException databaseCause = new SQLException("SENSITIVE_CELL_VALUE");
        databaseCause.setStackTrace(new StackTraceElement[]{
                new StackTraceElement("example.RawDatasetRepository", "insertRows", "RawDatasetRepository.java", 123)
        });

        IllegalStateException original = new IllegalStateException("SENSITIVE_TOP_LEVEL_MESSAGE", databaseCause);
        original.setStackTrace(new StackTraceElement[]{
                new StackTraceElement("example.ValidationRunService", "executeRun", "ValidationRunService.java", 456)
        });
        original.addSuppressed(new IllegalArgumentException("SENSITIVE_SUPPRESSED_MESSAGE"));

        Throwable safe = SafeLogThrowable.withoutMessages(original);
        StringWriter output = new StringWriter();
        safe.printStackTrace(new PrintWriter(output));
        String loggedTrace = output.toString();

        assertFalse(loggedTrace.contains("SENSITIVE_CELL_VALUE"));
        assertFalse(loggedTrace.contains("SENSITIVE_TOP_LEVEL_MESSAGE"));
        assertFalse(loggedTrace.contains("SENSITIVE_SUPPRESSED_MESSAGE"));
        assertTrue(loggedTrace.contains("java.lang.IllegalStateException"));
        assertTrue(loggedTrace.contains("java.sql.SQLException"));
        assertTrue(loggedTrace.contains("ValidationRunService.executeRun"));
        assertTrue(loggedTrace.contains("RawDatasetRepository.insertRows"));
        assertNotNull(safe.getCause());
    }
}
