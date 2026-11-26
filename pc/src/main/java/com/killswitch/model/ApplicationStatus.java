package com.killswitch.model;

import java.util.List;

/**
 * Snapshot of an application's rule, live process state, and today's budget usage.
 */
public record ApplicationStatus(
        Application application,
        Rule rule,
        long todayUsedSeconds,
        long remainingSeconds,
        double percentUsed,
        List<Long> runningPids,
        AppState state
) {
    public boolean isRunning() {
        return runningPids != null && !runningPids.isEmpty();
    }
}
