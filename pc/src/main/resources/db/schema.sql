PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS applications (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    display_name TEXT NOT NULL,
    process_name TEXT NOT NULL UNIQUE,
    executable_path_hint TEXT,
    created_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS rules (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    application_id INTEGER NOT NULL UNIQUE REFERENCES applications(id) ON DELETE CASCADE,
    daily_budget_seconds INTEGER NOT NULL CHECK (daily_budget_seconds > 0),
    warn_threshold_seconds INTEGER NOT NULL CHECK (warn_threshold_seconds >= 0),
    grace_period_seconds INTEGER NOT NULL DEFAULT 5 CHECK (grace_period_seconds >= 0),
    kill_descendants INTEGER NOT NULL DEFAULT 1 CHECK (kill_descendants IN (0, 1)),
    enabled INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0, 1)),
    updated_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS usage_sessions (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    application_id INTEGER NOT NULL REFERENCES applications(id) ON DELETE CASCADE,
    usage_date TEXT NOT NULL,
    started_at TEXT NOT NULL,
    ended_at TEXT,
    duration_seconds INTEGER NOT NULL DEFAULT 0 CHECK (duration_seconds >= 0),
    pid INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS violations (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    application_id INTEGER NOT NULL REFERENCES applications(id) ON DELETE CASCADE,
    rule_id INTEGER REFERENCES rules(id) ON DELETE SET NULL,
    occurred_at TEXT NOT NULL,
    action_taken TEXT NOT NULL,
    used_seconds INTEGER NOT NULL,
    budget_seconds INTEGER NOT NULL,
    pid INTEGER,
    details TEXT
);

CREATE INDEX IF NOT EXISTS idx_usage_sessions_app_date
    ON usage_sessions(application_id, usage_date);

CREATE INDEX IF NOT EXISTS idx_usage_sessions_open
    ON usage_sessions(ended_at);

CREATE INDEX IF NOT EXISTS idx_violations_app_time
    ON violations(application_id, occurred_at DESC);
