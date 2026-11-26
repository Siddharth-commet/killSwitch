package com.killswitch.process;

import java.util.Objects;

/**
 * Represents an application discovered as installed on the host operating system.
 */
public record InstalledApp(
        String displayName,
        String executableName,
        String executablePath,
        String source
) {
    public InstalledApp {
        Objects.requireNonNull(displayName, "displayName must not be null");
        Objects.requireNonNull(executableName, "executableName must not be null");
        Objects.requireNonNull(source, "source must not be null");
    }
}
