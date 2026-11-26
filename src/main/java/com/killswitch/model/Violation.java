package com.killswitch.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Audit record created when an application approaches or exhausts its daily budget.
 */
public record Violation(
        Long id,
        long applicationId,
        Long ruleId,
        Instant occurredAt,
        ViolationAction actionTaken,
        long usedSeconds,
        long budgetSeconds,
        Long pid,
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
            Long pid,
            String details
    ) {
        return new Violation(null, applicationId, ruleId, occurredAt, actionTaken, usedSeconds, budgetSeconds, pid, details);
    }
}
