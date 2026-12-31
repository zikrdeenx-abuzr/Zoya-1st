package com.neuropilot.assistant;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Persistent Dual-Camera (Front + Back) Intruder Evidence Vault.
 * Stores every unauthorized phone touch event with timestamp, Front & Back camera photos,
 * face recognition match score, and unreported-owner alert queue.
 */
final class ZoyaIntruderVault {
    private static final String VAULT_FILE = "zoya_intruder_vault_v1581.json";
    private static final int MAX_INCIDENTS = 24;
    private static final Object LOCK = new Object();

    record Incident(
        String id,
        long timestampMs,
        String timeLabel,
        String triggerReason,
        String frontPath,
        String backPath,
        int faceMatchPct,
        String faceStatus,
        boolean notifiedOwner,
        String tgStatus,
        String waStatus
    ) {}

    private ZoyaIntruderVault() {}

    static File captureDir(Context ctx) {
        File dir = new File(ctx.getApplicationContext().getFilesDir(), "intruder_captures");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    static Incident recordIncident(
        Context ctx,
        String triggerReason,
        String frontB64,
        String backB64,
        int faceMatchPct,
        String faceStatus
    ) {
        if (ctx == null) return null;
        long now = System.currentTimeMillis();
        String id = "inc_" + now;
        String timeLabel = new SimpleDateFormat("dd MMM yyyy · hh:mm:ss a", Locale.US).format(new Date(now));
        File dir = captureDir(ctx);

        String frontPath = "";
        if (frontB64 != null && !frontB64.isBlank()) {
            File f = saveBase64Jpeg(new File(dir, id + "_front.jpg"), frontB64);
            if (f != null) {
                frontPath = f.getAbsolutePath();
                // Keep backward-compatible latest file updated too
                ZoyaTouchGuardEngine.saveIntruderJpegBase64(ctx, frontB64);
            }
        }
        String backPath = "";
        if (backB64 != null && !backB64.isBlank()) {
            File b = saveBase64Jpeg(new File(dir, id + "_back.jpg"), backB64);
            if (b != null) {
                backPath = b.getAbsolutePath();
                if (frontPath.isEmpty()) ZoyaTouchGuardEngine.saveIntruderJpegBase64(ctx, backB64);
            }
        }

        Incident inc = new Incident(
            id,
            now,
            timeLabel,
            (triggerReason == null || triggerReason.isBlank()) ? "Unauthorized Touch Detected" : triggerReason.trim(),
            frontPath,
            backPath,
            Math.max(0, Math.min(100, faceMatchPct)),
            (faceStatus == null || faceStatus.isBlank()) ? "Unknown Person" : faceStatus.trim(),
            false,
            "",
            ""
        );

        synchronized (LOCK) {
            List<Incident> all = loadAllLocked(ctx);
            all.add(0, inc);
            while (all.size() > MAX_INCIDENTS) {
                Incident dropped = all.remove(all.size() - 1);
                deleteQuiet(dropped.frontPath());
                deleteQuiet(dropped.backPath());
            }
            saveAllLocked(ctx, all);
        }
        return inc;
    }

    static List<Incident> listIncidents(Context ctx) {
        if (ctx == null) return new ArrayList<>();
        synchronized (LOCK) {
            return loadAllLocked(ctx);
        }
    }

    static int unreportedCount(Context ctx) {
        int c = 0;
        for (Incident inc : listIncidents(ctx)) {
            if (!inc.notifiedOwner()) c++;
        }
        return c;
    }

    static List<Incident> consumeUnreportedIncidents(Context ctx) {
        List<Incident> unread = new ArrayList<>();
        if (ctx == null) return unread;
        synchronized (LOCK) {
            List<Incident> all = loadAllLocked(ctx);
            boolean changed = false;
            List<Incident> updated = new ArrayList<>(all.size());
            for (Incident inc : all) {
                if (!inc.notifiedOwner()) {
                    unread.add(inc);
                    updated.add(new Incident(
                        inc.id(), inc.timestampMs(), inc.timeLabel(), inc.triggerReason(),
                        inc.frontPath(), inc.backPath(), inc.faceMatchPct(), inc.faceStatus(), true, inc.tgStatus(), inc.waStatus()
                    ));
                    changed = true;
                } else {
                    updated.add(inc);
                }
            }
            if (changed) saveAllLocked(ctx, updated);
        }
        return unread;
    }

    static Incident findById(Context ctx, String id) {
        if (ctx == null || id == null || id.isBlank()) return null;
        for (Incident inc : listIncidents(ctx)) {
            if (id.equals(inc.id())) return inc;
        }
        return null;
    }

    static void updateDeliveryStatus(Context ctx, String id, String tgStatus, String waStatus) {
        if (ctx == null || id == null || id.isBlank()) return;
        synchronized (LOCK) {
            List<Incident> all = loadAllLocked(ctx);
            boolean changed = false;
            List<Incident> next = new ArrayList<>(all.size());
            for (Incident inc : all) {
                if (id.equals(inc.id())) {
                    String nTg = (tgStatus == null) ? inc.tgStatus() : tgStatus;
                    String nWa = (waStatus == null) ? inc.waStatus() : waStatus;
                    next.add(new Incident(
                        inc.id(), inc.timestampMs(), inc.timeLabel(), inc.triggerReason(),
                        inc.frontPath(), inc.backPath(), inc.faceMatchPct(), inc.faceStatus(),
                        inc.notifiedOwner(), nTg, nWa
                    ));
                    changed = true;
                } else {
                    next.add(inc);
                }
            }
            if (changed) saveAllLocked(ctx, next);
        }
    }

    static boolean deleteIncident(Context ctx, String id) {
        if (ctx == null || id == null || id.isBlank()) return false;
        synchronized (LOCK) {
            List<Incident> all = loadAllLocked(ctx);
            List<Incident> next = new ArrayList<>();
            boolean removed = false;
            for (Incident inc : all) {
                if (id.equals(inc.id())) {
                    deleteQuiet(inc.frontPath());
                    deleteQuiet(inc.backPath());
                    removed = true;
                } else {
                    next.add(inc);
                }
            }
            if (removed) saveAllLocked(ctx, next);
            return removed;
        }
    }

    static void clearAll(Context ctx, AbuzarVault vault) {
        if (ctx == null) return;
        synchronized (LOCK) {
            List<Incident> all = loadAllLocked(ctx);
            for (Incident inc : all) {
                deleteQuiet(inc.frontPath());
                deleteQuiet(inc.backPath());
            }
            saveAllLocked(ctx, new ArrayList<>());
        }
        try {
            File latest = ZoyaTouchGuardEngine.intruderPhotoFile(ctx);
            if (latest.exists()) latest.delete();
        } catch (Throwable ignored) {}
        if (vault != null) vault.setLastTouchIncident("");
    }

    static String exportPhotoToGallery(Context ctx, String filePath) {
        if (ctx == null || filePath == null || filePath.isBlank()) return "Photo file nahi mili.";
        File src = new File(filePath);
        if (!src.isFile() || src.length() < 500L) return "Photo file valid nahi hai.";
        try {
            String outName = "Zoya_Intruder_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".jpg";
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Images.Media.DISPLAY_NAME, outName);
            cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Zoya_Security");
            Uri uri = ctx.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) return "Gallery save failed.";
            try (FileInputStream in = new FileInputStream(src);
                 OutputStream out = ctx.getContentResolver().openOutputStream(uri)) {
                if (out == null) return "Gallery stream null.";
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.flush();
            }
            return "✅ Gallery mein save ho gayi: Pictures/Zoya_Security/" + outName;
        } catch (Throwable e) {
            return "Gallery export error: " + e.getMessage();
        }
    }

    static String formatVoiceReport(Context ctx, AbuzarVault vault) {
        List<Incident> all = listIncidents(ctx);
        String who = vault == null ? "Boss" : vault.activeSpeakerName();
        if (all.isEmpty()) {
            return "🛡️ " + who + ", abhi tak kisi anjaan vyakti ne aapka phone nahi chhua hai. Sab bilkul safe hai.";
        }
        Incident top = all.get(0);
        String camInfo = (!top.frontPath().isEmpty() && !top.backPath().isEmpty())
            ? "Front aur Back dono camera se photo"
            : (!top.frontPath().isEmpty() ? "Front camera se selfie" : "Back camera se photo");
        return "🚨 " + who + ", total " + all.size() + " unauthorized touch record hain! "
            + "Latest alert " + top.timeLabel() + " par aaya (" + top.faceStatus() + ", match " + top.faceMatchPct() + "%). "
            + camInfo + " save kar li gayi hai — aap Security Vault ya Chat mein photo dekh sakte hain.";
    }

    static String buildVaultJsonForWebUi(Context ctx, AbuzarVault vault) {
        JSONObject root = new JSONObject();
        try {
            root.put("armed", AbuzarBus.touchGuardActive);
            root.put("stealthMode", vault == null || vault.touchGuardStealthMode());
            root.put("cameraMode", vault == null ? "both" : vault.touchGuardCameraMode());
            root.put("ownerEnrolled", vault != null && vault.hasFacePrint());
            root.put("ownerSamples", vault == null ? 0 : vault.faceEnrolledSamples());
            root.put("ownerName", vault == null ? "Boss" : vault.activeSpeakerName());
            File ownerRef = ZoyaFacePresenceEngine.ownerReferencePhotoFile(ctx);
            root.put("ownerThumb", encodeThumbnailBase64(ownerRef, 160));
            root.put("tgConfigured", vault != null && !vault.tgBotToken().isBlank() && !vault.tgChatId().isBlank());
            root.put("tgAuto", vault == null || vault.autoSendTelegramEnabled());
            root.put("tgChatId", vault == null ? "" : vault.tgChatId());
            root.put("tgTokenSet", vault != null && !vault.tgBotToken().isBlank());
            root.put("waAuto", vault == null || vault.autoSendWhatsAppEnabled());
            root.put("waContact", vault == null ? "" : vault.waAlertContact());
            root.put("waCloudConfigured", vault != null && !vault.waCloudPhoneId().isBlank() && !vault.waCloudToken().isBlank() && !vault.waCloudTargetNumber().isBlank());
            root.put("waCloudPhoneId", vault == null ? "" : vault.waCloudPhoneId());
            root.put("waCloudTarget", vault == null ? "" : vault.waCloudTargetNumber());
            root.put("waPendingQueue", ZoyaIntruderAlertDispatcher.pendingQueueCount(vault));

            JSONArray arr = new JSONArray();
            List<Incident> all = listIncidents(ctx);
            for (int i = 0; i < Math.min(14, all.size()); i++) {
                Incident inc = all.get(i);
                JSONObject o = new JSONObject();
                o.put("id", inc.id());
                o.put("timeLabel", inc.timeLabel());
                o.put("triggerReason", inc.triggerReason());
                o.put("faceMatchPct", inc.faceMatchPct());
                o.put("faceStatus", inc.faceStatus());
                o.put("notifiedOwner", inc.notifiedOwner());
                o.put("tgStatus", inc.tgStatus());
                o.put("waStatus", inc.waStatus());
                o.put("frontPath", inc.frontPath());
                o.put("backPath", inc.backPath());
                o.put("frontImg", inc.frontPath().isEmpty() ? "" : encodeThumbnailBase64(new File(inc.frontPath()), 420));
                o.put("backImg", inc.backPath().isEmpty() ? "" : encodeThumbnailBase64(new File(inc.backPath()), 420));
                arr.put(o);
            }
            root.put("incidents", arr);
            root.put("totalCount", all.size());
        } catch (Throwable ignored) {}
        return root.toString();
    }

    private static String encodeThumbnailBase64(File f, int maxSide) {
        if (f == null || !f.isFile() || f.length() < 400L) return "";
        Bitmap raw = null;
        Bitmap scaled = null;
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = f.length() > 180_000L ? 2 : 1;
            raw = BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
            if (raw == null) return "";
            int w = raw.getWidth();
            int h = raw.getHeight();
            if (w > maxSide || h > maxSide) {
                float sc = Math.min((float) maxSide / Math.max(1, w), (float) maxSide / Math.max(1, h));
                scaled = Bitmap.createScaledBitmap(raw, Math.max(32, Math.round(w * sc)), Math.max(32, Math.round(h * sc)), true);
            } else {
                scaled = raw;
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG, 78, baos);
            return "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable ignored) {
            return "";
        } finally {
            if (scaled != null && scaled != raw && !scaled.isRecycled()) { try { scaled.recycle(); } catch (Throwable ignored) {} }
            if (raw != null && !raw.isRecycled()) { try { raw.recycle(); } catch (Throwable ignored) {} }
        }
    }

    private static File saveBase64Jpeg(File outFile, String b64) {
        try {
            byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
            if (bytes.length < 800) return null;
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                fos.write(bytes);
                fos.flush();
            }
            return outFile;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void deleteQuiet(String path) {
        if (path == null || path.isBlank()) return;
        try {
            File f = new File(path);
            if (f.exists()) f.delete();
        } catch (Throwable ignored) {}
    }

    private static List<Incident> loadAllLocked(Context ctx) {
        List<Incident> out = new ArrayList<>();
        File f = new File(ctx.getApplicationContext().getFilesDir(), VAULT_FILE);
        if (!f.isFile() || f.length() == 0L) return out;
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] buf = new byte[(int) Math.min(512_000L, f.length())];
            int n = fis.read(buf);
            if (n <= 0) return out;
            JSONArray arr = new JSONArray(new String(buf, 0, n, StandardCharsets.UTF_8));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                out.add(new Incident(
                    o.optString("id", "inc_" + i),
                    o.optLong("ts", 0L),
                    o.optString("time", ""),
                    o.optString("reason", "Unauthorized Touch"),
                    o.optString("front", ""),
                    o.optString("back", ""),
                    o.optInt("matchPct", 0),
                    o.optString("faceStatus", "Unknown"),
                    o.optBoolean("notified", true),
                    o.optString("tgStatus", ""),
                    o.optString("waStatus", "")
                ));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static void saveAllLocked(Context ctx, List<Incident> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Incident inc : list) {
                arr.put(new JSONObject()
                    .put("id", inc.id())
                    .put("ts", inc.timestampMs())
                    .put("time", inc.timeLabel())
                    .put("reason", inc.triggerReason())
                    .put("front", inc.frontPath())
                    .put("back", inc.backPath())
                    .put("matchPct", inc.faceMatchPct())
                    .put("faceStatus", inc.faceStatus())
                    .put("notified", inc.notifiedOwner())
                    .put("tgStatus", inc.tgStatus())
                    .put("waStatus", inc.waStatus()));
            }
            File f = new File(ctx.getApplicationContext().getFilesDir(), VAULT_FILE);
            try (FileOutputStream fos = new FileOutputStream(f)) {
                fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
        } catch (Throwable ignored) {}
    }
}
