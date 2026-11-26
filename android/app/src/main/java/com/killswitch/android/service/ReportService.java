package com.killswitch.android.service;

import com.killswitch.android.data.dao.UsageSessionDao;
import com.killswitch.android.data.dao.ViolationDao;
import com.killswitch.android.data.model.AppRule;
import com.killswitch.android.data.model.TrackedApp;
import com.killswitch.android.data.model.UsageSession;
import com.killswitch.android.data.model.Violation;
import com.killswitch.android.data.model.ViolationAction;
import com.killswitch.android.data.model.WeeklyAppSummary;
import com.killswitch.android.data.model.WeeklyReport;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Generates 7-day weekly usage reports and CSV/Markdown exports.
 */
public class ReportService {
    private final RuleService ruleService;
    private final UsageSessionDao usageSessionDao;
    private final ViolationDao violationDao;
    private final Clock clock;

    public ReportService(
            RuleService ruleService,
            UsageSessionDao usageSessionDao,
            ViolationDao violationDao,
            Clock clock
    ) {
        this.ruleService = ruleService;
        this.usageSessionDao = usageSessionDao;
        this.violationDao = violationDao;
        this.clock = clock;
    }

    public WeeklyReport generateCurrentWeekReport() {
        return generateWeeklyReport(LocalDate.now(clock));
    }

    public WeeklyReport generateWeeklyReport(LocalDate endDate) {
        LocalDate startDate = endDate.minusDays(6);
        List<LocalDate> days = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) {
            days.add(startDate.plusDays(i));
        }

        List<RuleService.AppWithRule> appsWithRules = ruleService.listAppsWithRules();
        List<UsageSession> sessions = usageSessionDao.findBetweenDates(startDate, endDate);

        Instant rangeStart = startDate.atStartOfDay(clock.getZone()).toInstant();
        Instant rangeEnd = endDate.plusDays(1).atStartOfDay(clock.getZone()).toInstant();
        List<Violation> violations = violationDao.findBetween(rangeStart, rangeEnd);

        Map<Long, Map<LocalDate, Long>> durationByAppAndDay = new HashMap<>();
        for (UsageSession session : sessions) {
            durationByAppAndDay
                    .computeIfAbsent(session.applicationId(), k -> new HashMap<>())
                    .merge(session.usageDate(), session.durationSeconds(), Long::sum);
        }

        Map<Long, Long> violationCountByApp = new HashMap<>();
        for (Violation violation : violations) {
            if (violation.actionTaken() != ViolationAction.WARNED) {
                violationCountByApp.merge(violation.applicationId(), 1L, Long::sum);
            }
        }

        List<WeeklyAppSummary> summaries = new ArrayList<>(appsWithRules.size());
        long totalUsed = 0L;
        long totalViolations = 0L;

        for (RuleService.AppWithRule entry : appsWithRules) {
            TrackedApp app = entry.app();
            AppRule rule = entry.rule();

            Map<LocalDate, Long> rawDays = durationByAppAndDay.getOrDefault(app.id(), Map.of());
            Map<LocalDate, Long> ordered = new LinkedHashMap<>();
            long appTotal = 0L;
            int daysOver = 0;

            for (LocalDate day : days) {
                long secs = rawDays.getOrDefault(day, 0L);
                ordered.put(day, secs);
                appTotal += secs;
                if (secs >= rule.dailyBudgetSeconds()) {
                    daysOver++;
                }
            }

            long avg = appTotal / 7L;
            long appViolations = violationCountByApp.getOrDefault(app.id(), 0L);

            totalUsed += appTotal;
            totalViolations += appViolations;

            summaries.add(new WeeklyAppSummary(app, rule, ordered, appTotal, avg, daysOver, appViolations));
        }

        summaries.sort(Comparator.comparingLong(WeeklyAppSummary::totalSeconds).reversed());
        return new WeeklyReport(startDate, endDate, days, summaries, totalUsed, totalViolations);
    }

    public String exportCsv(WeeklyReport report) {
        StringBuilder sb = new StringBuilder();
        sb.append("Application,Package,DailyBudgetSeconds");
        for (LocalDate day : report.days()) {
            sb.append(',').append(day);
        }
        sb.append(",TotalSeconds,AvgDailySeconds,DaysExceeded,Violations\n");
        for (WeeklyAppSummary s : report.appSummaries()) {
            sb.append(csvEscape(s.app().displayName())).append(',')
              .append(csvEscape(s.app().packageName())).append(',')
              .append(s.rule().dailyBudgetSeconds());
            for (LocalDate day : report.days()) {
                sb.append(',').append(s.dailySeconds().getOrDefault(day, 0L));
            }
            sb.append(',').append(s.totalSeconds())
              .append(',').append(s.averageDailySeconds())
              .append(',').append(s.daysExceeded())
              .append(',').append(s.violationCount())
              .append('\n');
        }
        return sb.toString();
    }

    public String exportMarkdown(WeeklyReport report) {
        StringBuilder sb = new StringBuilder();
        sb.append("# KillSwitch Android Weekly Report (")
          .append(report.startDate()).append(" to ").append(report.endDate()).append(")\n\n");
        sb.append("- Total Tracked Time: ").append(DurationFormatter.formatSeconds(report.totalUsedSeconds())).append('\n');
        sb.append("- Total Enforcement Events: ").append(report.totalViolations()).append("\n\n");
        for (WeeklyAppSummary s : report.appSummaries()) {
            sb.append("• ").append(s.app().displayName())
              .append(" (").append(s.app().packageName()).append("): ")
              .append(DurationFormatter.formatSeconds(s.totalSeconds()))
              .append(" / week | Budget: ").append(DurationFormatter.formatMinutesCompact(s.rule().dailyBudgetSeconds()))
              .append(" | Days Over: ").append(s.daysExceeded()).append("/7")
              .append(" | Enforcements: ").append(s.violationCount()).append('\n');
        }
        return sb.toString();
    }

    private static String csvEscape(String value) {
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
