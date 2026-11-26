package com.killswitch.android.service;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import com.killswitch.android.data.model.TrackedApp;
import com.killswitch.android.data.model.ViolationAction;
import com.killswitch.android.ui.BlockOverlayActivity;

/**
 * Enforces budget exhaustion on Android by returning to Home (when Accessibility is enabled),
 * terminating background processes, and launching the full-screen {@link BlockOverlayActivity}.
 */
public class AppBlocker implements EnforcementService.AppEnforcer {
    private final Context context;

    public AppBlocker(Context context) {
        this.context = context.getApplicationContext();
    }

    @Override
    public ViolationAction enforceBudgetExhausted(TrackedApp app, long usedSeconds, long budgetSeconds) {
        // Never block KillSwitch itself via rule enforcement
        if (context.getPackageName().equals(app.packageName())) {
            return ViolationAction.ENFORCEMENT_FAILED;
        }

        boolean wentHome = false;
        KillSwitchAccessibilityService acc = KillSwitchAccessibilityService.getActiveInstance();
        if (acc != null) {
            wentHome = acc.navigateHome();
        }

        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            am.killBackgroundProcesses(app.packageName());
        }

        Intent overlay = new Intent(context, BlockOverlayActivity.class);
        overlay.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        overlay.putExtra(BlockOverlayActivity.EXTRA_APP_NAME, app.displayName());
        overlay.putExtra(BlockOverlayActivity.EXTRA_PACKAGE_NAME, app.packageName());
        overlay.putExtra(BlockOverlayActivity.EXTRA_USED_SECONDS, usedSeconds);
        overlay.putExtra(BlockOverlayActivity.EXTRA_BUDGET_SECONDS, budgetSeconds);
        context.startActivity(overlay);

        return wentHome ? ViolationAction.BLOCKED_TO_HOME : ViolationAction.KILLED_BACKGROUND;
    }
}
