package com.killswitch.android.data.model;

import java.time.Instant;
import java.util.Objects;

public record Violation(
        Long id,
        long applicationId,
        Long ruleId,
        Instant occurredAt,
        ViolationAction actionTaken,
        long usedSeconds,
        long budgetSeconds,
        String details
) {
    public Violation {
        Objects.requireNonNull(occurredAt, "occurredAt must not be null");
        Objects.requireNonNull(actionTaken, "actionTaken must not be null");
    }

    public static Violation create(
            long applicationId,
            Long ruleId,
            Instant occurredAt,
            ViolationAction actionTaken,
            long usedSeconds,
            long budgetSeconds,
            String details
    ) {
        return new Violation(null, applicationId, ruleId, occurredAt, actionTaken, usedSeconds, budgetSeconds, details);
    }
}
