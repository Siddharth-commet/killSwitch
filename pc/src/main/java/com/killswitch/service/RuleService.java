package com.killswitch.service;

import com.killswitch.dao.ApplicationDao;
import com.killswitch.dao.RuleDao;
import com.killswitch.model.Application;
import com.killswitch.model.Rule;
import com.killswitch.process.ProcessScanner;
import com.killswitch.process.ProcessSnapshot;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Service layer for managing tracked applications and their daily budget rules.
 */
public class RuleService {
    private final ApplicationDao applicationDao;
    private final RuleDao ruleDao;
    private final Clock clock;

    public record AppWithRule(Application application, Rule rule) {
    }

    public record RunningProcessSummary(String executableName, String sampleCommand, int instanceCount) {
    }

    public RuleService(ApplicationDao applicationDao, RuleDao ruleDao, Clock clock) {
        this.applicationDao = applicationDao;
        this.ruleDao = ruleDao;
        this.clock = clock;
    }

    public AppWithRule createApplicationWithRule(
            String displayName,
            String rawProcessName,
            String executablePathHint,
            long dailyBudgetSeconds,
            long warnThresholdSeconds,
            int gracePeriodSeconds,
            boolean killDescendants,
            boolean enabled
    ) {
        String cleanName = requireNonBlank(displayName, "Display name");
        String normalizedProcess = normalizeAndValidateProcess(rawProcessName);
        validateRuleParameters(dailyBudgetSeconds, warnThresholdSeconds, gracePeriodSeconds);

        if (applicationDao.findByProcessName(normalizedProcess).isPresent()) {
            throw new IllegalArgumentException("An application rule already exists for process: " + normalizedProcess);
        }

        Instant now = clock.instant();
        String hint = executablePathHint != null && !executablePathHint.isBlank() ? executablePathHint.trim() : null;
        Application insertedApp = applicationDao.insert(
                Application.create(cleanName, normalizedProcess, hint, now)
        );
        Rule insertedRule = ruleDao.insert(
                Rule.create(
                        insertedApp.id(),
                        dailyBudgetSeconds,
                        warnThresholdSeconds,
                        gracePeriodSeconds,
                        killDescendants,
                        enabled,
                        now
                )
        );
        return new AppWithRule(insertedApp, insertedRule);
    }

    public AppWithRule updateApplicationAndRule(
            long applicationId,
            String displayName,
            String rawProcessName,
            String executablePathHint,
            long dailyBudgetSeconds,
            long warnThresholdSeconds,
            int gracePeriodSeconds,
            boolean killDescendants,
            boolean enabled
    ) {
        Application existingApp = applicationDao.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("Application not found: id=" + applicationId));
        Rule existingRule = ruleDao.findByApplicationId(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("Rule not found for applicationId=" + applicationId));

        String cleanName = requireNonBlank(displayName, "Display name");
        String normalizedProcess = normalizeAndValidateProcess(rawProcessName);
        validateRuleParameters(dailyBudgetSeconds, warnThresholdSeconds, gracePeriodSeconds);

        Optional<Application> collision = applicationDao.findByProcessName(normalizedProcess);
        if (collision.isPresent() && !collision.get().id().equals(applicationId)) {
            throw new IllegalArgumentException("Another rule already tracks process: " + normalizedProcess);
        }

        Instant now = clock.instant();
        String hint = executablePathHint != null && !executablePathHint.isBlank() ? executablePathHint.trim() : null;
        Application updatedApp = new Application(
                existingApp.id(),
                cleanName,
                normalizedProcess,
                hint,
                existingApp.createdAt()
        );
        applicationDao.update(updatedApp);

        Rule updatedRule = new Rule(
                existingRule.id(),
                applicationId,
                dailyBudgetSeconds,
                warnThresholdSeconds,
                gracePeriodSeconds,
                killDescendants,
                enabled,
                now
        );
        ruleDao.update(updatedRule);
        return new AppWithRule(updatedApp, updatedRule);
    }

    public Rule setRuleEnabled(long applicationId, boolean enabled) {
        Rule existing = ruleDao.findByApplicationId(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("Rule not found for applicationId=" + applicationId));
        Rule updated = new Rule(
                existing.id(),
                existing.applicationId(),
                existing.dailyBudgetSeconds(),
                existing.warnThresholdSeconds(),
                existing.gracePeriodSeconds(),
                existing.killDescendants(),
                enabled,
                clock.instant()
        );
        ruleDao.update(updated);
        return updated;
    }

    public boolean deleteApplication(long applicationId) {
        return applicationDao.deleteById(applicationId);
    }

    public List<AppWithRule> listApplicationsWithRules() {
        List<Application> apps = applicationDao.findAll();
        Map<Long, Rule> rulesByAppId = new LinkedHashMap<>();
        for (Rule rule : ruleDao.findAll()) {
            rulesByAppId.put(rule.applicationId(), rule);
        }
        List<AppWithRule> result = new ArrayList<>(apps.size());
        for (Application app : apps) {
            Rule rule = rulesByAppId.get(app.id());
            if (rule != null) {
                result.add(new AppWithRule(app, rule));
            }
        }
        return result;
    }

    public List<RunningProcessSummary> listRunningProcessSummaries(ProcessScanner scanner) {
        List<ProcessSnapshot> snapshots = scanner.scanRunningProcesses();
        Map<String, List<ProcessSnapshot>> grouped = new LinkedHashMap<>();
        for (ProcessSnapshot snapshot : snapshots) {
            grouped.computeIfAbsent(snapshot.executableName(), k -> new ArrayList<>()).add(snapshot);
        }
        List<RunningProcessSummary> summaries = new ArrayList<>(grouped.size());
        for (Map.Entry<String, List<ProcessSnapshot>> entry : grouped.entrySet()) {
            List<ProcessSnapshot> list = entry.getValue();
            summaries.add(new RunningProcessSummary(entry.getKey(), list.get(0).command(), list.size()));
        }
        summaries.sort(Comparator.comparing(RunningProcessSummary::executableName));
        return summaries;
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value.trim();
    }

    private static String normalizeAndValidateProcess(String rawProcessName) {
        String normalized = ProcessSnapshot.normalizeExecutableName(rawProcessName);
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Process executable name must not be blank");
        }
        return normalized;
    }

    private static void validateRuleParameters(long dailyBudgetSeconds, long warnThresholdSeconds, int gracePeriodSeconds) {
        if (dailyBudgetSeconds <= 0) {
            throw new IllegalArgumentException("Daily budget must be greater than 0 seconds");
        }
        if (warnThresholdSeconds < 0) {
            throw new IllegalArgumentException("Warning threshold must be >= 0 seconds");
        }
        if (warnThresholdSeconds >= dailyBudgetSeconds) {
            throw new IllegalArgumentException("Warning threshold must be less than the daily budget");
        }
        if (gracePeriodSeconds < 0) {
            throw new IllegalArgumentException("Grace period must be >= 0 seconds");
        }
    }
}
