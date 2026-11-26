package com.killswitch.service;

import com.killswitch.model.ApplicationStatus;
import com.killswitch.process.ProcessScanner;
import com.killswitch.process.ProcessSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Coordinates periodic process scanning, usage session recording, budget enforcement,
 * and UI status notifications.
 */
public class MonitorCoordinator {
    private static final Logger log = LoggerFactory.getLogger(MonitorCoordinator.class);

    public interface Listener {
        void onStatusesUpdated(List<ApplicationStatus> statuses);

        default void onMonitorStateChanged(boolean paused) {
        }
    }

    private final RuleService ruleService;
    private final UsageTrackerService usageTrackerService;
    private final EnforcementService enforcementService;
    private final ProcessScanner processScanner;
    private final long pollIntervalSeconds;

    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final AtomicBoolean paused = new AtomicBoolean(false);
    private final AtomicBoolean started = new AtomicBoolean(false);
    private volatile List<ApplicationStatus> latestStatuses = List.of();
    private ScheduledExecutorService executor;

    public MonitorCoordinator(
            RuleService ruleService,
            UsageTrackerService usageTrackerService,
            EnforcementService enforcementService,
            ProcessScanner processScanner,
            long pollIntervalSeconds
    ) {
        this.ruleService = ruleService;
        this.usageTrackerService = usageTrackerService;
        this.enforcementService = enforcementService;
        this.processScanner = processScanner;
        this.pollIntervalSeconds = Math.max(1L, pollIntervalSeconds);
    }

    public void addListener(Listener listener) {
        listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public void start() {
        if (!started.compareAndSet(false, true)) {
            return;
        }
        usageTrackerService.initialize();
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "killswitch-monitor");
            t.setDaemon(true);
            return t;
        });
        executor.scheduleAtFixedRate(this::safeTick, 0L, pollIntervalSeconds, TimeUnit.SECONDS);
    }

    public void stop() {
        if (!started.compareAndSet(true, false)) {
            return;
        }
        if (executor != null) {
            executor.shutdownNow();
        }
        usageTrackerService.shutdown();
    }

    public void setPaused(boolean value) {
        if (paused.getAndSet(value) != value) {
            if (value) {
                usageTrackerService.shutdown();
            }
            for (Listener listener : listeners) {
                listener.onMonitorStateChanged(value);
            }
            refreshStatusesOnly();
        }
    }

    public boolean isPaused() {
        return paused.get();
    }

    public List<ApplicationStatus> getLatestStatuses() {
        return latestStatuses;
    }

    /**
     * Runs one complete scan -> track -> enforce cycle synchronously.
     */
    public synchronized List<ApplicationStatus> tick() {
        List<RuleService.AppWithRule> appsWithRules = ruleService.listApplicationsWithRules();
        List<ProcessSnapshot> scanned = processScanner.scanRunningProcesses();
        Map<String, List<ProcessSnapshot>> runningByName = groupByProcessName(scanned);

        if (paused.get()) {
            // While paused, do not accumulate time or enforce rules; just compute read-only statuses.
            return refreshWithScan(appsWithRules, runningByName);
        }

        var applications = appsWithRules.stream().map(RuleService.AppWithRule::application).toList();
        Map<Long, Long> todayUsage = usageTrackerService.recordTick(applications, runningByName);
        List<ApplicationStatus> statuses = enforcementService.evaluateAndEnforce(
                appsWithRules, runningByName, todayUsage
        );
        latestStatuses = statuses;
        notifyListeners(statuses);
        return statuses;
    }

    public synchronized List<ApplicationStatus> refreshStatusesOnly() {
        List<RuleService.AppWithRule> appsWithRules = ruleService.listApplicationsWithRules();
        Map<String, List<ProcessSnapshot>> runningByName = groupByProcessName(processScanner.scanRunningProcesses());
        return refreshWithScan(appsWithRules, runningByName);
    }

    private List<ApplicationStatus> refreshWithScan(
            List<RuleService.AppWithRule> appsWithRules,
            Map<String, List<ProcessSnapshot>> runningByName
    ) {
        Map<Long, Long> todayUsage = usageTrackerService.getTodayUsageByAppId();
        List<ApplicationStatus> statuses = new ArrayList<>(appsWithRules.size());
        for (var item : appsWithRules) {
            long existingUsed = todayUsage.getOrDefault(item.application().id(), 0L);
            List<Long> pids = runningByName.getOrDefault(item.application().processName(), List.of())
                    .stream().map(ProcessSnapshot::pid).toList();
            long budget = item.rule().dailyBudgetSeconds();
            long remaining = Math.max(0L, budget - existingUsed);
            double pct = Math.min(100.0, (existingUsed * 100.0) / budget);
            var state = !item.rule().enabled()
                    ? com.killswitch.model.AppState.DISABLED
                    : (existingUsed >= budget
                        ? com.killswitch.model.AppState.EXHAUSTED
                        : (pids.isEmpty()
                            ? com.killswitch.model.AppState.IDLE
                            : (item.rule().warnThresholdSeconds() > 0 && remaining <= item.rule().warnThresholdSeconds()
                                ? com.killswitch.model.AppState.WARNING
                                : com.killswitch.model.AppState.RUNNING)));
            statuses.add(new ApplicationStatus(item.application(), item.rule(), existingUsed, remaining, pct, pids, state));
        }
        latestStatuses = statuses;
        notifyListeners(statuses);
        return statuses;
    }

    private void safeTick() {
        try {
            tick();
        } catch (Exception e) {
            log.error("Error in KillSwitch monitor tick", e);
        }
    }

    private void notifyListeners(List<ApplicationStatus> statuses) {
        for (Listener listener : listeners) {
            try {
                listener.onStatusesUpdated(statuses);
            } catch (Exception e) {
                log.warn("Monitor listener threw exception", e);
            }
        }
    }

    private static Map<String, List<ProcessSnapshot>> groupByProcessName(List<ProcessSnapshot> scanned) {
        Map<String, List<ProcessSnapshot>> grouped = new HashMap<>();
        for (ProcessSnapshot snap : scanned) {
            grouped.computeIfAbsent(snap.executableName(), k -> new ArrayList<>()).add(snap);
        }
        return grouped;
    }
}
