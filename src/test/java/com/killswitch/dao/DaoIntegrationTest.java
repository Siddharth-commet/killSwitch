package com.killswitch.dao;

import com.killswitch.db.DatabaseManager;
import com.killswitch.model.Application;
import com.killswitch.model.Rule;
import com.killswitch.model.UsageSession;
import com.killswitch.model.Violation;
import com.killswitch.model.ViolationAction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DaoIntegrationTest {

    @TempDir
    Path tempDir;

    private ApplicationDao applicationDao;
    private RuleDao ruleDao;
    private UsageSessionDao usageSessionDao;
    private ViolationDao violationDao;

    @BeforeEach
    void setUp() {
        DatabaseManager db = new DatabaseManager(tempDir.resolve("test.db"));
        db.initializeSchema();
        applicationDao = new JdbcApplicationDao(db);
        ruleDao = new JdbcRuleDao(db);
        usageSessionDao = new JdbcUsageSessionDao(db);
        violationDao = new JdbcViolationDao(db);
    }

    @Test
    void crudAndCascadeDeleteAcrossAllTables() {
        Instant t0 = Instant.parse("2026-11-25T10:00:00Z");
        Application app = applicationDao.insert(Application.create("Notepad", "notepad.exe", "C:\\Windows\\notepad.exe", t0));
        assertThat(app.id()).isNotNull();
        assertThat(applicationDao.findByProcessName("notepad.exe")).contains(app);

        // Unique constraint on process_name
        assertThatThrownBy(() -> applicationDao.insert(Application.create("Dup", "notepad.exe", null, t0)))
                .isInstanceOf(DataAccessException.class);

        Rule rule = ruleDao.insert(Rule.create(app.id(), 3600, 300, 5, true, true, t0));
        assertThat(ruleDao.findByApplicationId(app.id())).contains(rule);

        LocalDate today = LocalDate.of(2026, 11, 25);
        UsageSession session = usageSessionDao.insert(UsageSession.start(app.id(), today, t0, 1234L));
        usageSessionDao.updateDurationAndPid(session.id(), 120L, 1234L);
        usageSessionDao.closeSession(session.id(), t0.plusSeconds(120), 120L);
        assertThat(usageSessionDao.sumDurationForAppOnDate(app.id(), today)).isEqualTo(120L);

        Violation violation = violationDao.insert(Violation.create(
                app.id(), rule.id(), t0.plusSeconds(120), ViolationAction.GRACEFUL_TERMINATED,
                3600L, 3600L, 1234L, "Closed gracefully"
        ));
        assertThat(violation.id()).isNotNull();
        assertThat(violationDao.findByApplicationId(app.id(), 10)).hasSize(1);

        // Deleting application cascades to rules, usage_sessions, and violations
        assertThat(applicationDao.deleteById(app.id())).isTrue();
        assertThat(ruleDao.findByApplicationId(app.id())).isEmpty();
        assertThat(usageSessionDao.sumDurationForAppOnDate(app.id(), today)).isZero();
        assertThat(violationDao.findRecent(10)).isEmpty();
    }

    @Test
    void findBetweenDatesReturnsExpectedSessions() {
        Instant t0 = Instant.parse("2026-11-20T09:00:00Z");
        Application app = applicationDao.insert(Application.create("Browser", "chrome.exe", null, t0));

        usageSessionDao.insert(new UsageSession(null, app.id(), LocalDate.of(2026, 11, 18), t0, t0.plusSeconds(60), 60, 100));
        usageSessionDao.insert(new UsageSession(null, app.id(), LocalDate.of(2026, 11, 20), t0, t0.plusSeconds(90), 90, 101));
        usageSessionDao.insert(new UsageSession(null, app.id(), LocalDate.of(2026, 11, 25), t0, t0.plusSeconds(30), 30, 102));

        List<UsageSession> range = usageSessionDao.findBetweenDates(
                LocalDate.of(2026, 11, 19), LocalDate.of(2026, 11, 25)
        );
        assertThat(range).extracting(UsageSession::durationSeconds).containsExactly(90L, 30L);
    }
}
