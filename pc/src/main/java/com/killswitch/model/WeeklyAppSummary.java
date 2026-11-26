package com.killswitch.model;

import java.time.LocalDate;
import java.util.Map;

/**
 * Aggregated 7-day usage and violation metrics for a single tracked application.
 */
public record WeeklyAppSummary(
        Application application,
        Rule rule,
        Map<LocalDate, Long> dailySeconds,
        long totalSeconds,
        long averageDailySeconds,
        int daysExceeded,
        long violationCount
) {
}
