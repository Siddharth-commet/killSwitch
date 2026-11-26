package com.killswitch.dao;

import com.killswitch.model.Rule;

import java.util.List;
import java.util.Optional;

public interface RuleDao {
    Rule insert(Rule rule);

    void update(Rule rule);

    Optional<Rule> findById(long id);

    Optional<Rule> findByApplicationId(long applicationId);

    List<Rule> findAll();
}
