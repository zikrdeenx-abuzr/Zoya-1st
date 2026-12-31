package com.neuropilot.assistant;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Upgrade #4: On-Device Semantic Vector Memory (RAG Engine) in WAL SQLite.
 * - Computes 128-dim unit-normalized Hinglish/English word + char 3-gram semantic vectors in <1ms offline.
 * - Deduplicates near-identical memories (cosine >= 0.88) and ranks recall by Cosine + Importance + Recency.
 * - Auto-injects Top-K relevant memories into every ZoyaRealtimeEngine / ReAct prompt in <5ms.
 */
final class ZoyaSemanticMemoryEngine {
    record MemoryHit(long id, String topic, String content, float score) {}

    private static final int VEC_DIM = 128;
    private static final int MAX_MEMORIES = 1500;
    private static final float DEDUP_THRESHOLD = 0.88f;
    private static final float MIN_RECALL_SCORE = 0.16f;

    private static final Map<String, String> HINGLISH_SYNONYMS = new HashMap<>();
    static {
        HINGLISH_SYNONYMS.put("paisa", "money"); HINGLISH_SYNONYMS.put("paise", "money"); HINGLISH_SYNONYMS.put("rupaye", "money"); HINGLISH_SYNONYMS.put("budget", "money");
        HINGLISH_SYNONYMS.put("ghar", "home"); HINGLISH_SYNONYMS.put("makan", "home");
        HINGLISH_SYNONYMS.put("dost", "friend"); HINGLISH_SYNONYMS.put("yaar", "friend");
        HINGLISH_SYNONYMS.put("padhai", "study"); HINGLISH_SYNONYMS.put("exam", "study"); HINGLISH_SYNONYMS.put("neet", "study");
        HINGLISH_SYNONYMS.put("kaam", "work"); HINGLISH_SYNONYMS.put("project", "work");
        HINGLISH_SYNONYMS.put("gaadi", "car"); HINGLISH_SYNONYMS.put("bike", "vehicle");
        HINGLISH_SYNONYMS.put("samay", "time"); HINGLISH_SYNONYMS.put("waqt", "time");
        HINGLISH_SYNONYMS.put("dawai", "medicine"); HINGLISH_SYNONYMS.put("sehat", "health");
        HINGLISH_SYNONYMS.put("khana", "food"); HINGLISH_SYNONYMS.put("bhojan", "food");
        HINGLISH_SYNONYMS.put("safar", "travel"); HINGLISH_SYNONYMS.put("trip", "travel"); HINGLISH_SYNONYMS.put("yatra", "travel");
    }

    private static volatile RagDbHelper dbHelper;

    private ZoyaSemanticMemoryEngine() {}

    private static RagDbHelper db(Context ctx) {
        if (dbHelper == null && ctx != null) {
            synchronized (ZoyaSemanticMemoryEngine.class) {
                if (dbHelper == null) {
                    dbHelper = new RagDbHelper(ctx.getApplicationContext());
                }
            }
        }
        return dbHelper;
    }

    static synchronized long remember(Context ctx, String topic, String content, float importance) {
        if (ctx == null || content == null || content.isBlank()) return -1L;
        String cleanTopic = (topic == null || topic.isBlank()) ? "Memory" : topic.trim();
        String cleanContent = content.trim();
        float safeImp = Math.max(0.1f, Math.min(1.0f, importance));
        float[] vec = embedLocal(cleanTopic + " " + cleanContent);
        byte[] blob = floatArrayToBytes(vec);
        long now = System.currentTimeMillis();

        try {
            SQLiteDatabase wdb = db(ctx).getWritableDatabase();
            // Deduplicate if a nearly identical memory already exists
            long dupId = findDuplicateId(wdb, vec);
            if (dupId > 0L) {
                ContentValues cv = new ContentValues();
                cv.put("topic", cleanTopic);
                cv.put("content", cleanContent);
                cv.put("vector", blob);
                cv.put("importance", safeImp);
                cv.put("updated_ms", now);
                wdb.update("rag_memories", cv, "id=?", new String[]{String.valueOf(dupId)});
                return dupId;
            }

            ContentValues cv = new ContentValues();
            cv.put("topic", cleanTopic);
            cv.put("content", cleanContent);
            cv.put("vector", blob);
            cv.put("importance", safeImp);
            cv.put("created_ms", now);
            cv.put("updated_ms", now);
            long id = wdb.insert("rag_memories", null, cv);

            // Prune oldest low-importance rows if store exceeds cap
            wdb.execSQL("DELETE FROM rag_memories WHERE id NOT IN (SELECT id FROM rag_memories ORDER BY importance DESC, updated_ms DESC LIMIT " + MAX_MEMORIES + ")");
            return id;
        } catch (Throwable t) {
            ZoyaRealtimeEngine.recordFault("rag_remember", t);
            return -1L;
        }
    }

