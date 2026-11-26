package com.killswitch.android.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import com.killswitch.android.R;
import com.killswitch.android.data.dao.ApplicationDao;
import com.killswitch.android.data.dao.RuleDao;
import com.killswitch.android.data.dao.UsageSessionDao;
import com.killswitch.android.data.dao.ViolationDao;
import com.killswitch.android.data.db.KillSwitchDbHelper;
import com.killswitch.android.data.model.AppStatus;
import com.killswitch.android.data.model.TrackedApp;
import com.killswitch.android.ui.MainActivity;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Persistent background ForegroundService that tracks foreground app usage, warns near limits,
 * enforces budget exhaustion, and exposes a one-tap Self Kill Switch action in its notification.
 */
public class MonitorForegroundService extends Service implements EnforcementService.AlertSink {
    public static final String ACTION_STOP_SERVICE = "com.killswitch.android.action.STOP_SERVICE";
    public static final String ACTION_SELF_KILL_SWITCH = "com.killswitch.android.action.SELF_KILL_SWITCH";

    private static final String CHANNEL_MONITOR = "killswitch_monitor";
    private static final String CHANNEL_ALERTS = "killswitch_alerts";
    private static final int FOREGROUND_NOTIFICATION_ID = 1001;
    private static final long POLL_INTERVAL_SECONDS = 2L;

    public interface StatusListener {
        void onStatusesUpdated(List<AppStatus> statuses);
    }

    private static final List<StatusListener> STATUS_LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile List<AppStatus> latestStatuses = List.of();
    private static volatile MonitorForegroundService runningInstance;

    private RuleService ruleService;
    private UsageTrackerService usageTrackerService;
    private EnforcementService enforcementService;
    private AppUsageStatsScanner scanner;
    private ScheduledExecutorService scheduler;

    public static void addStatusListener(StatusListener listener) {
        STATUS_LISTENERS.add(listener);
    }

    public static void removeStatusListener(StatusListener listener) {
        STATUS_LISTENERS.remove(listener);
    }

    public static List<AppStatus> getLatestStatuses() {
        return latestStatuses;
    }

    @Nullable
    public static MonitorForegroundService getRunningInstance() {
        return runningInstance;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        runningInstance = this;
        createNotificationChannels();

        Clock clock = Clock.systemDefaultZone();
        KillSwitchDbHelper db = KillSwitchDbHelper.getInstance(this);
        ApplicationDao appDao = new ApplicationDao(db);
        RuleDao ruleDao = new RuleDao(db);
        UsageSessionDao sessionDao = new UsageSessionDao(db);
        ViolationDao violationDao = new ViolationDao(db);

        ruleService = new RuleService(appDao, ruleDao, clock);
        usageTrackerService = new UsageTrackerService(sessionDao, clock);
        usageTrackerService.initialize();
        scanner = new AppUsageStatsScanner(this);
        AppBlocker blocker = new AppBlocker(this);
        enforcementService = new EnforcementService(violationDao, this, blocker, clock);

        startForeground(FOREGROUND_NOTIFICATION_ID, buildPersistentNotification(0));

        scheduler = Executors.newSingleThreadScheduledExecutor();
        scheduler.scheduleWithFixedDelay(this::safeTick, 0L, POLL_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String action = intent.getAction();
            if (ACTION_SELF_KILL_SWITCH.equals(action)) {
                KillSwitchController.engageSelfKillSwitch(this, true);
                return START_NOT_STICKY;
            }
            if (ACTION_STOP_SERVICE.equals(action) || !KillSwitchController.isArmed(this)) {
                shutdownService();
                return START_NOT_STICKY;
            }
        } else if (!KillSwitchController.isArmed(this)) {
            shutdownService();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        runningInstance = null;
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
        if (usageTrackerService != null) {
            usageTrackerService.shutdown();
        }
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    public void updateAccessibilityForeground(String packageName) {
        if (scanner != null) {
            scanner.updateForegroundFromAccessibility(packageName);
        }
    }

    private void safeTick() {
        try {
            if (!KillSwitchController.isArmed(this)) {
                shutdownService();
                return;
            }
            List<RuleService.AppWithRule> appsWithRules = ruleService.listAppsWithRules();
            List<TrackedApp> apps = appsWithRules.stream().map(RuleService.AppWithRule::app).toList();
            String fgPackage = scanner.detectForegroundPackage();

            Map<Long, Long> todayUsage = usageTrackerService.recordTick(apps, fgPackage);
            List<AppStatus> statuses = enforcementService.evaluateAndEnforce(appsWithRules, fgPackage, todayUsage);
            latestStatuses = statuses;

            for (StatusListener listener : STATUS_LISTENERS) {
                listener.onStatusesUpdated(statuses);
            }

            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(FOREGROUND_NOTIFICATION_ID, buildPersistentNotification(appsWithRules.size()));
            }
        } catch (Exception ignored) {
        }
    }

    private void shutdownService() {
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void createNotificationChannels() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        NotificationChannel monitorChannel = new NotificationChannel(
                CHANNEL_MONITOR,
                getString(R.string.channel_monitor_name),
                NotificationManager.IMPORTANCE_LOW
        );
        monitorChannel.setDescription(getString(R.string.channel_monitor_desc));
        nm.createNotificationChannel(monitorChannel);

        NotificationChannel alertChannel = new NotificationChannel(
                CHANNEL_ALERTS,
                getString(R.string.channel_alerts_name),
                NotificationManager.IMPORTANCE_HIGH
        );
        alertChannel.setDescription(getString(R.string.channel_alerts_desc));
        nm.createNotificationChannel(alertChannel);
    }

    private Notification buildPersistentNotification(int trackedCount) {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent openPending = PendingIntent.getActivity(
                this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent killIntent = new Intent(this, MonitorForegroundService.class);
        killIntent.setAction(ACTION_SELF_KILL_SWITCH);
        PendingIntent killPending = PendingIntent.getService(
                this, 1, killIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        String contentText = trackedCount == 0
                ? "Running in background — no apps on watchlist yet"
                : "Monitoring " + trackedCount + " watched app(s) in background";

        return new NotificationCompat.Builder(this, CHANNEL_MONITOR)
                .setSmallIcon(R.drawable.ic_killswitch)
                .setContentTitle(getString(R.string.notif_monitor_title))
                .setContentText(contentText)
                .setOngoing(true)
                .setContentIntent(openPending)
                .addAction(R.drawable.ic_power_off, getString(R.string.action_self_kill_switch), killPending)
                .build();
    }

    @Override
    public void warnNearLimit(TrackedApp app, long remainingSeconds, long budgetSeconds) {
        postAlertNotification(
                app.id().intValue() + 2000,
                "Time Budget Warning: " + app.displayName(),
                DurationFormatter.formatSeconds(remainingSeconds) + " left of "
                        + DurationFormatter.formatMinutesCompact(budgetSeconds) + " daily limit."
        );
    }

    @Override
    public void notifyBlocked(TrackedApp app, long usedSeconds, long budgetSeconds) {
        postAlertNotification(
                app.id().intValue() + 5000,
                "Daily Budget Exhausted: " + app.displayName(),
                "Used " + DurationFormatter.formatSeconds(usedSeconds) + " / "
                        + DurationFormatter.formatMinutesCompact(budgetSeconds) + ". App closed."
        );
    }

    private void postAlertNotification(int id, String title, String text) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        Notification notif = new NotificationCompat.Builder(this, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_killswitch)
                .setContentTitle(title)
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build();
        nm.notify(id, notif);
    }
}
