package com.killswitch.dao;

import com.killswitch.db.DatabaseManager;
import com.killswitch.model.Rule;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class JdbcRuleDao implements RuleDao {
    private final DatabaseManager db;

    public JdbcRuleDao(DatabaseManager db) {
        this.db = db;
    }

    @Override
    public Rule insert(Rule rule) {
        String sql = """
                INSERT INTO rules (
                    application_id, daily_budget_seconds, warn_threshold_seconds,
                    grace_period_seconds, kill_descendants, enabled, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, rule.applicationId());
            ps.setLong(2, rule.dailyBudgetSeconds());
            ps.setLong(3, rule.warnThresholdSeconds());
            ps.setInt(4, rule.gracePeriodSeconds());
            ps.setInt(5, rule.killDescendants() ? 1 : 0);
            ps.setInt(6, rule.enabled() ? 1 : 0);
            ps.setString(7, rule.updatedAt().toString());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long id = keys.getLong(1);
                    return new Rule(
                            id,
                            rule.applicationId(),
                            rule.dailyBudgetSeconds(),
                            rule.warnThresholdSeconds(),
                            rule.gracePeriodSeconds(),
                            rule.killDescendants(),
                            rule.enabled(),
                            rule.updatedAt()
                    );
                }
                throw new DataAccessException("No generated key returned for inserted rule");
            }
        } catch (SQLException e) {
            throw new DataAccessException("Failed to insert rule for applicationId=" + rule.applicationId(), e);
        }
    }

    @Override
    public void update(Rule rule) {
        if (rule.id() == null) {
            throw new IllegalArgumentException("rule.id must not be null for update");
        }
        String sql = """
                UPDATE rules
                SET daily_budget_seconds = ?, warn_threshold_seconds = ?,
                    grace_period_seconds = ?, kill_descendants = ?, enabled = ?, updated_at = ?
                WHERE id = ?
                """;
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, rule.dailyBudgetSeconds());
            ps.setLong(2, rule.warnThresholdSeconds());
            ps.setInt(3, rule.gracePeriodSeconds());
            ps.setInt(4, rule.killDescendants() ? 1 : 0);
            ps.setInt(5, rule.enabled() ? 1 : 0);
            ps.setString(6, rule.updatedAt().toString());
            ps.setLong(7, rule.id());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Failed to update rule id=" + rule.id(), e);
        }
    }

    @Override
    public Optional<Rule> findById(long id) {
        String sql = """
                SELECT id, application_id, daily_budget_seconds, warn_threshold_seconds,
                       grace_period_seconds, kill_descendants, enabled, updated_at
                FROM rules
                WHERE id = ?
                """;
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Failed to find rule id=" + id, e);
        }
    }

    @Override
    public Optional<Rule> findByApplicationId(long applicationId) {
        String sql = """
                SELECT id, application_id, daily_budget_seconds, warn_threshold_seconds,
                       grace_period_seconds, kill_descendants, enabled, updated_at
                FROM rules
                WHERE application_id = ?
                """;
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, applicationId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Failed to find rule for applicationId=" + applicationId, e);
        }
    }

    @Override
    public List<Rule> findAll() {
        String sql = """
                SELECT id, application_id, daily_budget_seconds, warn_threshold_seconds,
                       grace_period_seconds, kill_descendants, enabled, updated_at
                FROM rules
                ORDER BY id
                """;
        List<Rule> result = new ArrayList<>();
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(mapRow(rs));
            }
            return result;
        } catch (SQLException e) {
            throw new DataAccessException("Failed to list rules", e);
        }
    }

    private static Rule mapRow(ResultSet rs) throws SQLException {
        return new Rule(
                rs.getLong("id"),
                rs.getLong("application_id"),
                rs.getLong("daily_budget_seconds"),
                rs.getLong("warn_threshold_seconds"),
                rs.getInt("grace_period_seconds"),
                rs.getInt("kill_descendants") == 1,
                rs.getInt("enabled") == 1,
                Instant.parse(rs.getString("updated_at"))
        );
    }
}