    static List<MemoryHit> search(Context ctx, String query, int topK) {
        if (ctx == null || query == null || query.isBlank()) return Collections.emptyList();
        int k = Math.max(1, Math.min(10, topK));
        float[] qVec = embedLocal(query);
        long now = System.currentTimeMillis();
        List<MemoryHit> scored = new ArrayList<>();

        try {
            SQLiteDatabase rdb = db(ctx).getReadableDatabase();
            try (Cursor c = rdb.rawQuery(
                    "SELECT id, topic, content, vector, importance, updated_ms FROM rag_memories ORDER BY updated_ms DESC LIMIT 400", null)) {
                while (c.moveToNext()) {
                    long id = c.getLong(0);
                    String topic = c.getString(1);
                    String content = c.getString(2);
                    byte[] blob = c.getBlob(3);
                    float imp = c.getFloat(4);
                    long updated = c.getLong(5);

                    float[] mVec = bytesToFloatArray(blob);
                    float cos = cosineSimilarity(qVec, mVec);
                    if (cos < MIN_RECALL_SCORE) continue;

                    double ageDays = Math.max(0.0, (now - updated) / 86_400_000.0);
                    float recency = (float) Math.exp(-ageDays / 30.0);
                    float finalScore = 0.72f * cos + 0.18f * imp + 0.10f * recency;
                    scored.add(new MemoryHit(id, topic, content, finalScore));
                }
            }
        } catch (Throwable t) {
            ZoyaRealtimeEngine.recordFault("rag_search", t);
            return Collections.emptyList();
        }

        Collections.sort(scored, (a, b) -> Float.compare(b.score(), a.score()));
        return scored.size() > k ? scored.subList(0, k) : scored;
    }

    static String buildRagContextBlock(Context ctx, String query, int topK) {
        List<MemoryHit> hits = search(ctx, query, topK);
        if (hits.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\n[RECALLED SEMANTIC MEMORY]\n");
        for (MemoryHit h : hits) {
            String snippet = h.content().length() > 220 ? (h.content().substring(0, 220) + "...") : h.content();
            sb.append("- ").append(h.topic()).append(": ").append(snippet).append('\n');
        }
        return sb.toString();
    }

    static int countMemories(Context ctx) {
        if (ctx == null) return 0;
        try {
            SQLiteDatabase rdb = db(ctx).getReadableDatabase();
            try (Cursor c = rdb.rawQuery("SELECT COUNT(*) FROM rag_memories", null)) {
                return c.moveToFirst() ? c.getInt(0) : 0;
            }
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static long findDuplicateId(SQLiteDatabase db, float[] vec) {
        try (Cursor c = db.rawQuery("SELECT id, vector FROM rag_memories ORDER BY updated_ms DESC LIMIT 200", null)) {
            while (c.moveToNext()) {
                long id = c.getLong(0);
                float[] existing = bytesToFloatArray(c.getBlob(1));
                if (cosineSimilarity(vec, existing) >= DEDUP_THRESHOLD) return id;
            }
        } catch (Throwable ignored) {}
        return -1L;
    }

    /**
     * Ultra-fast (<1ms) 128-dim unit-normalized semantic feature hash combining:
     * - Normalized English/Hinglish word tokens (with synonym folding)
     * - Character 3-grams (handles typos, Hindi/English transliteration & morphological variants)
     */
    static float[] embedLocal(String text) {
        float[] v = new float[VEC_DIM];
        if (text == null || text.isBlank()) return v;
        String clean = text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}\\s]", " ").trim();
        if (clean.isEmpty()) return v;

        String[] words = clean.split("\\s+");
        for (String raw : words) {
            if (raw.length() < 2) continue;
            String w = HINGLISH_SYNONYMS.getOrDefault(raw, raw);
            addHashedFeature(v, "w:" + w, 2.0f);
            if (w.length() >= 3) {
                for (int i = 0; i <= w.length() - 3; i++) {
                    addHashedFeature(v, "g:" + w.substring(i, i + 3), 0.7f);
                }
            }
        }

        double normSq = 0.0;
        for (float f : v) normSq += (double) f * f;
        float norm = (float) Math.sqrt(normSq);
        if (norm > 1e-6f) {
            for (int i = 0; i < VEC_DIM; i++) v[i] /= norm;
        }
        return v;
    }

    private static void addHashedFeature(float[] v, String feat, float weight) {
        int h = feat.hashCode();
        int idx = (h & 0x7FFFFFFF) % VEC_DIM;
        float sign = ((h >>> 16) & 1) == 0 ? 1.0f : -1.0f;
        v[idx] += sign * weight;
    }

    static float cosineSimilarity(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return 0f;
        float dot = 0f;
        for (int i = 0; i < a.length; i++) dot += a[i] * b[i];
        return dot;
    }

    private static byte[] floatArrayToBytes(float[] arr) {
        ByteBuffer bb = ByteBuffer.allocate(arr.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : arr) bb.putFloat(f);
        return bb.array();
    }

    private static float[] bytesToFloatArray(byte[] bytes) {
        if (bytes == null || bytes.length != VEC_DIM * 4) return new float[VEC_DIM];
        float[] out = new float[VEC_DIM];
        ByteBuffer bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < VEC_DIM; i++) out[i] = bb.getFloat();
        return out;
    }

    private static final class RagDbHelper extends SQLiteOpenHelper {
        RagDbHelper(Context ctx) {
            super(ctx, "zoya_semantic_rag.db", null, 1);
            setWriteAheadLoggingEnabled(true);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS rag_memories ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "topic TEXT NOT NULL,"
                + "content TEXT NOT NULL,"
                + "vector BLOB NOT NULL,"
                + "importance REAL NOT NULL DEFAULT 0.7,"
                + "created_ms INTEGER NOT NULL,"
                + "updated_ms INTEGER NOT NULL)"
            );
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_rag_updated ON rag_memories(updated_ms DESC)");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {}
    }
}
