package com.killswitch.service;

import com.killswitch.MutableClock;
import com.killswitch.dao.ApplicationDao;
import com.killswitch.dao.JdbcApplicationDao;
import com.killswitch.dao.JdbcRuleDao;
import com.killswitch.dao.JdbcViolationDao;
import com.killswitch.dao.RuleDao;
import com.killswitch.dao.ViolationDao;
import com.killswitch.db.DatabaseManager;
import com.killswitch.model.AppState;
import com.killswitch.model.Application;
import com.killswitch.model.ApplicationStatus;
import com.killswitch.model.Violation;
import com.killswitch.model.ViolationAction;
import com.killswitch.process.ProcessSnapshot;
import com.killswitch.process.ProcessTerminator;
import com.killswitch.process.TerminationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class EnforcementServiceTest {

    @TempDir
    Path tempDir;

    private MutableClock clock;
    private RuleService ruleService;
    private ViolationDao violationDao;
    private RecordingNotificationService notifications;
    private List<Long> terminatedPids;
    private EnforcementService enforcementService;

    private static class RecordingNotificationService implements NotificationService {
        final List<String> warnings = new ArrayList<>();
        final List<String> terminations = new ArrayList<>();

        @Override
        public void warnNearLimit(Application application, long remainingSeconds, long budgetSeconds) {
            warnings.add(application.processName() + ":" + remainingSeconds);
        }

        @Override
        public void notifyTerminated(Application application, ViolationAction action, long usedSeconds, long budgetSeconds, String details) {
            terminations.add(application.processName() + ":" + action.name());
        }

        @Override
        public void notifyInfo(String title, String message) {
        }
    }

    @BeforeEach
    void setUp() {
        DatabaseManager db = new DatabaseManager(tempDir.resolve("enforce.db"));
        db.initializeSchema();
        clock = new MutableClock(Instant.parse("2026-11-25T12:00:00Z"), ZoneOffset.UTC);

        ApplicationDao appDao = new JdbcApplicationDao(db);
        RuleDao ruleDao = new JdbcRuleDao(db);
        violationDao = new JdbcViolationDao(db);
        ruleService = new RuleService(appDao, ruleDao, clock);
        notifications = new RecordingNotificationService();
        terminatedPids = new ArrayList<>();

        ProcessTerminator fakeTerminator = (pid, graceSeconds, killDescendants) -> {
            terminatedPids.add(pid);
            return new TerminationResult(pid, TerminationResult.Outcome.GRACEFUL_TERMINATED, 0, "Terminated in test");
        };

        enforcementService = new EnforcementService(fakeTerminator, violationDao, notifications, clock);
    }

    @Test
    void warnsOnceWhenEnteringThresholdAndTerminatesWhenBudgetExhausted() {
        RuleService.AppWithRule created = ruleService.createApplicationWithRule(
                "Notepad", "C:\\Windows\\notepad.exe", null, 600L, 120L, 5, true, true
        );
        long appId = created.application().id();
        Map<String, List<ProcessSnapshot>> running = Map.of(
                "notepad.exe", List.of(new ProcessSnapshot(4242L, "notepad.exe", "notepad.exe", null, null))
        );

        // 1. Healthy usage (100s / 600s) -> RUNNING, no warning
        List<ApplicationStatus> s1 = enforcementService.evaluateAndEnforce(
                List.of(created), running, Map.of(appId, 100L)
        );
        assertThat(s1.get(0).state()).isEqualTo(AppState.RUNNING);
        assertThat(notifications.warnings).isEmpty();

        // 2. Enter warning threshold (500s / 600s, 100s left <= 120s threshold) -> WARNING, warned once
        List<ApplicationStatus> s2 = enforcementService.evaluateAndEnforce(
                List.of(created), running, Map.of(appId, 500L)
        );
        assertThat(s2.get(0).state()).isEqualTo(AppState.WARNING);
        assertThat(notifications.warnings).hasSize(1);

        // 3. Another tick in warning threshold does not duplicate warning
        clock.advance(Duration.ofSeconds(10));
        enforcementService.evaluateAndEnforce(List.of(created), running, Map.of(appId, 510L));
        assertThat(notifications.warnings).hasSize(1);

        // 4. Budget exhausted (600s / 600s) -> EXHAUSTED, terminates PID and logs violation
        List<ApplicationStatus> s4 = enforcementService.evaluateAndEnforce(
                List.of(created), running, Map.of(appId, 600L)
        );
        assertThat(s4.get(0).state()).isEqualTo(AppState.EXHAUSTED);
        assertThat(s4.get(0).runningPids()).isEmpty();
        assertThat(terminatedPids).containsExactly(4242L);
        assertThat(notifications.terminations).containsExactly("notepad.exe:GRACEFUL_TERMINATED");

        List<Violation> logged = violationDao.findByApplicationId(appId, 10);
        assertThat(logged).extracting(Violation::actionTaken)
                .containsExactly(ViolationAction.GRACEFUL_TERMINATED, ViolationAction.WARNED);
    }

    @Test
    void disabledRuleNeverWarnsOrTerminates() {
        RuleService.AppWithRule created = ruleService.createApplicationWithRule(
                "Game", "game.exe", null, 60L, 10L, 3, true, false
        );
        Map<String, List<ProcessSnapshot>> running = Map.of(
                "game.exe", List.of(new ProcessSnapshot(7777L, "game.exe", "game.exe", null, null))
        );

        List<ApplicationStatus> statuses = enforcementService.evaluateAndEnforce(
                List.of(created), running, Map.of(created.application().id(), 500L)
        );
        assertThat(statuses.get(0).state()).isEqualTo(AppState.DISABLED);
        assertThat(terminatedPids).isEmpty();
        assertThat(violationDao.findRecent(10)).isEmpty();
    }
}
