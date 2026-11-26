package com.killswitch.dao;

import com.killswitch.model.UsageSession;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface UsageSessionDao {
    UsageSession insert(UsageSession session);

    void updateDurationAndPid(long sessionId, long durationSeconds, long pid);

    void closeSession(long sessionId, Instant endedAt, long durationSeconds);

    int closeAllOpenSessions(Instant endedAt);

    Optional<UsageSession> findOpenSession(long applicationId, LocalDate usageDate);

    long sumDurationForAppOnDate(long applicationId, LocalDate usageDate);

    Map<Long, Long> sumDurationByAppOnDate(LocalDate usageDate);

    List<UsageSession> findBetweenDates(LocalDate startInclusive, LocalDate endInclusive);
}
