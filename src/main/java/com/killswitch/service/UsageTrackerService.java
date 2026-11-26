package com.killswitch.service;

import com.killswitch.dao.UsageSessionDao;
import com.killswitch.model.Application;
import com.killswitch.model.UsageSession;
import com.killswitch.process.ProcessSnapshot;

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
 * Tracks wall-clock active usage sessions per tracked application and date.
 * Multi-process applications (e.g. browsers) count wall-clock time once while at least
 * one matching process is alive, avoiding overcounting.
 */
public class UsageTrackerService {
    private static final class ActiveSessionState {
        long sessionId;
        LocalDate usageDate;
        Instant lastTick;
        long accumulatedSeconds;
        long primaryPid;

        ActiveSessionState(long sessionId, LocalDate usageDate, Instant lastTick, long accumulatedSeconds, long primaryPid) {
            this.sessionId = sessionId;
            this.usageDate = usageDate;
            this.lastTick = lastTick;
            this.accumulatedSeconds = accumulatedSeconds;
            this.primaryPid = primaryPid;
        }
    }

    private final UsageSessionDao usageSessionDao;
    private final Clock clock;
    private final Map<Long, ActiveSessionState> activeSessions = new HashMap<>();

    public UsageTrackerService(UsageSessionDao usageSessionDao, Clock clock) {
        this.usageSessionDao = usageSessionDao;
        this.clock = clock;
    }

    /**
     * Closes any sessions left open from an unclean previous exit.
     */
    public synchronized void initialize() {
        usageSessionDao.closeAllOpenSessions(clock.instant());
        activeSessions.clear();
    }

    /**
     * Updates usage sessions for all tracked applications based on the current process scan,
     * and returns today's total tracked seconds per applicationId.
     */
    public synchronized Map<Long, Long> recordTick(
            List<Application> applications,
            Map<String, List<ProcessSnapshot>> runningByProcessName
    ) {
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, clock.getZone());
        Set<Long> validAppIds = new HashSet<>();

        for (Application app : applications) {
            validAppIds.add(app.id());
            List<ProcessSnapshot> matching = runningByProcessName.getOrDefault(app.processName(), List.of());
            ActiveSessionState active = activeSessions.get(app.id());

            if (matching.isEmpty()) {
                if (active != null) {
                    usageSessionDao.closeSession(active.sessionId, active.lastTick, active.accumulatedSeconds);
                    activeSessions.remove(app.id());
                }
                continue;
            }

            long primaryPid = matching.get(0).pid();
            if (active == null) {
                UsageSession started = usageSessionDao.insert(
                        UsageSession.start(app.id(), today, now, primaryPid)
                );
                activeSessions.put(app.id(), new ActiveSessionState(
                        started.id(), today, now, 0L, primaryPid
                ));
            } else if (active.usageDate.equals(today)) {
                long deltaSeconds = Math.max(0L, Duration.between(active.lastTick, now).getSeconds());
                active.accumulatedSeconds += deltaSeconds;
                active.lastTick = now;
                active.primaryPid = primaryPid;
                usageSessionDao.updateDurationAndPid(active.sessionId, active.accumulatedSeconds, primaryPid);
            } else {
                // Midnight rollover: split elapsed time cleanly across date boundary.
                Instant boundary = today.atStartOfDay(clock.getZone()).toInstant();
                long beforeMidnight = Math.max(0L, Duration.between(active.lastTick, boundary).getSeconds());
                usageSessionDao.closeSession(active.sessionId, boundary, active.accumulatedSeconds + beforeMidnight);

                long afterMidnight = Math.max(0L, Duration.between(boundary, now).getSeconds());
                UsageSession rolledOver = usageSessionDao.insert(
                        new UsageSession(null, app.id(), today, boundary, null, afterMidnight, primaryPid)
                );
                activeSessions.put(app.id(), new ActiveSessionState(
                        rolledOver.id(), today, now, afterMidnight, primaryPid
                ));
            }
        }

        // Clean up active tracking for deleted applications.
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
        LocalDate today = LocalDate.now(clock);
        return usageSessionDao.sumDurationByAppOnDate(today);
    }

    public synchronized void shutdown() {
        Instant now = clock.instant();
        for (ActiveSessionState active : activeSessions.values()) {
            usageSessionDao.closeSession(active.sessionId, now, active.accumulatedSeconds);
        }
        activeSessions.clear();
    }
}
