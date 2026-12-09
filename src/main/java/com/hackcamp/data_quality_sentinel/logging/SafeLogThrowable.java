package com.hackcamp.data_quality_sentinel.logging;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Creates a stack-trace-preserving throwable for server logs without copying
 * exception messages, which can contain SQL parameters or uploaded CSV data.
 */
public final class SafeLogThrowable {

    private static final int MAX_CAUSE_DEPTH = 10;
    private static final int MAX_SUPPRESSED = 10;

    private SafeLogThrowable() {
    }

    /**
     * Returns a safe throwable retaining exception class names, stack frames,
     * causes and a bounded number of suppressed exceptions, but not messages.
     */
    public static Throwable withoutMessages(Throwable original) {
        return copyWithoutMessages(original, new IdentityHashMap<>(), 0);
    }

    private static Throwable copyWithoutMessages(
            Throwable original,
            Map<Throwable, Boolean> seen,
            int depth) {

        if (original == null) {
            return null;
        }
        if (seen.containsKey(original) || depth >= MAX_CAUSE_DEPTH) {
            return new Throwable("Further exception details omitted.");
        }

        seen.put(original, Boolean.TRUE);
        Throwable safe = new Throwable(
                original.getClass().getName() + ": [exception message omitted]");
        safe.setStackTrace(original.getStackTrace());

        Throwable cause = original.getCause();
        if (cause != null && cause != original) {
            safe.initCause(copyWithoutMessages(cause, seen, depth + 1));
        }

        Throwable[] suppressed = original.getSuppressed();
        int count = Math.min(suppressed.length, MAX_SUPPRESSED);
        for (int index = 0; index < count; index++) {
            safe.addSuppressed(copyWithoutMessages(suppressed[index], seen, depth + 1));
        }
        if (suppressed.length > MAX_SUPPRESSED) {
            safe.addSuppressed(new Throwable("Additional suppressed exceptions omitted."));
        }

        return safe;
    }
}
