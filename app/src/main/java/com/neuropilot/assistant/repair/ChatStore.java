package com.neuropilot.assistant.repair;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Private durable message store with monotonic revisions and verified attachments. */
public final class ChatStore extends SQLiteOpenHelper {
    public record StoredMessage(String id, String role, String body, long revision, boolean isFinal, String attachment, long created) {}

    public ChatStore(Context c) {
        super(c.getApplicationContext(), "zoya_repair_chat.db", null, 1);
        try { setWriteAheadLoggingEnabled(true); } catch (Throwable ignored) {}
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE messages (id TEXT PRIMARY KEY, role TEXT NOT NULL, body TEXT NOT NULL, revision INTEGER NOT NULL, final INTEGER NOT NULL, attachment TEXT, created INTEGER NOT NULL)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int a, int b) {
        throw new IllegalStateException("Migration required");
    }

    public synchronized boolean upsert(String id, String role, String body, long revision, boolean end, File attachment) {
        if (id == null || id.isEmpty() || (!"user".equals(role) && !"assistant".equals(role)) || body == null || revision < 0) {
            throw new IllegalArgumentException("Invalid chat message");
        }
        if (attachment != null && (!attachment.isFile() || attachment.length() == 0)) {
            throw new IllegalArgumentException("Missing attachment");
        }
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues v = new ContentValues();
            v.put("id", id);
            v.put("role", role);
            v.put("body", body);
            v.put("revision", revision);
            v.put("final", end ? 1 : 0);
            v.put("created", System.currentTimeMillis());
            if (attachment != null) v.put("attachment", attachment.getAbsolutePath());
            long inserted = db.insertWithOnConflict("messages", null, v, SQLiteDatabase.CONFLICT_IGNORE);
            boolean changed = inserted != -1;
            if (!changed) {
                v.remove("created");
                v.remove("id");
                v.remove("role");
                changed = db.update("messages", v, "id=? AND role=? AND final=0 AND revision<?", new String[]{id, role, Long.toString(revision)}) == 1;
            }
            db.setTransactionSuccessful();
            return changed;
        } finally {
            db.endTransaction();
        }
    }

    public synchronized List<StoredMessage> loadRecent(int limit) {
        List<StoredMessage> out = new ArrayList<>();
        int cap = Math.max(1, Math.min(200, limit));
        try (Cursor c = getReadableDatabase().query(
            "messages",
            new String[]{"id", "role", "body", "revision", "final", "attachment", "created"},
            null, null, null, null,
            "created DESC",
            String.valueOf(cap)
        )) {
            while (c != null && c.moveToNext()) {
                out.add(new StoredMessage(
                    c.getString(0),
                    c.getString(1),
                    c.getString(2),
                    c.getLong(3),
                    c.getInt(4) == 1,
                    c.isNull(5) ? "" : c.getString(5),
                    c.getLong(6)
                ));
            }
        } catch (Exception ignored) {}
        Collections.reverse(out);
        return out;
    }
}
