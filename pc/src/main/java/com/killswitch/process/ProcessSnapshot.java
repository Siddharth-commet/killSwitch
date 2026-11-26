package com.killswitch.process;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;

/**
 * Immutable snapshot of a running OS process discovered via {@link ProcessHandle}.
 */
public record ProcessSnapshot(
        long pid,
        String executableName,
        String command,
        Long parentPid,
        Instant startTime
) {
    public ProcessSnapshot {
        Objects.requireNonNull(executableName, "executableName must not be null");
    }

    /**
     * Normalizes an executable path or process name into a lowercase filename (e.g. "notepad.exe").
     */
    public static String normalizeExecutableName(String rawNameOrPath) {
        if (rawNameOrPath == null) {
            return "";
        }
        String trimmed = rawNameOrPath.trim();
        int lastSlash = Math.max(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'));
        String base = lastSlash >= 0 ? trimmed.substring(lastSlash + 1) : trimmed;
        return base.trim().toLowerCase(Locale.ROOT);
    }
}
