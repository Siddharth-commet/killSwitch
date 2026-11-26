package com.killswitch.android.service;

import com.killswitch.android.data.dao.ViolationDao;
import com.killswitch.android.data.model.AppRule;
import com.killswitch.android.data.model.AppState;
import com.killswitch.android.data.model.AppStatus;
import com.killswitch.android.data.model.TrackedApp;
import com.killswitch.android.data.model.Violation;
import com.killswitch.android.data.model.ViolationAction;
import org.junit.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class AndroidCoreLogicTest {

    private static class MutableClock extends Clock {
        private Instant instant;

        MutableClock(Instant initial) {
            this.instant = initial;
        }

        void advance(Duration d) {
            this.instant = this.instant.plus(d);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    private static class InMemoryViolationDao extends ViolationDao {
        final List<Violation> entries = new ArrayList<>();

        InMemoryViolationDao() {
            super(null);
        }

        @Override
        public Violation insert(Violation violation) {
            Violation saved = new Violation(
                    (long) (entries.size() + 1),
                    violation.applicationId(),
                    violation.ruleId(),
                    violation.occurredAt(),
                    violation.actionTaken(),
                    violation.usedSeconds(),
                    violation.budgetSeconds(),
                    violation.details()
            );
            entries.add(saved);
            return saved;
        }
    }

    @Test
    public void warnsOnceAndEnforcesWhenBudgetExhausted() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-26T10:00:00Z"));
        InMemoryViolationDao violationDao = new InMemoryViolationDao();
        List<String> events = new ArrayList<>();

        EnforcementService.AlertSink alerts = new EnforcementService.AlertSink() {
            @Override
            public void warnNearLimit(TrackedApp app, long remainingSeconds, long budgetSeconds) {
                events.add("WARN:" + app.packageName());
            }

            @Override
            public void notifyBlocked(TrackedApp app, long usedSeconds, long budgetSeconds) {
                events.add("BLOCKED:" + app.packageName());
            }
        };

        EnforcementService.AppEnforcer enforcer = (app, used, budget) -> {
            events.add("ENFORCE:" + app.packageName());
            return ViolationAction.BLOCKED_TO_HOME;
        };

        EnforcementService service = new EnforcementService(violationDao, alerts, enforcer, clock);

        TrackedApp app = new TrackedApp(1L, "YouTube", "com.google.android.youtube", clock.instant());
        AppRule rule = new AppRule(1L, 1L, 600L, 120L, true, clock.instant());
        List<RuleService.AppWithRule> list = List.of(new RuleService.AppWithRule(app, rule));

        List<AppStatus> s1 = service.evaluateAndEnforce(list, "com.google.android.youtube", Map.of(1L, 500L));
        assertThat(s1.get(0).state()).isEqualTo(AppState.WARNING);
        assertThat(events).containsExactly("WARN:com.google.android.youtube");

        clock.advance(Duration.ofSeconds(10));
        List<AppStatus> s2 = service.evaluateAndEnforce(list, "com.google.android.youtube", Map.of(1L, 600L));
        assertThat(s2.get(0).state()).isEqualTo(AppState.EXHAUSTED);
        assertThat(events).containsExactly(
                "WARN:com.google.android.youtube",
                "ENFORCE:com.google.android.youtube",
                "BLOCKED:com.google.android.youtube"
        );
        assertThat(violationDao.entries).hasSize(2);
    }
}
