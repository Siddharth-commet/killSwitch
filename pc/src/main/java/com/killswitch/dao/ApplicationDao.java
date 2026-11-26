package com.killswitch.dao;

import com.killswitch.model.Application;

import java.util.List;
import java.util.Optional;

public interface ApplicationDao {
    Application insert(Application application);

    void update(Application application);

    boolean deleteById(long id);

    Optional<Application> findById(long id);

    Optional<Application> findByProcessName(String normalizedProcessName);

    List<Application> findAll();
}
