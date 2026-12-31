package com.neuropilot.assistant;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

final class ZoyaLifeTrackerDb extends SQLiteOpenHelper {
    private static final String DB_NAME = "zoya_life_tracker_v120.db";
    private static final int DB_VER = 2;
    private static volatile ZoyaLifeTrackerDb instance;

    private ZoyaLifeTrackerDb(Context ctx) {
        super(ctx.getApplicationContext(), DB_NAME, null, DB_VER);
        try { setWriteAheadLoggingEnabled(true); } catch (Throwable ignored) {}
    }

    static ZoyaLifeTrackerDb get(Context ctx) {
        if (instance == null) {
            synchronized (ZoyaLifeTrackerDb.class) {
                if (instance == null) instance = new ZoyaLifeTrackerDb(ctx);
            }
        }
        return instance;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS expenses ("
            + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
            + "amount REAL NOT NULL, "
            + "category TEXT NOT NULL, "
            + "note TEXT NOT NULL, "
            + "day_key TEXT NOT NULL, "
            + "created_at INTEGER NOT NULL)"
        );
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS habits ("
            + "name TEXT PRIMARY KEY, "
            + "streak INTEGER NOT NULL DEFAULT 0, "
            + "last_day TEXT NOT NULL DEFAULT '')"
        );
        createIndexes(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        createIndexes(db);
    }

    private static void createIndexes(SQLiteDatabase db) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_exp_day ON expenses(day_key)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_exp_time ON expenses(created_at DESC)");
    }

    synchronized int habitCount() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM habits", null)) {
            if (c != null && c.moveToFirst()) return c.getInt(0);
        } catch (Exception ignored) {}
        return 0;
    }

    private static String todayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    synchronized String logExpense(double amount, String category, String note) {
        if (amount <= 0.0) return "Sahi kharch ki rakam batayein (jaise 250 rupaye).";
        String cat = (category == null || category.isBlank()) ? "General" : category.trim();
        String nt = (note == null || note.isBlank()) ? cat : note.trim();
        String today = todayKey();
        ContentValues cv = new ContentValues();
        cv.put("amount", amount);
        cv.put("category", cat);
        cv.put("note", nt);
        cv.put("day_key", today);
        cv.put("created_at", System.currentTimeMillis());
        getWritableDatabase().insert("expenses", null, cv);
        double todayTot = totalSince(System.currentTimeMillis() - 24L * 3_600_000L, today);
        String msg = String.format(Locale.US, "💰 Logged ₹%.0f (%s — %s). Aaj ka total kharch: ₹%.0f.", amount, cat, nt, todayTot);
        AbuzarBus.log("sys", msg);
        return msg;
    }

    private double totalSince(long minTs, String exactDay) {
        SQLiteDatabase db = getReadableDatabase();
        String sql = exactDay != null
            ? "SELECT SUM(amount) FROM expenses WHERE day_key = ?"
            : "SELECT SUM(amount) FROM expenses WHERE created_at >= ?";
        String[] args = exactDay != null ? new String[]{exactDay} : new String[]{String.valueOf(minTs)};
        try (Cursor c = db.rawQuery(sql, args)) {
            if (c != null && c.moveToFirst()) return c.getDouble(0);
        } catch (Exception ignored) {}
        return 0.0;
    }

    synchronized String expenseSummary(String period) {
        String p = period == null ? "today" : period.trim().toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        String title;
        String where;
        String[] args;
        if (p.contains("month") || p.contains("mahin")) {
            title = "Last 30 Days";
            where = "created_at >= ?";
            args = new String[]{String.valueOf(now - 30L * 86_400_000L)};
        } else if (p.contains("week") || p.contains("haft")) {
            title = "Last 7 Days";
            where = "created_at >= ?";
            args = new String[]{String.valueOf(now - 7L * 86_400_000L)};
        } else {
            title = "Today (" + todayKey() + ")";
            where = "day_key = ?";
            args = new String[]{todayKey()};
        }

        double grand = 0.0;
        Map<String, Double> byCat = new LinkedHashMap<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query("expenses", new String[]{"category", "amount"}, where, args, null, null, "created_at DESC")) {
            if (c != null) {
                while (c.moveToNext()) {
                    String cat = c.getString(0);
                    double amt = c.getDouble(1);
                    grand += amt;
                    byCat.put(cat, byCat.getOrDefault(cat, 0.0) + amt);
                }
            }
        } catch (Exception ignored) {}

        if (grand <= 0.0) return "💰 " + title + " mein abhi koi kharch record nahi hai.";
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US, "💰 %s Total Expense: ₹%.0f | ", title, grand));
        int i = 0;
        for (Map.Entry<String, Double> en : byCat.entrySet()) {
            if (i++ > 0) sb.append(", ");
            sb.append(en.getKey()).append(": ₹").append(Math.round(en.getValue()));
        }
        return sb.toString();
    }

    synchronized String checkInHabit(String rawHabit) {
        if (rawHabit == null || rawHabit.isBlank()) return "Habit ka naam batayein (jaise Coding, Study, Exercise, Tilawat).";
        String name = rawHabit.trim();
        String today = todayKey();
        SQLiteDatabase db = getWritableDatabase();
        int streak = 0;
        String lastDay = "";
        try (Cursor c = db.query("habits", new String[]{"streak", "last_day"}, "LOWER(name)=?", new String[]{name.toLowerCase(Locale.ROOT)}, null, null, null, "1")) {
            if (c != null && c.moveToFirst()) {
                streak = c.getInt(0);
                lastDay = c.getString(1);
            }
        } catch (Exception ignored) {}
        if (today.equals(lastDay)) {
            return "🔥 '" + name + "' aaj pehle hi complete marked hai! Current streak: " + streak + " day(s).";
        }
        streak++;
        ContentValues cv = new ContentValues();
        cv.put("name", name);
        cv.put("streak", streak);
        cv.put("last_day", today);
        db.insertWithOnConflict("habits", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
        String msg = "🔥 Habit Checked In: '" + name + "' — Streak ab " + streak + " day(s) ho gayi! Shabaash!";
        AbuzarBus.log("sys", msg);
        return msg;
    }

    synchronized String habitSummary() {
        StringBuilder sb = new StringBuilder();
        try (Cursor c = getReadableDatabase().query("habits", new String[]{"name", "streak", "last_day"}, null, null, null, null, "streak DESC")) {
            if (c != null) {
                while (c.moveToNext()) {
                    if (sb.length() > 0) sb.append("\n");
                    sb.append("• ").append(c.getString(0)).append(": ").append(c.getInt(1)).append(" day streak (last: ").append(c.getString(2)).append(")");
                }
            }
        } catch (Exception ignored) {}
        return sb.length() == 0
            ? "🔥 Abhi koi habit tracked nahi hai. Check-in karke apni daily streak shuru karein (Coding, Study, Exercise, Tilawat)."
            : ("🔥 Daily Habit Streaks:\n" + sb);
    }
}
