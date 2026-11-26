package com.killswitch.dao;

import com.killswitch.db.DatabaseManager;
import com.killswitch.model.Violation;
import com.killswitch.model.ViolationAction;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public class JdbcViolationDao implements ViolationDao {
    private final DatabaseManager db;

    public JdbcViolationDao(DatabaseManager db) {
        this.db = db;
    }

    @Override
    public Violation insert(Violation violation) {
        String sql = """
                INSERT INTO violations (
                    application_id, rule_id, occurred_at, action_taken,
                    used_seconds, budget_seconds, pid, details
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, violation.applicationId());
            if (violation.ruleId() != null) {
                ps.setLong(2, violation.ruleId());
            } else {
                ps.setNull(2, Types.INTEGER);
            }
            ps.setString(3, violation.occurredAt().toString());
            ps.setString(4, violation.actionTaken().name());
            ps.setLong(5, violation.usedSeconds());
            ps.setLong(6, violation.budgetSeconds());
            if (violation.pid() != null) {
                ps.setLong(7, violation.pid());
            } else {
                ps.setNull(7, Types.INTEGER);
            }
            ps.setString(8, violation.details());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return new Violation(
                            keys.getLong(1),
                            violation.applicationId(),
                            violation.ruleId(),
                            violation.occurredAt(),
                            violation.actionTaken(),
                            violation.usedSeconds(),
                            violation.budgetSeconds(),
                            violation.pid(),
                            violation.details()
                    );
                }
                throw new DataAccessException("No generated key returned for inserted violation");
            }
        } catch (SQLException e) {
            throw new DataAccessException("Failed to insert violation for appId=" + violation.applicationId(), e);
        }
    }

    @Override
    public List<Violation> findRecent(int limit) {
        String sql = """
                SELECT id, application_id, rule_id, occurred_at, action_taken,
                       used_seconds, budget_seconds, pid, details
                FROM violations
                ORDER BY occurred_at DESC, id DESC
                LIMIT ?
                """;
        return queryList(sql, ps -> ps.setInt(1, limit));
    }

    @Override
    public List<Violation> findByApplicationId(long applicationId, int limit) {
        String sql = """
                SELECT id, application_id, rule_id, occurred_at, action_taken,
                       used_seconds, budget_seconds, pid, details
                FROM violations
                WHERE application_id = ?
                ORDER BY occurred_at DESC, id DESC
                LIMIT ?
                """;
        return queryList(sql, ps -> {
            ps.setLong(1, applicationId);
            ps.setInt(2, limit);
        });
    }

    @Override
    public List<Violation> findBetween(Instant startInclusive, Instant endExclusive) {
        String sql = """
                SELECT id, application_id, rule_id, occurred_at, action_taken,
                       used_seconds, budget_seconds, pid, details
                FROM violations
                WHERE occurred_at >= ? AND occurred_at < ?
                ORDER BY occurred_at DESC, id DESC
                """;
        return queryList(sql, ps -> {
            ps.setString(1, startInclusive.toString());
            ps.setString(2, endExclusive.toString());
        });
    }

    @FunctionalInterface
    private interface StatementBinder {
        void bind(PreparedStatement ps) throws SQLException;
    }

    private List<Violation> queryList(String sql, StatementBinder binder) {
        List<Violation> list = new ArrayList<>();
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            binder.bind(ps);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
            return list;
        } catch (SQLException e) {
            throw new DataAccessException("Failed to query violations", e);
        }
    }

    private static Violation mapRow(ResultSet rs) throws SQLException {
        long rawRuleId = rs.getLong("rule_id");
        Long ruleId = rs.wasNull() ? null : rawRuleId;
        long rawPid = rs.getLong("pid");
        Long pid = rs.wasNull() ? null : rawPid;
        return new Violation(
                rs.getLong("id"),
                rs.getLong("application_id"),
                ruleId,
                Instant.parse(rs.getString("occurred_at")),
                ViolationAction.valueOf(rs.getString("action_taken")),
                rs.getLong("used_seconds"),
                rs.getLong("budget_seconds"),
                pid,
                rs.getString("details")
        );
    }
}
