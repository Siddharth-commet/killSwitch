package com.killswitch.android.service;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import com.killswitch.android.data.model.InstalledAndroidApp;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Discovers launchable installed applications on Android via {@link PackageManager},
 * excluding KillSwitch itself so it cannot accidentally track or terminate itself via rules.
 */
public class InstalledAppsProvider {
    private final Context context;

    public InstalledAppsProvider(Context context) {
        this.context = context.getApplicationContext();
    }

    public List<InstalledAndroidApp> loadInstalledLaunchableApps() {
        PackageManager pm = context.getPackageManager();
        String selfPackage = context.getPackageName();

        Intent launcherIntent = new Intent(Intent.ACTION_MAIN);
        launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);

        List<ResolveInfo> resolved = pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL);
        Map<String, InstalledAndroidApp> byPackage = new LinkedHashMap<>();

        for (ResolveInfo info : resolved) {
            if (info.activityInfo == null || info.activityInfo.applicationInfo == null) {
                continue;
            }
            ApplicationInfo appInfo = info.activityInfo.applicationInfo;
            String pkg = appInfo.packageName;
            if (pkg == null || pkg.equals(selfPackage) || byPackage.containsKey(pkg)) {
                continue;
            }

            CharSequence labelSeq = info.loadLabel(pm);
            String displayName = labelSeq != null ? labelSeq.toString().trim() : pkg;
            if (displayName.isEmpty()) {
                displayName = pkg;
            }
            Drawable icon = info.loadIcon(pm);
            boolean isSystem = (appInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;

            byPackage.put(pkg, new InstalledAndroidApp(displayName, pkg, icon, isSystem));
        }

        List<InstalledAndroidApp> result = new ArrayList<>(byPackage.values());
        result.sort(Comparator.comparing(InstalledAndroidApp::displayName, String.CASE_INSENSITIVE_ORDER));
        return result;
    }
}
