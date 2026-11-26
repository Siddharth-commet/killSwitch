package com.killswitch.service;

import com.killswitch.dao.ViolationDao;
import com.killswitch.model.AppState;
import com.killswitch.model.Application;
import com.killswitch.model.ApplicationStatus;
import com.killswitch.model.Rule;
import com.killswitch.model.Violation;
import com.killswitch.model.ViolationAction;
import com.killswitch.process.ProcessSnapshot;
import com.killswitch.process.ProcessTerminator;
import com.killswitch.process.TerminationResult;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Evaluates daily time budgets, issues near-limit warnings, and closes applications
 * when their daily budget is exhausted.
 */
public class EnforcementService {
    private static final Duration NOTIFICATION_COOLDOWN = Duration.ofSeconds(10);

    private final ProcessTerminator processTerminator;
    private final ViolationDao violationDao;
    private final NotificationService notificationService;
    private final Clock clock;

    // Tracks whether a near-limit warning was already emitted for (appId -> date+ruleUpdatedAt key)
    private final Map<Long, String> warnedTokens = new HashMap<>();
    private final Map<Long, Instant> lastTerminationNotice = new HashMap<>();

    public EnforcementService(
            ProcessTerminator processTerminator,
            ViolationDao violationDao,
            NotificationService notificationService,
            Clock clock
    ) {
        this.processTerminator = processTerminator;
        this.violationDao = violationDao;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    public synchronized List<ApplicationStatus> evaluateAndEnforce(
            List<RuleService.AppWithRule> appsWithRules,
            Map<String, List<ProcessSnapshot>> runningByProcessName,
            Map<Long, Long> todayUsageByAppId
    ) {
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, clock.getZone());
        List<ApplicationStatus> statuses = new ArrayList<>(appsWithRules.size());

        for (RuleService.AppWithRule item : appsWithRules) {
            Application app = item.application();
            Rule rule = item.rule();
            long usedSeconds = todayUsageByAppId.getOrDefault(app.id(), 0L);
            long remainingSeconds = Math.max(0L, rule.dailyBudgetSeconds() - usedSeconds);
            double percentUsed = Math.min(100.0, (usedSeconds * 100.0) / rule.dailyBudgetSeconds());

            List<ProcessSnapshot> running = runningByProcessName.getOrDefault(app.processName(), List.of());
            List<Long> runningPids = running.stream().map(ProcessSnapshot::pid).toList();

            if (!rule.enabled()) {
                statuses.add(new ApplicationStatus(
                        app, rule, usedSeconds, remainingSeconds, percentUsed, runningPids, AppState.DISABLED
                ));
                continue;
            }

            if (usedSeconds >= rule.dailyBudgetSeconds()) {
                List<Long> remainingPids = new ArrayList<>(runningPids);
                if (!running.isEmpty()) {
                    remainingPids = enforceExhaustedBudget(app, rule, running, usedSeconds, now);
                }
                statuses.add(new ApplicationStatus(
                        app, rule, usedSeconds, 0L, 100.0, remainingPids, AppState.EXHAUSTED
                ));
                continue;
            }

            boolean inWarningZone = rule.warnThresholdSeconds() > 0 && remainingSeconds <= rule.warnThresholdSeconds();
            if (inWarningZone && !running.isEmpty()) {
                String token = today + ":" + rule.updatedAt();
                if (!token.equals(warnedTokens.get(app.id()))) {
                    warnedTokens.put(app.id(), token);
                    long primaryPid = running.get(0).pid();
                    violationDao.insert(Violation.create(
                            app.id(),
                            rule.id(),
                            now,
                            ViolationAction.WARNED,
                            usedSeconds,
                            rule.dailyBudgetSeconds(),
                            primaryPid,
                            "Remaining budget: " + DurationFormatter.formatSeconds(remainingSeconds)
                    ));
                    notificationService.warnNearLimit(app, remainingSeconds, rule.dailyBudgetSeconds());
                }
                statuses.add(new ApplicationStatus(
                        app, rule, usedSeconds, remainingSeconds, percentUsed, runningPids, AppState.WARNING
                ));
                continue;
            }

            AppState state = running.isEmpty() ? AppState.IDLE : AppState.RUNNING;
            statuses.add(new ApplicationStatus(
                    app, rule, usedSeconds, remainingSeconds, percentUsed, runningPids, state
            ));
        }

        return statuses;
    }

    private List<Long> enforceExhaustedBudget(
            Application app,
            Rule rule,
            List<ProcessSnapshot> running,
            long usedSeconds,
            Instant now
    ) {
        List<Long> survivingPids = new ArrayList<>();
        ViolationAction summaryAction = null;
        String summaryDetails = null;

        for (ProcessSnapshot proc : running) {
            TerminationResult result = processTerminator.terminate(
                    proc.pid(),
                    rule.gracePeriodSeconds(),
                    rule.killDescendants()
            );

            if (result.outcome() == TerminationResult.Outcome.ALREADY_EXITED) {
                continue;
            }

            ViolationAction action = switch (result.outcome()) {
                case GRACEFUL_TERMINATED -> ViolationAction.GRACEFUL_TERMINATED;
                case FORCE_TERMINATED -> ViolationAction.FORCE_TERMINATED;
                case FAILED -> ViolationAction.TERMINATION_FAILED;
                case ALREADY_EXITED -> ViolationAction.GRACEFUL_TERMINATED;
            };

            if (!result.isTerminated()) {
                survivingPids.add(proc.pid());
            }

            String details = result.descendantsSignaled() > 0
                    ? result.message() + " (descendants signaled: " + result.descendantsSignaled() + ")"
                    : result.message();

            violationDao.insert(Violation.create(
                    app.id(),
                    rule.id(),
                    now,
                    action,
                    usedSeconds,
                    rule.dailyBudgetSeconds(),
                    proc.pid(),
                    details
            ));

            summaryAction = action;
            summaryDetails = details;
        }

        if (summaryAction != null) {
            Instant lastNotice = lastTerminationNotice.get(app.id());
            if (lastNotice == null || Duration.between(lastNotice, now).compareTo(NOTIFICATION_COOLDOWN) >= 0) {
                lastTerminationNotice.put(app.id(), now);
                notificationService.notifyTerminated(
                        app, summaryAction, usedSeconds, rule.dailyBudgetSeconds(), summaryDetails
                );
            }
        }

        return survivingPids;
    }
}
