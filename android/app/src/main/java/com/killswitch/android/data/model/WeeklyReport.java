package com.killswitch.android.data.model;

import java.time.LocalDate;
import java.util.List;

public record WeeklyReport(
        LocalDate startDate,
        LocalDate endDate,
        List<LocalDate> days,
        List<WeeklyAppSummary> appSummaries,
        long totalUsedSeconds,
        long totalViolations
) {
}
