package com.killswitch.android.data.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Contiguous foreground usage session for a tracked Android application on a specific date.
 */
public record UsageSession(
        Long id,
        long applicationId,
        LocalDate usageDate,
        Instant startedAt,
        Instant endedAt,
        long durationSeconds
) {
    public UsageSession {
        Objects.requireNonNull(usageDate, "usageDate must not be null");
        Objects.requireNonNull(startedAt, "startedAt must not be null");
        if (durationSeconds < 0) {
            throw new IllegalArgumentException("durationSeconds must be >= 0");
        }
    }

    public static UsageSession start(long applicationId, LocalDate usageDate, Instant startedAt) {
        return new UsageSession(null, applicationId, usageDate, startedAt, null, 0L);
    }
}
