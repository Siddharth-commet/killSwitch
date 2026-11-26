package com.killswitch.android.service;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

/**
 * Optional AccessibilityService providing instant foreground package detection
 * and GLOBAL_ACTION_HOME navigation when a watched app exhausts its daily budget.
 */
public class KillSwitchAccessibilityService extends AccessibilityService {
    private static volatile KillSwitchAccessibilityService activeInstance;

    public static KillSwitchAccessibilityService getActiveInstance() {
        return activeInstance;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        activeInstance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!KillSwitchController.isArmed(this)) {
            return;
        }
        if (event != null && event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && event.getPackageName() != null) {
            MonitorForegroundService svc = MonitorForegroundService.getRunningInstance();
            if (svc != null) {
                svc.updateAccessibilityForeground(event.getPackageName().toString());
            }
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        if (activeInstance == this) {
            activeInstance = null;
        }
        super.onDestroy();
    }

    public boolean navigateHome() {
        if (!KillSwitchController.isArmed(this)) {
            return false;
        }
        return performGlobalAction(GLOBAL_ACTION_HOME);
    }
}
