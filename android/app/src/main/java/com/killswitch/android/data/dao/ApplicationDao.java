package com.killswitch.android.data.dao;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.killswitch.android.data.db.KillSwitchDbHelper;
import com.killswitch.android.data.model.TrackedApp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class ApplicationDao {
    private final KillSwitchDbHelper dbHelper;

    public ApplicationDao(KillSwitchDbHelper dbHelper) {
        this.dbHelper = dbHelper;
    }

    public TrackedApp insert(TrackedApp app) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("display_name", app.displayName());
        cv.put("package_name", app.packageName());
        cv.put("created_at", app.createdAt().toString());
        long id = db.insertOrThrow("applications", null, cv);
        return new TrackedApp(id, app.displayName(), app.packageName(), app.createdAt());
    }

    public void update(TrackedApp app) {
        if (app.id() == null) {
            throw new IllegalArgumentException("app.id must not be null");
        }
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("display_name", app.displayName());
        cv.put("package_name", app.packageName());
        db.update("applications", cv, "id = ?", new String[]{String.valueOf(app.id())});
    }

    public boolean deleteById(long id) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        return db.delete("applications", "id = ?", new String[]{String.valueOf(id)}) > 0;
    }

    public Optional<TrackedApp> findById(long id) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT id, display_name, package_name, created_at FROM applications WHERE id = ?",
                new String[]{String.valueOf(id)})) {
            return c.moveToFirst() ? Optional.of(mapRow(c)) : Optional.empty();
        }
    }

    public Optional<TrackedApp> findByPackageName(String packageName) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT id, display_name, package_name, created_at FROM applications WHERE package_name = ?",
                new String[]{packageName})) {
            return c.moveToFirst() ? Optional.of(mapRow(c)) : Optional.empty();
        }
    }

    public List<TrackedApp> findAll() {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        List<TrackedApp> list = new ArrayList<>();
        try (Cursor c = db.rawQuery(
                "SELECT id, display_name, package_name, created_at FROM applications ORDER BY LOWER(display_name), id",
                null)) {
            while (c.moveToNext()) {
                list.add(mapRow(c));
            }
        }
        return list;
    }

    private static TrackedApp mapRow(Cursor c) {
        return new TrackedApp(
                c.getLong(c.getColumnIndexOrThrow("id")),
                c.getString(c.getColumnIndexOrThrow("display_name")),
                c.getString(c.getColumnIndexOrThrow("package_name")),
                Instant.parse(c.getString(c.getColumnIndexOrThrow("created_at")))
        );
    }
}
