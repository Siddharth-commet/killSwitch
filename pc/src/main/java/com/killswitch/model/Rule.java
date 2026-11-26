package com.killswitch.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Daily budget and enforcement rule associated with a tracked application.
 */
public record Rule(
        Long id,
        long applicationId,
        long dailyBudgetSeconds,
        long warnThresholdSeconds,
        int gracePeriodSeconds,
        boolean killDescendants,
        boolean enabled,
        Instant updatedAt
) {
    public Rule {
        if (dailyBudgetSeconds <= 0) {
            throw new IllegalArgumentException("dailyBudgetSeconds must be > 0");
        }
        if (warnThresholdSeconds < 0) {
            throw new IllegalArgumentException("warnThresholdSeconds must be >= 0");
        }
        if (gracePeriodSeconds < 0) {
            throw new IllegalArgumentException("gracePeriodSeconds must be >= 0");
        }
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
    }

    public static Rule create(
            long applicationId,
            long dailyBudgetSeconds,
            long warnThresholdSeconds,
            int gracePeriodSeconds,
            boolean killDescendants,
            boolean enabled,
            Instant updatedAt
    ) {
        return new Rule(
                null,
                applicationId,
                dailyBudgetSeconds,
                warnThresholdSeconds,
                gracePeriodSeconds,
                killDescendants,
                enabled,
                updatedAt
        );
    }
}
