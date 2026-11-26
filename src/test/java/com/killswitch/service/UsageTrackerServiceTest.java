package com.killswitch.service;

import com.killswitch.MutableClock;
import com.killswitch.dao.ApplicationDao;
import com.killswitch.dao.JdbcApplicationDao;
import com.killswitch.dao.JdbcUsageSessionDao;
import com.killswitch.dao.UsageSessionDao;
import com.killswitch.db.DatabaseManager;
import com.killswitch.model.Application;
import com.killswitch.model.UsageSession;
import com.killswitch.process.ProcessSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class UsageTrackerServiceTest {

    @TempDir
    Path tempDir;

    private MutableClock clock;
    private Application app;
    private UsageSessionDao usageSessionDao;
    private UsageTrackerService tracker;

    @BeforeEach
    void setUp() {
        DatabaseManager db = new DatabaseManager(tempDir.resolve("tracker.db"));
        db.initializeSchema();
        clock = new MutableClock(Instant.parse("2026-11-25T23:59:30Z"), ZoneOffset.UTC);

        ApplicationDao appDao = new JdbcApplicationDao(db);
        app = appDao.insert(Application.create("Chrome", "chrome.exe", null, clock.instant()));
        usageSessionDao = new JdbcUsageSessionDao(db);
        tracker = new UsageTrackerService(usageSessionDao, clock);
        tracker.initialize();
    }

    @Test
    void countsWallClockTimeOnceForMultipleProcessesAndStopsOnExit() {
        clock.setInstant(Instant.parse("2026-11-25T10:00:00Z"));
        Map<String, List<ProcessSnapshot>> twoPids = Map.of(
                "chrome.exe", List.of(
                        new ProcessSnapshot(1001L, "chrome.exe", "chrome.exe", null, null),
                        new ProcessSnapshot(1002L, "chrome.exe", "chrome.exe", 1001L, null)
                )
        );

        tracker.recordTick(List.of(app), twoPids);
        clock.advance(Duration.ofSeconds(25));
        Map<Long, Long> usageAfter25s = tracker.recordTick(List.of(app), twoPids);
        assertThat(usageAfter25s.get(app.id())).isEqualTo(25L);

        // App exits; next tick closes session without adding dead time
        clock.advance(Duration.ofSeconds(10));
        Map<Long, Long> usageAfterExit = tracker.recordTick(List.of(app), Map.of());
        assertThat(usageAfterExit.get(app.id())).isEqualTo(25L);
        assertThat(usageSessionDao.findOpenSession(app.id(), LocalDate.of(2026, 11, 25))).isEmpty();
    }

    @Test
    void splitsSessionAcrossMidnightBoundary() {
        Map<String, List<ProcessSnapshot>> running = Map.of(
                "chrome.exe", List.of(new ProcessSnapshot(2001L, "chrome.exe", "chrome.exe", null, null))
        );

        // Start at 23:59:30
        tracker.recordTick(List.of(app), running);

        // Advance 60s -> 00:00:30 next day (30s before midnight + 30s after midnight)
        clock.advance(Duration.ofSeconds(60));
        Map<Long, Long> day2Totals = tracker.recordTick(List.of(app), running);

        long day1Total = usageSessionDao.sumDurationForAppOnDate(app.id(), LocalDate.of(2026, 11, 25));
        long day2Total = day2Totals.get(app.id());

        assertThat(day1Total).isEqualTo(30L);
        assertThat(day2Total).isEqualTo(30L);
    }

    @Test
    void initializeClosesDanglingSessionsFromCrash() {
        usageSessionDao.insert(UsageSession.start(app.id(), LocalDate.of(2026, 11, 25), clock.instant(), 999L));
        assertThat(usageSessionDao.findOpenSession(app.id(), LocalDate.of(2026, 11, 25))).isPresent();

        tracker.initialize();
        assertThat(usageSessionDao.findOpenSession(app.id(), LocalDate.of(2026, 11, 25))).isEmpty();
    }
}
