package com.killswitch.android.data.db;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/**
 * Relational SQLite schema for applications, rules, usage_sessions, and violations.
 */
public class KillSwitchDbHelper extends SQLiteOpenHelper {
    public static final String DATABASE_NAME = "killswitch_android.db";
    private static final int DATABASE_VERSION = 1;

    private static volatile KillSwitchDbHelper instance;

    public static KillSwitchDbHelper getInstance(Context context) {
        if (instance == null) {
            synchronized (KillSwitchDbHelper.class) {
                if (instance == null) {
                    instance = new KillSwitchDbHelper(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    public KillSwitchDbHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("""
                CREATE TABLE IF NOT EXISTS applications (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    display_name TEXT NOT NULL,
                    package_name TEXT NOT NULL UNIQUE,
                    created_at TEXT NOT NULL
                )
                """);

        db.execSQL("""
                CREATE TABLE IF NOT EXISTS rules (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    application_id INTEGER NOT NULL UNIQUE REFERENCES applications(id) ON DELETE CASCADE,
                    daily_budget_seconds INTEGER NOT NULL CHECK (daily_budget_seconds > 0),
                    warn_threshold_seconds INTEGER NOT NULL CHECK (warn_threshold_seconds >= 0),
                    enabled INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0, 1)),
                    updated_at TEXT NOT NULL
                )
                """);

        db.execSQL("""
                CREATE TABLE IF NOT EXISTS usage_sessions (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    application_id INTEGER NOT NULL REFERENCES applications(id) ON DELETE CASCADE,
                    usage_date TEXT NOT NULL,
                    started_at TEXT NOT NULL,
                    ended_at TEXT,
                    duration_seconds INTEGER NOT NULL DEFAULT 0 CHECK (duration_seconds >= 0)
                )
                """);

        db.execSQL("""
                CREATE TABLE IF NOT EXISTS violations (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    application_id INTEGER NOT NULL REFERENCES applications(id) ON DELETE CASCADE,
                    rule_id INTEGER REFERENCES rules(id) ON DELETE SET NULL,
                    occurred_at TEXT NOT NULL,
                    action_taken TEXT NOT NULL,
                    used_seconds INTEGER NOT NULL,
                    budget_seconds INTEGER NOT NULL,
                    details TEXT
                )
                """);

        db.execSQL("CREATE INDEX IF NOT EXISTS idx_usage_sessions_app_date ON usage_sessions(application_id, usage_date)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_violations_app_time ON violations(application_id, occurred_at DESC)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Initial version 1
    }
}
