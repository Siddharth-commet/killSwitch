package com.killswitch.dao;

import com.killswitch.db.DatabaseManager;
import com.killswitch.model.UsageSession;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class JdbcUsageSessionDao implements UsageSessionDao {
    private final DatabaseManager db;

    public JdbcUsageSessionDao(DatabaseManager db) {
        this.db = db;
    }

    @Override
    public UsageSession insert(UsageSession session) {
        String sql = """
                INSERT INTO usage_sessions (
                    application_id, usage_date, started_at, ended_at, duration_seconds, pid
                ) VALUES (?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, session.applicationId());
            ps.setString(2, session.usageDate().toString());
            ps.setString(3, session.startedAt().toString());
            ps.setString(4, session.endedAt() != null ? session.endedAt().toString() : null);
            ps.setLong(5, session.durationSeconds());
            ps.setLong(6, session.pid());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return new UsageSession(
                            keys.getLong(1),
                            session.applicationId(),
                            session.usageDate(),
                            session.startedAt(),
                            session.endedAt(),
                            session.durationSeconds(),
                            session.pid()
                    );
                }
                throw new DataAccessException("No generated key returned for inserted usage_session");
            }
        } catch (SQLException e) {
            throw new DataAccessException("Failed to insert usage session for appId=" + session.applicationId(), e);
        }
    }

    @Override
    public void updateDurationAndPid(long sessionId, long durationSeconds, long pid) {
        String sql = """
                UPDATE usage_sessions
                SET duration_seconds = ?, pid = ?
                WHERE id = ?
                """;
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, durationSeconds);
            ps.setLong(2, pid);
            ps.setLong(3, sessionId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Failed to update duration for sessionId=" + sessionId, e);
        }
    }

    @Override
    public void closeSession(long sessionId, Instant endedAt, long durationSeconds) {
        String sql = """
                UPDATE usage_sessions
                SET ended_at = ?, duration_seconds = ?
                WHERE id = ?
                """;
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, endedAt.toString());
            ps.setLong(2, durationSeconds);
            ps.setLong(3, sessionId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Failed to close usage sessionId=" + sessionId, e);
        }
    }

    @Override
    public int closeAllOpenSessions(Instant endedAt) {
        String sql = """
                UPDATE usage_sessions
                SET ended_at = ?
                WHERE ended_at IS NULL
                """;
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, endedAt.toString());
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Failed to close open usage sessions", e);
        }
    }

    @Override
    public Optional<UsageSession> findOpenSession(long applicationId, LocalDate usageDate) {
        String sql = """
                SELECT id, application_id, usage_date, started_at, ended_at, duration_seconds, pid
                FROM usage_sessions
                WHERE application_id = ? AND usage_date = ? AND ended_at IS NULL
                ORDER BY id DESC
                LIMIT 1
                """;
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, applicationId);
            ps.setString(2, usageDate.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Failed to find open session for appId=" + applicationId, e);
        }
    }

    @Override
    public long sumDurationForAppOnDate(long applicationId, LocalDate usageDate) {
        String sql = """
                SELECT COALESCE(SUM(duration_seconds), 0) AS total
                FROM usage_sessions
                WHERE application_id = ? AND usage_date = ?
                """;
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, applicationId);
            ps.setString(2, usageDate.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong("total") : 0L;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Failed to sum duration for appId=" + applicationId, e);
        }
    }

    @Override
    public Map<Long, Long> sumDurationByAppOnDate(LocalDate usageDate) {
        String sql = """
                SELECT application_id, COALESCE(SUM(duration_seconds), 0) AS total
                FROM usage_sessions
                WHERE usage_date = ?
                GROUP BY application_id
                """;
        Map<Long, Long> totals = new HashMap<>();
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, usageDate.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    totals.put(rs.getLong("application_id"), rs.getLong("total"));
                }
            }
            return totals;
        } catch (SQLException e) {
            throw new DataAccessException("Failed to sum daily durations for date=" + usageDate, e);
        }
    }

    @Override
    public List<UsageSession> findBetweenDates(LocalDate startInclusive, LocalDate endInclusive) {
        String sql = """
                SELECT id, application_id, usage_date, started_at, ended_at, duration_seconds, pid
                FROM usage_sessions
                WHERE usage_date >= ? AND usage_date <= ?
                ORDER BY usage_date, started_at
                """;
        List<UsageSession> sessions = new ArrayList<>();
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, startInclusive.toString());
            ps.setString(2, endInclusive.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    sessions.add(mapRow(rs));
                }
            }
            return sessions;
        } catch (SQLException e) {
            throw new DataAccessException("Failed to query usage sessions between " + startInclusive + " and " + endInclusive, e);
        }
    }

    private static UsageSession mapRow(ResultSet rs) throws SQLException {
        String endedAtRaw = rs.getString("ended_at");
        return new UsageSession(
                rs.getLong("id"),
                rs.getLong("application_id"),
                LocalDate.parse(rs.getString("usage_date")),
                Instant.parse(rs.getString("started_at")),
                endedAtRaw != null ? Instant.parse(endedAtRaw) : null,
                rs.getLong("duration_seconds"),
                rs.getLong("pid")
        );
    }
}
