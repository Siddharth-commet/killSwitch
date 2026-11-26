package com.killswitch.android.service;

import com.killswitch.android.data.dao.ViolationDao;
import com.killswitch.android.data.model.AppRule;
import com.killswitch.android.data.model.AppState;
import com.killswitch.android.data.model.AppStatus;
import com.killswitch.android.data.model.TrackedApp;
import com.killswitch.android.data.model.Violation;
import com.killswitch.android.data.model.ViolationAction;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Evaluates daily time budgets, triggers near-limit warnings, and enforces blocking/closing
 * when a watched Android app exhausts its budget.
 */
public class EnforcementService {
    public interface AlertSink {
        void warnNearLimit(TrackedApp app, long remainingSeconds, long budgetSeconds);

        void notifyBlocked(TrackedApp app, long usedSeconds, long budgetSeconds);
    }

    public interface AppEnforcer {
        ViolationAction enforceBudgetExhausted(TrackedApp app, long usedSeconds, long budgetSeconds);
    }

    private static final Duration ENFORCEMENT_COOLDOWN = Duration.ofSeconds(4);

    private final ViolationDao violationDao;
    private final AlertSink alertSink;
    private final AppEnforcer appEnforcer;
    private final Clock clock;

    private final Map<Long, String> warnedTokens = new HashMap<>();
    private final Map<Long, Instant> lastEnforcementTime = new HashMap<>();

    public EnforcementService(
            ViolationDao violationDao,
            AlertSink alertSink,
            AppEnforcer appEnforcer,
            Clock clock
    ) {
        this.violationDao = violationDao;
        this.alertSink = alertSink;
        this.appEnforcer = appEnforcer;
        this.clock = clock;
    }

    public synchronized List<AppStatus> evaluateAndEnforce(
            List<RuleService.AppWithRule> appsWithRules,
            String foregroundPackage,
            Map<Long, Long> todayUsageByAppId
    ) {
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, clock.getZone());
        List<AppStatus> statuses = new ArrayList<>(appsWithRules.size());

        for (RuleService.AppWithRule entry : appsWithRules) {
            TrackedApp app = entry.app();
            AppRule rule = entry.rule();
            long usedSeconds = todayUsageByAppId.getOrDefault(app.id(), 0L);
            long remainingSeconds = Math.max(0L, rule.dailyBudgetSeconds() - usedSeconds);
            double percentUsed = Math.min(100.0, (usedSeconds * 100.0) / rule.dailyBudgetSeconds());
            boolean inForeground = foregroundPackage != null && foregroundPackage.equals(app.packageName());

            if (!rule.enabled()) {
                statuses.add(new AppStatus(app, rule, usedSeconds, remainingSeconds, percentUsed, AppState.DISABLED));
                continue;
            }

            if (usedSeconds >= rule.dailyBudgetSeconds()) {
                if (inForeground && canEnforceNow(app.id(), now)) {
                    lastEnforcementTime.put(app.id(), now);
                    ViolationAction action = appEnforcer.enforceBudgetExhausted(app, usedSeconds, rule.dailyBudgetSeconds());
                    violationDao.insert(Violation.create(
                            app.id(),
                            rule.id(),
                            now,
                            action,
                            usedSeconds,
                            rule.dailyBudgetSeconds(),
                            "Budget exhausted in foreground"
                    ));
                    alertSink.notifyBlocked(app, usedSeconds, rule.dailyBudgetSeconds());
                }
                statuses.add(new AppStatus(app, rule, usedSeconds, 0L, 100.0, AppState.EXHAUSTED));
                continue;
            }

            boolean inWarningZone = rule.warnThresholdSeconds() > 0 && remainingSeconds <= rule.warnThresholdSeconds();
            if (inWarningZone && inForeground) {
                String token = today + ":" + rule.updatedAt();
                if (!token.equals(warnedTokens.get(app.id()))) {
                    warnedTokens.put(app.id(), token);
                    violationDao.insert(Violation.create(
                            app.id(),
                            rule.id(),
                            now,
                            ViolationAction.WARNED,
                            usedSeconds,
                            rule.dailyBudgetSeconds(),
                            "Remaining budget: " + DurationFormatter.formatSeconds(remainingSeconds)
                    ));
                    alertSink.warnNearLimit(app, remainingSeconds, rule.dailyBudgetSeconds());
                }
                statuses.add(new AppStatus(app, rule, usedSeconds, remainingSeconds, percentUsed, AppState.WARNING));
                continue;
            }

            AppState state = inForeground ? AppState.FOREGROUND : AppState.IDLE;
            statuses.add(new AppStatus(app, rule, usedSeconds, remainingSeconds, percentUsed, state));
        }

        return statuses;
    }

    private boolean canEnforceNow(long appId, Instant now) {
        Instant prev = lastEnforcementTime.get(appId);
        return prev == null || Duration.between(prev, now).compareTo(ENFORCEMENT_COOLDOWN) >= 0;
    }
}
