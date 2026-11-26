package com.killswitch.android.service;

import com.killswitch.android.data.dao.ApplicationDao;
import com.killswitch.android.data.dao.RuleDao;
import com.killswitch.android.data.model.AppRule;
import com.killswitch.android.data.model.TrackedApp;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Service layer managing tracked Android apps and their daily time-budget rules.
 */
public class RuleService {
    public record AppWithRule(TrackedApp app, AppRule rule) {
    }

    private final ApplicationDao applicationDao;
    private final RuleDao ruleDao;
    private final Clock clock;

    public RuleService(ApplicationDao applicationDao, RuleDao ruleDao, Clock clock) {
        this.applicationDao = applicationDao;
        this.ruleDao = ruleDao;
        this.clock = clock;
    }

    public AppWithRule createAppWithRule(
            String displayName,
            String packageName,
            long dailyBudgetSeconds,
            long warnThresholdSeconds,
            boolean enabled
    ) {
        String cleanName = requireNonBlank(displayName, "Display name");
        String cleanPackage = requireNonBlank(packageName, "Package name");
        validateBudget(dailyBudgetSeconds, warnThresholdSeconds);

        if (applicationDao.findByPackageName(cleanPackage).isPresent()) {
            throw new IllegalArgumentException("Watchlist already contains package: " + cleanPackage);
        }

        Instant now = clock.instant();
        TrackedApp app = applicationDao.insert(TrackedApp.create(cleanName, cleanPackage, now));
        AppRule rule = ruleDao.insert(AppRule.create(app.id(), dailyBudgetSeconds, warnThresholdSeconds, enabled, now));
        return new AppWithRule(app, rule);
    }

    public AppWithRule updateAppRule(
            long applicationId,
            String displayName,
            long dailyBudgetSeconds,
            long warnThresholdSeconds,
            boolean enabled
    ) {
        TrackedApp existingApp = applicationDao.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("Application not found: " + applicationId));
        AppRule existingRule = ruleDao.findByApplicationId(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("Rule not found for applicationId=" + applicationId));

        String cleanName = requireNonBlank(displayName, "Display name");
        validateBudget(dailyBudgetSeconds, warnThresholdSeconds);

        TrackedApp updatedApp = new TrackedApp(existingApp.id(), cleanName, existingApp.packageName(), existingApp.createdAt());
        applicationDao.update(updatedApp);

        AppRule updatedRule = new AppRule(
                existingRule.id(),
                applicationId,
                dailyBudgetSeconds,
                warnThresholdSeconds,
                enabled,
                clock.instant()
        );
        ruleDao.update(updatedRule);
        return new AppWithRule(updatedApp, updatedRule);
    }

    public void setRuleEnabled(long applicationId, boolean enabled) {
        Optional<AppRule> opt = ruleDao.findByApplicationId(applicationId);
        if (opt.isEmpty()) {
            return;
        }
        AppRule existing = opt.get();
        ruleDao.update(new AppRule(
                existing.id(),
                existing.applicationId(),
                existing.dailyBudgetSeconds(),
                existing.warnThresholdSeconds(),
                enabled,
                clock.instant()
        ));
    }

    public boolean deleteApplication(long applicationId) {
        return applicationDao.deleteById(applicationId);
    }

    public List<AppWithRule> listAppsWithRules() {
        List<TrackedApp> apps = applicationDao.findAll();
        Map<Long, AppRule> rulesByAppId = new LinkedHashMap<>();
        for (AppRule rule : ruleDao.findAll()) {
            rulesByAppId.put(rule.applicationId(), rule);
        }
        List<AppWithRule> result = new ArrayList<>(apps.size());
        for (TrackedApp app : apps) {
            AppRule rule = rulesByAppId.get(app.id());
            if (rule != null) {
                result.add(new AppWithRule(app, rule));
            }
        }
        return result;
    }

    private static String requireNonBlank(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(label + " must not be blank");
        }
        return value.trim();
    }

    private static void validateBudget(long dailyBudgetSeconds, long warnThresholdSeconds) {
        if (dailyBudgetSeconds <= 0) {
            throw new IllegalArgumentException("Daily budget must be greater than 0");
        }
        if (warnThresholdSeconds < 0) {
            throw new IllegalArgumentException("Warning threshold must be >= 0");
        }
        if (warnThresholdSeconds >= dailyBudgetSeconds) {
            throw new IllegalArgumentException("Warning threshold must be less than the daily budget");
        }
    }
}
