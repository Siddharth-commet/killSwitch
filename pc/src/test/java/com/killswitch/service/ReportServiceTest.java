package com.killswitch.service;

import com.killswitch.MutableClock;
import com.killswitch.dao.ApplicationDao;
import com.killswitch.dao.JdbcApplicationDao;
import com.killswitch.dao.JdbcRuleDao;
import com.killswitch.dao.JdbcUsageSessionDao;
import com.killswitch.dao.JdbcViolationDao;
import com.killswitch.dao.RuleDao;
import com.killswitch.dao.UsageSessionDao;
import com.killswitch.dao.ViolationDao;
import com.killswitch.db.DatabaseManager;
import com.killswitch.model.UsageSession;
import com.killswitch.model.Violation;
import com.killswitch.model.ViolationAction;
import com.killswitch.model.WeeklyAppSummary;
import com.killswitch.model.WeeklyReport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class ReportServiceTest {

    @TempDir
    Path tempDir;

    private MutableClock clock;
    private RuleService ruleService;
    private UsageSessionDao usageSessionDao;
    private ViolationDao violationDao;
    private ReportService reportService;

    @BeforeEach
    void setUp() {
        DatabaseManager db = new DatabaseManager(tempDir.resolve("report.db"));
        db.initializeSchema();
        clock = new MutableClock(Instant.parse("2026-11-25T15:00:00Z"), ZoneOffset.UTC);

        ApplicationDao appDao = new JdbcApplicationDao(db);
        RuleDao ruleDao = new JdbcRuleDao(db);
        usageSessionDao = new JdbcUsageSessionDao(db);
        violationDao = new JdbcViolationDao(db);
        ruleService = new RuleService(appDao, ruleDao, clock);
        reportService = new ReportService(ruleService, usageSessionDao, violationDao, clock);
    }

    @Test
    void generatesWeeklyAggregatesAndExportsCsvAndMarkdown() {
        RuleService.AppWithRule browser = ruleService.createApplicationWithRule(
                "Browser", "chrome.exe", null, 3600L, 300L, 5, true, true
        );
        RuleService.AppWithRule editor = ruleService.createApplicationWithRule(
                "Editor", "code.exe", null, 7200L, 600L, 5, true, true
        );

        LocalDate today = LocalDate.of(2026, 11, 25);
        Instant base = Instant.parse("2026-11-25T10:00:00Z");

        // Browser: 2 days over budget (4000s, 3600s) + 1 day under (1400s) -> total 9000s
        usageSessionDao.insert(new UsageSession(null, browser.application().id(), today.minusDays(2), base, base.plusSeconds(4000), 4000L, 1));
        usageSessionDao.insert(new UsageSession(null, browser.application().id(), today.minusDays(1), base, base.plusSeconds(3600), 3600L, 1));
        usageSessionDao.insert(new UsageSession(null, browser.application().id(), today, base, base.plusSeconds(1400), 1400L, 1));

        // Editor: 1 day (2100s)
        usageSessionDao.insert(new UsageSession(null, editor.application().id(), today, base, base.plusSeconds(2100), 2100L, 2));

        // 1 warning (should not count as enforcement violation) + 2 terminations
        violationDao.insert(Violation.create(browser.application().id(), browser.rule().id(), base, ViolationAction.WARNED, 3300, 3600, 1L, "warn"));
        violationDao.insert(Violation.create(browser.application().id(), browser.rule().id(), base, ViolationAction.GRACEFUL_TERMINATED, 3600, 3600, 1L, "closed"));
        violationDao.insert(Violation.create(browser.application().id(), browser.rule().id(), base, ViolationAction.FORCE_TERMINATED, 4000, 3600, 1L, "killed"));

        WeeklyReport report = reportService.generateCurrentWeekReport();
        assertThat(report.startDate()).isEqualTo(today.minusDays(6));
        assertThat(report.endDate()).isEqualTo(today);
        assertThat(report.totalUsedSeconds()).isEqualTo(11100L);
        assertThat(report.totalViolations()).isEqualTo(2L);

        WeeklyAppSummary top = report.appSummaries().get(0);
        assertThat(top.application().processName()).isEqualTo("chrome.exe");
        assertThat(top.daysExceeded()).isEqualTo(2);
        assertThat(top.violationCount()).isEqualTo(2L);

        String csv = reportService.exportCsv(report);
        assertThat(csv).contains("Application,Process,DailyBudgetSeconds");
        assertThat(csv).contains("Browser,chrome.exe,3600");

        String md = reportService.exportMarkdown(report);
        assertThat(md).contains("# KillSwitch Weekly Usage Report");
        assertThat(md).contains("| Browser | `chrome.exe` |");
    }
}
