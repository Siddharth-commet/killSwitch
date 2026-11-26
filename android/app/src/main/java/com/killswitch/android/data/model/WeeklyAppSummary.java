package com.killswitch.android.data.model;

import java.time.LocalDate;
import java.util.Map;

public record WeeklyAppSummary(
        TrackedApp app,
        AppRule rule,
        Map<LocalDate, Long> dailySeconds,
        long totalSeconds,
        long averageDailySeconds,
        int daysExceeded,
        long violationCount
) {
}
