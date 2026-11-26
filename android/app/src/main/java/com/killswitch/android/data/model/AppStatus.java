package com.killswitch.android.data.model;

public record AppStatus(
        TrackedApp app,
        AppRule rule,
        long todayUsedSeconds,
        long remainingSeconds,
        double percentUsed,
        AppState state
) {
}
