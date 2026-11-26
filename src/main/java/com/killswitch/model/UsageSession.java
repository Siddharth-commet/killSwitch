package com.killswitch.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Represents a contiguous period during which a tracked application was running on a given date.
 */
public record UsageSession(
        Long id,
        long applicationId,
        LocalDate usageDate,
        Instant startedAt,
        Instant endedAt,
        long durationSeconds,
        long pid
) {
    public UsageSession {
        Objects.requireNonNull(usageDate, "usageDate must not be null");
        Objects.requireNonNull(startedAt, "startedAt must not be null");
        if (durationSeconds < 0) {
            throw new IllegalArgumentException("durationSeconds must be >= 0");
        }
    }

    public boolean isOpen() {
        return endedAt == null;
    }

    public static UsageSession start(long applicationId, LocalDate usageDate, Instant startedAt, long pid) {
        return new UsageSession(null, applicationId, usageDate, startedAt, null, 0L, pid);
    }
}
