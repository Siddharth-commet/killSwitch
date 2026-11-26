package com.killswitch.android.service;

import com.killswitch.android.data.dao.UsageSessionDao;
import com.killswitch.android.data.model.TrackedApp;
import com.killswitch.android.data.model.UsageSession;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tracks foreground wall-clock usage sessions per watched Android package and date,
 * splitting cleanly across midnight and closing dangling sessions on startup/shutdown.
 */
public class UsageTrackerService {
    private static final class ActiveSessionState {
        long sessionId;
        LocalDate usageDate;
        Instant lastTick;
        long accumulatedSeconds;

        ActiveSessionState(long sessionId, LocalDate usageDate, Instant lastTick, long accumulatedSeconds) {
            this.sessionId = sessionId;
            this.usageDate = usageDate;
            this.lastTick = lastTick;
            this.accumulatedSeconds = accumulatedSeconds;
        }
    }

    private final UsageSessionDao usageSessionDao;
    private final Clock clock;
    private final Map<Long, ActiveSessionState> activeSessions = new HashMap<>();

    public UsageTrackerService(UsageSessionDao usageSessionDao, Clock clock) {
        this.usageSessionDao = usageSessionDao;
        this.clock = clock;
    }

    public synchronized void initialize() {
        usageSessionDao.closeAllOpenSessions(clock.instant());
        activeSessions.clear();
    }

    /**
     * Records one polling tick for the currently visible foreground package.
     *
     * @param apps              all watched apps
     * @param foregroundPackage currently active foreground package name, or null if unknown/launcher
     * @return today's total tracked seconds keyed by applicationId
     */
    public synchronized Map<Long, Long> recordTick(List<TrackedApp> apps, String foregroundPackage) {
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, clock.getZone());
        Set<Long> validAppIds = new HashSet<>();

        for (TrackedApp app : apps) {
            validAppIds.add(app.id());
            boolean isForeground = foregroundPackage != null && foregroundPackage.equals(app.packageName());
            ActiveSessionState active = activeSessions.get(app.id());

            if (!isForeground) {
                if (active != null) {
                    usageSessionDao.closeSession(active.sessionId, active.lastTick, active.accumulatedSeconds);
                    activeSessions.remove(app.id());
                }
                continue;
            }

            if (active == null) {
                UsageSession started = usageSessionDao.insert(UsageSession.start(app.id(), today, now));
                activeSessions.put(app.id(), new ActiveSessionState(started.id(), today, now, 0L));
            } else if (active.usageDate.equals(today)) {
                long delta = Math.max(0L, Duration.between(active.lastTick, now).getSeconds());
                active.accumulatedSeconds += delta;
                active.lastTick = now;
                usageSessionDao.updateDuration(active.sessionId, active.accumulatedSeconds);
            } else {
                Instant boundary = today.atStartOfDay(clock.getZone()).toInstant();
                long beforeMidnight = Math.max(0L, Duration.between(active.lastTick, boundary).getSeconds());
                usageSessionDao.closeSession(active.sessionId, boundary, active.accumulatedSeconds + beforeMidnight);

                long afterMidnight = Math.max(0L, Duration.between(boundary, now).getSeconds());
                UsageSession rolled = usageSessionDao.insert(
                        new UsageSession(null, app.id(), today, boundary, null, afterMidnight)
                );
                activeSessions.put(app.id(), new ActiveSessionState(rolled.id(), today, now, afterMidnight));
            }
        }

        activeSessions.entrySet().removeIf(entry -> {
            if (!validAppIds.contains(entry.getKey())) {
                ActiveSessionState orphan = entry.getValue();
                usageSessionDao.closeSession(orphan.sessionId, orphan.lastTick, orphan.accumulatedSeconds);
                return true;
            }
            return false;
        });

        return usageSessionDao.sumDurationByAppOnDate(today);
    }

    public synchronized Map<Long, Long> getTodayUsageByAppId() {
        return usageSessionDao.sumDurationByAppOnDate(LocalDate.now(clock));
    }

    public synchronized void shutdown() {
        Instant now = clock.instant();
        for (ActiveSessionState active : activeSessions.values()) {
            usageSessionDao.closeSession(active.sessionId, now, active.accumulatedSeconds);
        }
        activeSessions.clear();
    }
}
