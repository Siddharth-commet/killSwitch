package com.killswitch.dao;

import com.killswitch.model.Violation;

import java.time.Instant;
import java.util.List;

public interface ViolationDao {
    Violation insert(Violation violation);

    List<Violation> findRecent(int limit);

    List<Violation> findByApplicationId(long applicationId, int limit);

    List<Violation> findBetween(Instant startInclusive, Instant endExclusive);
}
