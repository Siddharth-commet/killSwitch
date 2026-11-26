package com.killswitch.android.service;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Process;
import androidx.core.content.ContextCompat;
import com.killswitch.android.data.dao.UsageSessionDao;
import com.killswitch.android.data.db.KillSwitchDbHelper;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Controls the armed state and the Master Self Kill Switch for the KillSwitch Android app itself.
 * Engaging the Self Kill Switch disarms auto-start, closes active tracking sessions,
 * stops the background ForegroundService, clears notifications, and optionally terminates the app process.
 */
public final class KillSwitchController {
    private static final String PREFS_NAME = "killswitch_self_control";
    private static final String KEY_ARMED = "self_kill_switch_armed";

    public interface StateListener {
        void onArmedStateChanged(boolean armed);
    }

    private static final List<StateListener> LISTENERS = new CopyOnWriteArrayList<>();

    private KillSwitchController() {
    }

    public static boolean isArmed(Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_ARMED, true);
    }

    public static void addListener(StateListener listener) {
        LISTENERS.add(listener);
    }

    public static void removeListener(StateListener listener) {
        LISTENERS.remove(listener);
    }

    /**
     * Arms KillSwitch protection and starts background monitoring.
     */
    public static void armAndStart(Context context) {
        Context appCtx = context.getApplicationContext();
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ARMED, true)
                .apply();
        notifyListeners(true);

        Intent serviceIntent = new Intent(appCtx, MonitorForegroundService.class);
        ContextCompat.startForegroundService(appCtx, serviceIntent);
    }

    /**
     * Master Self Kill Switch for the KillSwitch app itself:
     * 1. Disarms protection (prevents BootCompletedReceiver from restarting on reboot).
     * 2. Closes any open usage sessions cleanly in SQLite.
     * 3. Stops the persistent background service and clears notifications.
     * 4. Optionally terminates the app's own Android OS process.
     */
    public static void engageSelfKillSwitch(Context context, boolean terminateOwnProcess) {
        Context appCtx = context.getApplicationContext();
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ARMED, false)
                .apply();
        notifyListeners(false);

        try {
            UsageSessionDao sessionDao = new UsageSessionDao(KillSwitchDbHelper.getInstance(appCtx));
            sessionDao.closeAllOpenSessions(Instant.now());
        } catch (Exception ignored) {
        }

        Intent stopIntent = new Intent(appCtx, MonitorForegroundService.class);
        stopIntent.setAction(MonitorForegroundService.ACTION_STOP_SERVICE);
        appCtx.stopService(stopIntent);

        NotificationManager nm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.cancelAll();
        }

        if (terminateOwnProcess) {
            Process.killProcess(Process.myPid());
            System.exit(0);
        }
    }

    private static void notifyListeners(boolean armed) {
        for (StateListener listener : LISTENERS) {
            listener.onArmedStateChanged(armed);
        }
    }
}
