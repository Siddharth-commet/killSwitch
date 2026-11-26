package com.killswitch.android.data.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Daily time budget and warning threshold for a tracked Android application.
 */
public record AppRule(
        Long id,
        long applicationId,
        long dailyBudgetSeconds,
        long warnThresholdSeconds,
        boolean enabled,
        Instant updatedAt
) {
    public AppRule {
        if (dailyBudgetSeconds <= 0) {
            throw new IllegalArgumentException("dailyBudgetSeconds must be > 0");
        }
        if (warnThresholdSeconds < 0) {
            throw new IllegalArgumentException("warnThresholdSeconds must be >= 0");
        }
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
    }

    public static AppRule create(
            long applicationId,
            long dailyBudgetSeconds,
            long warnThresholdSeconds,
            boolean enabled,
            Instant updatedAt
    ) {
        return new AppRule(null, applicationId, dailyBudgetSeconds, warnThresholdSeconds, enabled, updatedAt);
    }
}
