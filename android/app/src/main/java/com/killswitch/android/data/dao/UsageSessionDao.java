package com.killswitch.android.data.dao;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.killswitch.android.data.db.KillSwitchDbHelper;
import com.killswitch.android.data.model.UsageSession;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class UsageSessionDao {
    private final KillSwitchDbHelper dbHelper;

    public UsageSessionDao(KillSwitchDbHelper dbHelper) {
        this.dbHelper = dbHelper;
    }

    public UsageSession insert(UsageSession session) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("application_id", session.applicationId());
        cv.put("usage_date", session.usageDate().toString());
        cv.put("started_at", session.startedAt().toString());
        if (session.endedAt() != null) {
            cv.put("ended_at", session.endedAt().toString());
        } else {
            cv.putNull("ended_at");
        }
        cv.put("duration_seconds", session.durationSeconds());
        long id = db.insertOrThrow("usage_sessions", null, cv);
        return new UsageSession(
                id,
                session.applicationId(),
                session.usageDate(),
                session.startedAt(),
                session.endedAt(),
                session.durationSeconds()
        );
    }

    public void updateDuration(long sessionId, long durationSeconds) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("duration_seconds", durationSeconds);
        db.update("usage_sessions", cv, "id = ?", new String[]{String.valueOf(sessionId)});
    }

    public void closeSession(long sessionId, Instant endedAt, long durationSeconds) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("ended_at", endedAt.toString());
        cv.put("duration_seconds", durationSeconds);
        db.update("usage_sessions", cv, "id = ?", new String[]{String.valueOf(sessionId)});
    }

    public int closeAllOpenSessions(Instant endedAt) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("ended_at", endedAt.toString());
        return db.update("usage_sessions", cv, "ended_at IS NULL", null);
    }

    public Map<Long, Long> sumDurationByAppOnDate(LocalDate usageDate) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Map<Long, Long> totals = new HashMap<>();
        try (Cursor c = db.rawQuery(
                "SELECT application_id, COALESCE(SUM(duration_seconds), 0) AS total FROM usage_sessions WHERE usage_date = ? GROUP BY application_id",
                new String[]{usageDate.toString()})) {
            while (c.moveToNext()) {
                totals.put(c.getLong(0), c.getLong(1));
            }
        }
        return totals;
    }

    public List<UsageSession> findBetweenDates(LocalDate startInclusive, LocalDate endInclusive) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        List<UsageSession> list = new ArrayList<>();
        try (Cursor c = db.rawQuery(
                "SELECT id, application_id, usage_date, started_at, ended_at, duration_seconds FROM usage_sessions WHERE usage_date >= ? AND usage_date <= ? ORDER BY usage_date, started_at",
                new String[]{startInclusive.toString(), endInclusive.toString()})) {
            while (c.moveToNext()) {
                int endedIdx = c.getColumnIndexOrThrow("ended_at");
                String endedRaw = c.isNull(endedIdx) ? null : c.getString(endedIdx);
                list.add(new UsageSession(
                        c.getLong(c.getColumnIndexOrThrow("id")),
                        c.getLong(c.getColumnIndexOrThrow("application_id")),
                        LocalDate.parse(c.getString(c.getColumnIndexOrThrow("usage_date"))),
                        Instant.parse(c.getString(c.getColumnIndexOrThrow("started_at"))),
                        endedRaw != null ? Instant.parse(endedRaw) : null,
                        c.getLong(c.getColumnIndexOrThrow("duration_seconds"))
                ));
            }
        }
        return list;
    }
}
