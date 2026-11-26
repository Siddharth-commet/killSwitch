package com.killswitch.db;

import com.killswitch.dao.DataAccessException;
import org.sqlite.SQLiteConfig;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;

/**
 * Manages SQLite JDBC connections and initializes the relational schema.
 */
public class DatabaseManager {
    private static final String SCHEMA_RESOURCE = "/db/schema.sql";

    private final String jdbcUrl;
    private final SQLiteConfig sqliteConfig;

    public DatabaseManager(Path dbFilePath) {
        Objects.requireNonNull(dbFilePath, "dbFilePath must not be null");
        try {
            Path parent = dbFilePath.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
        } catch (IOException e) {
            throw new DataAccessException("Failed to create database directory for " + dbFilePath, e);
        }
        this.jdbcUrl = "jdbc:sqlite:" + dbFilePath.toAbsolutePath();
        this.sqliteConfig = createDefaultConfig();
    }

    public DatabaseManager(String jdbcUrl) {
        this.jdbcUrl = Objects.requireNonNull(jdbcUrl, "jdbcUrl must not be null");
        this.sqliteConfig = createDefaultConfig();
    }

    public static Path defaultDatabasePath() {
        return Path.of(System.getProperty("user.home"), ".killswitch", "killswitch.db");
    }

    private static SQLiteConfig createDefaultConfig() {
        SQLiteConfig config = new SQLiteConfig();
        config.enforceForeignKeys(true);
        config.setBusyTimeout(5000);
        config.setJournalMode(SQLiteConfig.JournalMode.WAL);
        config.setSynchronous(SQLiteConfig.SynchronousMode.NORMAL);
        return config;
    }

    public Connection openConnection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, sqliteConfig.toProperties());
    }

    public void initializeSchema() {
        String schemaSql = loadSchemaSql();
        try (Connection conn = openConnection(); Statement stmt = conn.createStatement()) {
            for (String rawStatement : schemaSql.split(";")) {
                String sql = rawStatement.trim();
                if (!sql.isEmpty()) {
                    stmt.execute(sql);
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("Failed to initialize database schema", e);
        }
    }

    private String loadSchemaSql() {
        try (InputStream in = DatabaseManager.class.getResourceAsStream(SCHEMA_RESOURCE)) {
            if (in == null) {
                throw new DataAccessException("Schema resource not found on classpath: " + SCHEMA_RESOURCE);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new DataAccessException("Failed to read schema resource: " + SCHEMA_RESOURCE, e);
        }
    }
}
