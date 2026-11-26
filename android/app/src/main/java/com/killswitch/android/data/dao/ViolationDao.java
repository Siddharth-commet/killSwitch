package com.killswitch.android.data.dao;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.killswitch.android.data.db.KillSwitchDbHelper;
import com.killswitch.android.data.model.Violation;
import com.killswitch.android.data.model.ViolationAction;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public class ViolationDao {
    private final KillSwitchDbHelper dbHelper;

    public ViolationDao(KillSwitchDbHelper dbHelper) {
        this.dbHelper = dbHelper;
    }

    public Violation insert(Violation violation) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("application_id", violation.applicationId());
        if (violation.ruleId() != null) {
            cv.put("rule_id", violation.ruleId());
        } else {
            cv.putNull("rule_id");
        }
        cv.put("occurred_at", violation.occurredAt().toString());
        cv.put("action_taken", violation.actionTaken().name());
        cv.put("used_seconds", violation.usedSeconds());
        cv.put("budget_seconds", violation.budgetSeconds());
        cv.put("details", violation.details());
        long id = db.insertOrThrow("violations", null, cv);
        return new Violation(
                id,
                violation.applicationId(),
                violation.ruleId(),
                violation.occurredAt(),
                violation.actionTaken(),
                violation.usedSeconds(),
                violation.budgetSeconds(),
                violation.details()
        );
    }

    public List<Violation> findRecent(int limit) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        List<Violation> list = new ArrayList<>();
        try (Cursor c = db.rawQuery(
                "SELECT id, application_id, rule_id, occurred_at, action_taken, used_seconds, budget_seconds, details FROM violations ORDER BY occurred_at DESC, id DESC LIMIT ?",
                new String[]{String.valueOf(limit)})) {
            while (c.moveToNext()) {
                list.add(mapRow(c));
            }
        }
        return list;
    }

    public List<Violation> findBetween(Instant startInclusive, Instant endExclusive) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        List<Violation> list = new ArrayList<>();
        try (Cursor c = db.rawQuery(
                "SELECT id, application_id, rule_id, occurred_at, action_taken, used_seconds, budget_seconds, details FROM violations WHERE occurred_at >= ? AND occurred_at < ? ORDER BY occurred_at DESC",
                new String[]{startInclusive.toString(), endExclusive.toString()})) {
            while (c.moveToNext()) {
                list.add(mapRow(c));
            }
        }
        return list;
    }

    private static Violation mapRow(Cursor c) {
        int ruleIdx = c.getColumnIndexOrThrow("rule_id");
        Long ruleId = c.isNull(ruleIdx) ? null : c.getLong(ruleIdx);
        return new Violation(
                c.getLong(c.getColumnIndexOrThrow("id")),
                c.getLong(c.getColumnIndexOrThrow("application_id")),
                ruleId,
                Instant.parse(c.getString(c.getColumnIndexOrThrow("occurred_at"))),
                ViolationAction.valueOf(c.getString(c.getColumnIndexOrThrow("action_taken"))),
                c.getLong(c.getColumnIndexOrThrow("used_seconds")),
                c.getLong(c.getColumnIndexOrThrow("budget_seconds")),
                c.getString(c.getColumnIndexOrThrow("details"))
        );
    }
}
