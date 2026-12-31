package com.neuropilot.assistant;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class ZoyaInfiniteMemoryDb extends SQLiteOpenHelper {
    record MemRow(long id, String category, String content, int importance, long createdAt, boolean ownerOnly) {}

    private static final String DB_NAME = "zoya_infinite_memory_v105.db";
    private static final int DB_VER = 2;
    private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(
        "the", "and", "for", "with", "that", "this", "from", "have", "what", "when", "where", "your", "about",
        "hai", "hain", "tha", "thi", "the", "aur", "kya", "mein", "main", "mera", "meri", "mere", "aap", "aapka",
        "karo", "karna", "nahi", "haan", "batao", "bata", "mujhe", "ko", "ki", "ka", "ke", "se", "par", "pe", "ho", "toh"
    ));

    private static volatile ZoyaInfiniteMemoryDb instance;

    private ZoyaInfiniteMemoryDb(Context ctx) {
        super(ctx.getApplicationContext(), DB_NAME, null, DB_VER);
        try { setWriteAheadLoggingEnabled(true); } catch (Throwable ignored) {}
    }

    static ZoyaInfiniteMemoryDb get(Context ctx) {
        if (instance == null) {
            synchronized (ZoyaInfiniteMemoryDb.class) {
                if (instance == null) instance = new ZoyaInfiniteMemoryDb(ctx);
            }
        }
        return instance;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS memories ("
            + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
            + "category TEXT NOT NULL, "
            + "content TEXT NOT NULL, "
            + "keywords TEXT NOT NULL, "
            + "importance INTEGER NOT NULL DEFAULT 2, "
            + "created_at INTEGER NOT NULL, "
            + "owner_only INTEGER NOT NULL DEFAULT 1)"
        );
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_mem_owner_time ON memories(owner_only, created_at DESC)");
        ensureLearnedSkillsTable(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        ensureLearnedSkillsTable(db);
    }

    private void ensureLearnedSkillsTable(SQLiteDatabase db) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS learned_skills ("
            + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
            + "topic TEXT NOT NULL, "
            + "lesson TEXT NOT NULL, "
            + "app_name TEXT NOT NULL DEFAULT '', "
            + "keywords TEXT NOT NULL, "
            + "use_count INTEGER NOT NULL DEFAULT 1, "
            + "updated_at INTEGER NOT NULL)"
        );
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_skills_updated ON learned_skills(updated_at DESC)");
        seedBaselineSkillsIfEmpty(db);
    }

    private void seedBaselineSkillsIfEmpty(SQLiteDatabase db) {
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM learned_skills", null)) {
            if (c != null && c.moveToFirst() && c.getInt(0) > 0) return;
        } catch (Exception ignored) {}
        String[][] defaults = {
            {"YouTube Playback Speed", "Tap video player center first to reveal hidden icons -> tap Settings -> tap Playback speed -> select desired speed.", "YouTube"},
            {"YouTube Comment Send", "After typing comment, tap 'Send comment' or bottom-right send icon and verify comment posted before confirming.", "YouTube"},
            {"Local Background Music Pause", "Always call control_media(action='pause' or 'stop') to pause/stop local phone background music or YouTube immediately.", "LocalMusic"},
            {"Honest Action Verification", "Never claim a video is playing, paused, skipped, or sent unless VERIFIED MEDIA STATE NOW or tool result confirms it.", "General"}
        };
        long now = System.currentTimeMillis();
        for (String[] row : defaults) {
            ContentValues cv = new ContentValues();
            cv.put("topic", row[0]);
            cv.put("lesson", row[1]);
            cv.put("app_name", row[2]);
            cv.put("keywords", extractKeywords(row[0] + " " + row[1] + " " + row[2]));
            cv.put("use_count", 1);
            cv.put("updated_at", now);
            try { db.insert("learned_skills", null, cv); } catch (Exception ignored) {}
        }
    }

    synchronized String saveLearnedSkill(String topic, String lesson, String appName) {
        if (lesson == null || lesson.isBlank()) return "Empty lesson ignored.";
        String cleanTopic = (topic == null || topic.isBlank()) ? "Learned Habit" : topic.trim();
        String cleanLesson = lesson.trim();
        if (cleanLesson.length() > 360) cleanLesson = cleanLesson.substring(0, 360);
        String cleanApp = appName == null ? "" : appName.trim();
        SQLiteDatabase db = getWritableDatabase();
        ensureLearnedSkillsTable(db);
        try (Cursor c = db.query("learned_skills", new String[]{"id", "use_count"}, "LOWER(topic)=? AND LOWER(app_name)=?",
            new String[]{cleanTopic.toLowerCase(Locale.ROOT), cleanApp.toLowerCase(Locale.ROOT)}, null, null, null, "1")) {
            if (c != null && c.moveToFirst()) {
                long id = c.getLong(0);
                int cnt = c.getInt(1) + 1;
                ContentValues up = new ContentValues();
                up.put("lesson", cleanLesson);
                up.put("keywords", extractKeywords(cleanTopic + " " + cleanLesson + " " + cleanApp));
                up.put("use_count", cnt);
                up.put("updated_at", System.currentTimeMillis());
                db.update("learned_skills", up, "id=?", new String[]{String.valueOf(id)});
                return "Updated Learned Skill [" + cleanTopic + "]: " + cleanLesson;
            }
        } catch (Exception ignored) {}
        ContentValues cv = new ContentValues();
        cv.put("topic", cleanTopic);
        cv.put("lesson", cleanLesson);
        cv.put("app_name", cleanApp);
        cv.put("keywords", extractKeywords(cleanTopic + " " + cleanLesson + " " + cleanApp));
        cv.put("use_count", 1);
        cv.put("updated_at", System.currentTimeMillis());
        if (db.insert("learned_skills", null, cv) == -1) return "Could not save learned skill.";
        return "Learned & Saved permanently [" + cleanTopic + "]: " + cleanLesson;
    }

    synchronized String buildLearnedSkillsBlock(int limit) {
        SQLiteDatabase db = getReadableDatabase();
        StringBuilder sb = new StringBuilder();
        try (Cursor c = db.query("learned_skills", new String[]{"topic", "lesson", "app_name"}, null, null, null, null, "updated_at DESC", String.valueOf(Math.max(1, limit)))) {
            if (c != null) {
                while (c.moveToNext()) {
                    if (sb.length() > 0) sb.append(" ; ");
                    String app = c.getString(2);
                    sb.append("[").append(app != null && !app.isEmpty() ? app + "/" : "").append(c.getString(0)).append("] ").append(c.getString(1));
                }
            }
        } catch (Exception ignored) {}
        return sb.toString();
    }

    private static String extractKeywords(String text) {
        if (text == null) return "";
        String[] parts = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\u0900-\\u097f\\s]", " ").split("\\s+");
        StringBuilder sb = new StringBuilder();
        Set<String> seen = new HashSet<>();
        for (String p : parts) {
            if (p.length() < 3 || STOP_WORDS.contains(p) || !seen.add(p)) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(p);
        }
        return sb.toString();
    }

    synchronized String saveMemory(String category, String content, int importance, boolean ownerOnly) {
        if (content == null || content.isBlank()) return "Empty memory ignored.";
        String clean = content.trim();
        if (clean.length() > 360) clean = clean.substring(0, 360);
        String cat = (category == null || category.isBlank()) ? "General" : category.trim();
        int imp = Math.max(1, Math.min(5, importance));
        int ownerFlag = ownerOnly ? 1 : 0;

        SQLiteDatabase db = getWritableDatabase();
        try (Cursor c = db.query("memories", new String[]{"id"}, "LOWER(content)=? AND owner_only=?", new String[]{clean.toLowerCase(Locale.ROOT), String.valueOf(ownerFlag)}, null, null, null, "1")) {
            if (c != null && c.moveToFirst()) {
                return "Already remembered in Infinite Memory (" + cat + ").";
            }
        } catch (Exception ignored) {}

        ContentValues cv = new ContentValues();
        cv.put("category", cat);
        cv.put("content", clean);
        cv.put("keywords", extractKeywords(cat + " " + clean));
        cv.put("importance", imp);
        cv.put("created_at", System.currentTimeMillis());
        cv.put("owner_only", ownerFlag);
        if (db.insert("memories", null, cv) == -1) return "Memory could not be saved.";
        return "Saved to Infinite Memory [" + cat + "]: " + clean;
    }

    void autoObserve(AbuzarVault vault, String raw) {
        if (vault == null || raw == null) return;
        String clean = raw.trim();
        if (clean.length() < 14) return;
        String low = clean.toLowerCase(Locale.ROOT);
        // Skip trivial commands or memory-recall queries themselves
        if (ZoyaHumanMindMemory.isRecallQuery(clean) || low.startsWith("open ") || low.startsWith("play ")) return;

        boolean isTeaching = low.contains("seekh lo") || low.contains("seekhna") || low.contains("agli baar")
            || low.contains("next time") || low.contains("hamesha") || low.contains("kabhi mat")
            || low.contains("aise karna") || low.contains("is tarah") || low.contains("yahan hota")
            || low.contains("galat kiya") || low.contains("सीख लो") || low.contains("याद रखना") || low.contains("سیکھ لو");
        if (isTeaching) {
            saveLearnedSkill("User Teaching", clean, low.contains("youtube") ? "YouTube" : (low.contains("file") ? "MyFiles" : "General"));
        }

        boolean important = isTeaching || low.contains("yaad rakh") || low.contains("remember") || low.contains("mera naam")
            || low.contains("my name") || low.contains("project") || low.contains("goal") || low.contains("pasand")
            || low.contains("favorite") || low.contains("channel") || low.contains("exam") || low.contains("promise")
            || low.contains("wada") || low.contains("birthday") || low.contains("college") || low.contains("laptop")
            || low.contains("startup") || low.contains("business") || low.contains("plan hai")
            || low.contains("idea") || low.contains("soch raha") || low.contains("socha hai") || low.contains("banana hai")
            || low.contains("karna hai") || low.contains("milna hai") || low.contains("khareedna") || low.contains("lena hai")
            || low.contains("kal ") || low.contains("agla ") || low.contains("deadline") || low.contains("meeting")
            || low.contains("interview") || low.contains("neet") || low.contains("study") || low.contains("padhai")
            || low.contains("youtube") || low.contains("video ") || low.contains("friend") || low.contains("dost")
            || low.contains("papa") || low.contains("mummy") || low.contains("bhai") || low.contains("decide")
            || low.contains("target") || low.contains("paisa") || low.contains("budget") || low.contains("invest");

        // Also capture longer thoughtful statements (>= 6 words) as DailyLife episodic memory
        int wordCount = clean.split("\\s+").length;
        if (!important && wordCount < 7) return;

        String cat = (low.contains("idea") || low.contains("soch raha") || low.contains("socha")) ? "Idea"
            : (low.contains("project") || low.contains("code") || low.contains("startup") || low.contains("app ")) ? "Project"
            : (low.contains("exam") || low.contains("neet") || low.contains("study") || low.contains("padhai") || low.contains("college")) ? "Study"
            : (low.contains("promise") || low.contains("wada") || low.contains("pyaar")) ? "Emotional"
            : (low.contains("channel") || low.contains("youtube") || low.contains("video")) ? "Creator"
            : (low.contains("plan") || low.contains("karna hai") || low.contains("deadline") || low.contains("meeting")) ? "Plan"
            : (important ? "Personal" : "DailyLife");
        int imp = important ? 3 : 2;
        saveMemory(cat, clean, imp, !vault.isPublicUserMode());
    }

    synchronized int count(boolean ownerMode) {
        SQLiteDatabase db = getReadableDatabase();
        String where = ownerMode ? null : "owner_only = 0";
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM memories" + (where == null ? "" : (" WHERE " + where)), null)) {
            if (c != null && c.moveToFirst()) return c.getInt(0);
        } catch (Exception ignored) {}
        return 0;
    }

    synchronized List<MemRow> recent(boolean ownerMode, int limit) {
        List<MemRow> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        String where = ownerMode ? null : "owner_only = 0";
        try (Cursor c = db.query("memories", new String[]{"id", "category", "content", "importance", "created_at", "owner_only"}, where, null, null, null, "created_at DESC", String.valueOf(Math.max(1, limit)))) {
            if (c != null) {
                while (c.moveToNext()) {
                    out.add(new MemRow(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3), c.getLong(4), c.getInt(5) == 1));
                }
            }
        } catch (Exception ignored) {}
        return out;
    }

    synchronized List<MemRow> searchRelevant(String query, boolean ownerMode, int limit) {
        String kwStr = extractKeywords(query);
        String[] qTokens = kwStr.isEmpty() ? new String[0] : kwStr.split("\\s+");
        if (qTokens.length == 0) return recent(ownerMode, limit);

        List<Scored> scored = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        String where = ownerMode ? null : "owner_only = 0";
        long now = System.currentTimeMillis();
        try (Cursor c = db.query("memories", new String[]{"id", "category", "content", "keywords", "importance", "created_at", "owner_only"}, where, null, null, null, "created_at DESC", "400")) {
            if (c != null) {
                while (c.moveToNext()) {
                    String content = c.getString(2);
                    String kws = c.getString(3);
                    String lowAll = (content + " " + kws).toLowerCase(Locale.ROOT);
                    int hits = 0;
                    for (String qt : qTokens) {
                        if (lowAll.contains(qt)) hits++;
                    }
                    if (hits == 0) continue;
                    int imp = c.getInt(4);
                    long ageDays = Math.max(0L, (now - c.getLong(5)) / 86_400_000L);
                    double recencyBonus = Math.max(0.0, 2.0 - (ageDays * 0.05));
                    double score = hits * 4.0 + imp * 0.7 + recencyBonus;
                    scored.add(new Scored(new MemRow(c.getLong(0), c.getString(1), content, imp, c.getLong(5), c.getInt(6) == 1), score));
                }
            }
        } catch (Exception ignored) {}

        Collections.sort(scored, (a, b) -> Double.compare(b.score, a.score));
        List<MemRow> out = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, scored.size()); i++) out.add(scored.get(i).row);
        return out;
    }

    String formatSearchReport(String query, boolean ownerMode, int limit) {
        List<MemRow> list = searchRelevant(query, ownerMode, limit);
        if (list.isEmpty()) return "Infinite Memory mein '" + query + "' se judi koi purani yaad nahi mili.";
        SimpleDateFormat fmt = new SimpleDateFormat("dd MMM", Locale.US);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            MemRow r = list.get(i);
            if (i > 0) sb.append(" | ");
            sb.append("[").append(r.category()).append(" · ").append(fmt.format(new Date(r.createdAt()))).append("] ").append(r.content());
        }
        return sb.toString();
    }

    String buildPromptMemoryBlock(String currentQuery, boolean ownerMode) {
        List<MemRow> matched = (currentQuery != null && !currentQuery.isBlank())
            ? searchRelevant(currentQuery, ownerMode, 6)
            : new ArrayList<>();
        List<MemRow> latest = recent(ownerMode, 6);
        List<MemRow> merged = new ArrayList<>(matched);
        Set<Long> seen = new HashSet<>();
        for (MemRow r : matched) seen.add(r.id());
        for (MemRow r : latest) {
            if (seen.add(r.id()) && merged.size() < 10) merged.add(r);
        }
        if (merged.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < merged.size(); i++) {
            MemRow r = merged.get(i);
            if (i > 0) sb.append(" ; ");
            sb.append("[").append(ZoyaHumanMindMemory.formatHumanAgo(r.createdAt(), System.currentTimeMillis())).append(" · ").append(r.category()).append("] ").append(r.content());
        }
        return sb.toString();
    }

    synchronized void clearAll(boolean ownerMode) {
        SQLiteDatabase db = getWritableDatabase();
        if (ownerMode) db.delete("memories", "owner_only = 1", null);
        else db.delete("memories", "owner_only = 0", null);
    }

    private record Scored(MemRow row, double score) {}
}
