package com.killswitch.service;

import com.killswitch.model.Application;
import com.killswitch.model.ViolationAction;

/**
 * Delivers user-facing alerts when an application nears or exhausts its daily budget.
 */
public interface NotificationService {
    void warnNearLimit(Application application, long remainingSeconds, long budgetSeconds);

    void notifyTerminated(Application application, ViolationAction action, long usedSeconds, long budgetSeconds, String details);

    void notifyInfo(String title, String message);
}
