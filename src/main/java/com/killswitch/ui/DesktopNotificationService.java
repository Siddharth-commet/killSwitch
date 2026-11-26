package com.killswitch.ui;

import com.killswitch.model.Application;
import com.killswitch.model.ViolationAction;
import com.killswitch.service.DurationFormatter;
import com.killswitch.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.TrayIcon;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Dispatches desktop alerts to the SystemTray (when available) and in-app UI listeners.
 */
public class DesktopNotificationService implements NotificationService {
    private static final Logger log = LoggerFactory.getLogger(DesktopNotificationService.class);

    public interface AlertListener {
        void onAlert(String title, String message, boolean warning);
    }

    private final List<AlertListener> listeners = new CopyOnWriteArrayList<>();
    private volatile TrayManager trayManager;

    public void setTrayManager(TrayManager trayManager) {
        this.trayManager = trayManager;
    }

    public void addAlertListener(AlertListener listener) {
        listeners.add(listener);
    }

    @Override
    public void warnNearLimit(Application application, long remainingSeconds, long budgetSeconds) {
        String title = "Time Budget Warning: " + application.displayName();
        String message = String.format(
                "%s has %s remaining out of its %s daily budget.",
                application.displayName(),
                DurationFormatter.formatSeconds(remainingSeconds),
                DurationFormatter.formatMinutesCompact(budgetSeconds)
        );
        emit(title, message, TrayIcon.MessageType.WARNING, true);
    }

    @Override
    public void notifyTerminated(
            Application application,
            ViolationAction action,
            long usedSeconds,
            long budgetSeconds,
            String details
    ) {
        String title = action == ViolationAction.TERMINATION_FAILED
                ? "Failed to Close: " + application.displayName()
                : "Daily Budget Exhausted: " + application.displayName();
        String message = String.format(
                "%s (%s) — used %s of %s. %s",
                application.displayName(),
                application.processName(),
                DurationFormatter.formatSeconds(usedSeconds),
                DurationFormatter.formatMinutesCompact(budgetSeconds),
                details != null ? details : ""
        ).trim();
        TrayIcon.MessageType type = action == ViolationAction.TERMINATION_FAILED
                ? TrayIcon.MessageType.ERROR
                : TrayIcon.MessageType.WARNING;
        emit(title, message, type, true);
    }

    @Override
    public void notifyInfo(String title, String message) {
        emit(title, message, TrayIcon.MessageType.INFO, false);
    }

    private void emit(String title, String message, TrayIcon.MessageType trayType, boolean warning) {
        log.info("{}: {}", title, message);
        if (trayManager != null) {
            trayManager.displayMessage(title, message, trayType);
        }
        for (AlertListener listener : listeners) {
            try {
                listener.onAlert(title, message, warning);
            } catch (Exception e) {
                log.warn("AlertListener threw exception", e);
            }
        }
    }
}
