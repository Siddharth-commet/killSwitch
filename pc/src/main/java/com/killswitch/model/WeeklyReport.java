package com.killswitch.model;

import java.time.LocalDate;
import java.util.List;

/**
 * 7-day usage report across all tracked applications.
 */
public record WeeklyReport(
        LocalDate startDate,
        LocalDate endDate,
        List<LocalDate> days,
        List<WeeklyAppSummary> appSummaries,
        long totalUsedSeconds,
        long totalViolations
) {
}
