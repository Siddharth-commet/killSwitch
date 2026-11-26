package com.killswitch.android.service;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Process;

/**
 * Queries Android {@link UsageStatsManager} to detect the active foreground application package.
 */
public class AppUsageStatsScanner {
    private static final long LOOKBACK_WINDOW_MS = 60_000L;

    private final Context context;
    private volatile String lastKnownForegroundPackage;

    public AppUsageStatsScanner(Context context) {
        this.context = context.getApplicationContext();
    }

    public static boolean hasUsageStatsPermission(Context context) {
        AppOpsManager appOps = (AppOpsManager) context.getSystemService(Context.APP_OPS_SERVICE);
        if (appOps == null) {
            return false;
        }
        int mode = appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.getPackageName()
        );
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    public void updateForegroundFromAccessibility(String packageName) {
        if (packageName != null && !packageName.isBlank()) {
            this.lastKnownForegroundPackage = packageName;
        }
    }

    /**
     * Returns the package name currently in the foreground, or null if unavailable.
     */
    public String detectForegroundPackage() {
        if (!hasUsageStatsPermission(context)) {
            return lastKnownForegroundPackage;
        }
        UsageStatsManager usm = (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
        if (usm == null) {
            return lastKnownForegroundPackage;
        }

        long end = System.currentTimeMillis();
        long start = end - LOOKBACK_WINDOW_MS;
        UsageEvents events = usm.queryEvents(start, end);
        if (events == null) {
            return lastKnownForegroundPackage;
        }

        UsageEvents.Event event = new UsageEvents.Event();
        String latestPkg = null;
        long latestTs = -1L;

        while (events.hasNextEvent()) {
            events.getNextEvent(event);
            int type = event.getEventType();
            if ((type == UsageEvents.Event.ACTIVITY_RESUMED || type == UsageEvents.Event.MOVE_TO_FOREGROUND)
                    && event.getTimeStamp() >= latestTs) {
                latestTs = event.getTimeStamp();
                latestPkg = event.getPackageName();
            }
        }

        if (latestPkg != null) {
            lastKnownForegroundPackage = latestPkg;
        }
        return lastKnownForegroundPackage;
    }
}
