package com.killswitch.service;

import com.killswitch.dao.UsageSessionDao;
import com.killswitch.dao.ViolationDao;
import com.killswitch.model.Application;
import com.killswitch.model.Rule;
import com.killswitch.model.UsageSession;
import com.killswitch.model.Violation;
import com.killswitch.model.ViolationAction;
import com.killswitch.model.WeeklyAppSummary;
import com.killswitch.model.WeeklyReport;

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
 * Aggregates usage sessions and violations into 7-day weekly usage reports and exports.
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

        List<RuleService.AppWithRule> appsWithRules = ruleService.listApplicationsWithRules();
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
        long grandTotalUsed = 0L;
        long grandTotalViolations = 0L;

        for (RuleService.AppWithRule entry : appsWithRules) {
            Application app = entry.application();
            Rule rule = entry.rule();

            Map<LocalDate, Long> rawAppDays = durationByAppAndDay.getOrDefault(app.id(), Map.of());
            Map<LocalDate, Long> orderedDays = new LinkedHashMap<>();
            long totalAppSeconds = 0L;
            int daysExceeded = 0;

            for (LocalDate day : days) {
                long daySeconds = rawAppDays.getOrDefault(day, 0L);
                orderedDays.put(day, daySeconds);
                totalAppSeconds += daySeconds;
                if (daySeconds >= rule.dailyBudgetSeconds()) {
                    daysExceeded++;
                }
            }

            long avgDaily = totalAppSeconds / 7L;
            long appViolations = violationCountByApp.getOrDefault(app.id(), 0L);

            grandTotalUsed += totalAppSeconds;
            grandTotalViolations += appViolations;

            summaries.add(new WeeklyAppSummary(
                    app,
                    rule,
                    orderedDays,
                    totalAppSeconds,
                    avgDaily,
                    daysExceeded,
                    appViolations
            ));
        }

        summaries.sort(Comparator.comparingLong(WeeklyAppSummary::totalSeconds).reversed());
        return new WeeklyReport(startDate, endDate, days, summaries, grandTotalUsed, grandTotalViolations);
    }

    public String exportCsv(WeeklyReport report) {
        StringBuilder sb = new StringBuilder();
        sb.append("Application,Process,DailyBudgetSeconds");
        for (LocalDate day : report.days()) {
            sb.append(',').append(day);
        }
        sb.append(",TotalSeconds,AvgDailySeconds,DaysExceeded,Violations\n");

        for (WeeklyAppSummary summary : report.appSummaries()) {
            sb.append(csvEscape(summary.application().displayName())).append(',')
              .append(csvEscape(summary.application().processName())).append(',')
              .append(summary.rule().dailyBudgetSeconds());
            for (LocalDate day : report.days()) {
                sb.append(',').append(summary.dailySeconds().getOrDefault(day, 0L));
            }
            sb.append(',').append(summary.totalSeconds())
              .append(',').append(summary.averageDailySeconds())
              .append(',').append(summary.daysExceeded())
              .append(',').append(summary.violationCount())
              .append('\n');
        }
        return sb.toString();
    }

    public String exportMarkdown(WeeklyReport report) {
        StringBuilder sb = new StringBuilder();
        sb.append("# KillSwitch Weekly Usage Report (")
          .append(report.startDate()).append(" to ").append(report.endDate()).append(")\n\n");
        sb.append("- **Total Tracked Time:** ").append(DurationFormatter.formatSeconds(report.totalUsedSeconds())).append('\n');
        sb.append("- **Total Enforcement Violations:** ").append(report.totalViolations()).append("\n\n");

        sb.append("| Application | Process | Daily Budget | Weekly Total | Daily Avg | Days Over Budget | Violations |\n");
        sb.append("|---|---|---:|---:|---:|---:|---:|\n");
        for (WeeklyAppSummary summary : report.appSummaries()) {
            sb.append("| ").append(summary.application().displayName())
              .append(" | `").append(summary.application().processName()).append('`')
              .append(" | ").append(DurationFormatter.formatMinutesCompact(summary.rule().dailyBudgetSeconds()))
              .append(" | ").append(DurationFormatter.formatSeconds(summary.totalSeconds()))
              .append(" | ").append(DurationFormatter.formatSeconds(summary.averageDailySeconds()))
              .append(" | ").append(summary.daysExceeded()).append(" / 7")
              .append(" | ").append(summary.violationCount())
              .append(" |\n");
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
