package com.killswitch.android.data.dao;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.killswitch.android.data.db.KillSwitchDbHelper;
import com.killswitch.android.data.model.AppRule;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class RuleDao {
    private final KillSwitchDbHelper dbHelper;

    public RuleDao(KillSwitchDbHelper dbHelper) {
        this.dbHelper = dbHelper;
    }

    public AppRule insert(AppRule rule) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("application_id", rule.applicationId());
        cv.put("daily_budget_seconds", rule.dailyBudgetSeconds());
        cv.put("warn_threshold_seconds", rule.warnThresholdSeconds());
        cv.put("enabled", rule.enabled() ? 1 : 0);
        cv.put("updated_at", rule.updatedAt().toString());
        long id = db.insertOrThrow("rules", null, cv);
        return new AppRule(
                id,
                rule.applicationId(),
                rule.dailyBudgetSeconds(),
                rule.warnThresholdSeconds(),
                rule.enabled(),
                rule.updatedAt()
        );
    }

    public void update(AppRule rule) {
        if (rule.id() == null) {
            throw new IllegalArgumentException("rule.id must not be null");
        }
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("daily_budget_seconds", rule.dailyBudgetSeconds());
        cv.put("warn_threshold_seconds", rule.warnThresholdSeconds());
        cv.put("enabled", rule.enabled() ? 1 : 0);
        cv.put("updated_at", rule.updatedAt().toString());
        db.update("rules", cv, "id = ?", new String[]{String.valueOf(rule.id())});
    }

    public Optional<AppRule> findByApplicationId(long applicationId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT id, application_id, daily_budget_seconds, warn_threshold_seconds, enabled, updated_at FROM rules WHERE application_id = ?",
                new String[]{String.valueOf(applicationId)})) {
            return c.moveToFirst() ? Optional.of(mapRow(c)) : Optional.empty();
        }
    }

    public List<AppRule> findAll() {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        List<AppRule> list = new ArrayList<>();
        try (Cursor c = db.rawQuery(
                "SELECT id, application_id, daily_budget_seconds, warn_threshold_seconds, enabled, updated_at FROM rules ORDER BY id",
                null)) {
            while (c.moveToNext()) {
                list.add(mapRow(c));
            }
        }
        return list;
    }

    private static AppRule mapRow(Cursor c) {
        return new AppRule(
                c.getLong(c.getColumnIndexOrThrow("id")),
                c.getLong(c.getColumnIndexOrThrow("application_id")),
                c.getLong(c.getColumnIndexOrThrow("daily_budget_seconds")),
                c.getLong(c.getColumnIndexOrThrow("warn_threshold_seconds")),
                c.getInt(c.getColumnIndexOrThrow("enabled")) == 1,
                Instant.parse(c.getString(c.getColumnIndexOrThrow("updated_at")))
        );
    }
}
