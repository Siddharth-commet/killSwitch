package com.killswitch.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Represents a tracked desktop application identified by its normalized executable/process name.
 */
public record Application(
        Long id,
        String displayName,
        String processName,
        String executablePathHint,
        Instant createdAt
) {
    public Application {
        Objects.requireNonNull(displayName, "displayName must not be null");
        Objects.requireNonNull(processName, "processName must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
    }

    public static Application create(String displayName, String processName, String executablePathHint, Instant createdAt) {
        return new Application(null, displayName, processName, executablePathHint, createdAt);
    }
}
