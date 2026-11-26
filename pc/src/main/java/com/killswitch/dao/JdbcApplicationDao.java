package com.killswitch.dao;

import com.killswitch.db.DatabaseManager;
import com.killswitch.model.Application;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class JdbcApplicationDao implements ApplicationDao {
    private final DatabaseManager db;

    public JdbcApplicationDao(DatabaseManager db) {
        this.db = db;
    }

    @Override
    public Application insert(Application application) {
        String sql = """
                INSERT INTO applications (display_name, process_name, executable_path_hint, created_at)
                VALUES (?, ?, ?, ?)
                """;
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, application.displayName());
            ps.setString(2, application.processName());
            ps.setString(3, application.executablePathHint());
            ps.setString(4, application.createdAt().toString());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long id = keys.getLong(1);
                    return new Application(
                            id,
                            application.displayName(),
                            application.processName(),
                            application.executablePathHint(),
                            application.createdAt()
                    );
                }
                throw new DataAccessException("No generated key returned for inserted application");
            }
        } catch (SQLException e) {
            throw new DataAccessException("Failed to insert application: " + application.processName(), e);
        }
    }

    @Override
    public void update(Application application) {
        if (application.id() == null) {
            throw new IllegalArgumentException("application.id must not be null for update");
        }
        String sql = """
                UPDATE applications
                SET display_name = ?, process_name = ?, executable_path_hint = ?
                WHERE id = ?
                """;
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, application.displayName());
            ps.setString(2, application.processName());
            ps.setString(3, application.executablePathHint());
            ps.setLong(4, application.id());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Failed to update application id=" + application.id(), e);
        }
    }

    @Override
    public boolean deleteById(long id) {
        String sql = "DELETE FROM applications WHERE id = ?";
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Failed to delete application id=" + id, e);
        }
    }

    @Override
    public Optional<Application> findById(long id) {
        String sql = """
                SELECT id, display_name, process_name, executable_path_hint, created_at
                FROM applications
                WHERE id = ?
                """;
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Failed to find application id=" + id, e);
        }
    }

    @Override
    public Optional<Application> findByProcessName(String normalizedProcessName) {
        String sql = """
                SELECT id, display_name, process_name, executable_path_hint, created_at
                FROM applications
                WHERE process_name = ?
                """;
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, normalizedProcessName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Failed to find application by processName=" + normalizedProcessName, e);
        }
    }

    @Override
    public List<Application> findAll() {
        String sql = """
                SELECT id, display_name, process_name, executable_path_hint, created_at
                FROM applications
                ORDER BY LOWER(display_name), id
                """;
        List<Application> result = new ArrayList<>();
        try (Connection conn = db.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(mapRow(rs));
            }
            return result;
        } catch (SQLException e) {
            throw new DataAccessException("Failed to list applications", e);
        }
    }

    private static Application mapRow(ResultSet rs) throws SQLException {
        return new Application(
                rs.getLong("id"),
                rs.getString("display_name"),
                rs.getString("process_name"),
                rs.getString("executable_path_hint"),
                Instant.parse(rs.getString("created_at"))
        );
    }
}
