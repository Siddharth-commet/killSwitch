package com.killswitch.android.data.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Represents a tracked Android application identified by its package name.
 */
public record TrackedApp(
        Long id,
        String displayName,
        String packageName,
        Instant createdAt
) {
    public TrackedApp {
        Objects.requireNonNull(displayName, "displayName must not be null");
        Objects.requireNonNull(packageName, "packageName must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
    }

    public static TrackedApp create(String displayName, String packageName, Instant createdAt) {
        return new TrackedApp(null, displayName, packageName, createdAt);
    }
}
