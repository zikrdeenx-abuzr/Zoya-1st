package com.neuropilot.assistant;

import android.app.ActivityManager;
import android.content.Context;
import android.net.Uri;
import com.google.mediapipe.tasks.genai.llminference.LlmInference;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicBoolean;

final class ZoyaOfflineLlmEngine {
    private static final AtomicBoolean BUSY = new AtomicBoolean(false);
    private static volatile LlmInference cachedLlm;
    private static volatile String cachedPath = "";

    private ZoyaOfflineLlmEngine() {}

    static File findInstalledModel(Context ctx) {
        File direct = new File(ctx.getFilesDir(), "zoya-offline-gemma.task");
        if (direct.isFile() && direct.length() > 10_000_000L) return direct;
        File verified = new File(ctx.getNoBackupFilesDir(), "offline-llm.task");
        if (verified.isFile() && verified.length() > 10_000_000L) return verified;
        return null;
    }

    static boolean isInstalled(Context ctx) {
        return findInstalledModel(ctx) != null;
    }

    static String statusSummary(Context ctx) {
        File f = findInstalledModel(ctx);
        if (f == null) return "Offline Gemma Model: Not Installed (Import a .task model file)";
        long mb = f.length() / (1024L * 1024L);
        return "Offline Gemma Model: READY ✓ (" + f.getName() + " · " + mb + " MB)";
    }

    static String importModelFile(Context ctx, Uri uri) {
        if (uri == null) return "Koi file select nahi hui.";
        if (!BUSY.compareAndSet(false, true)) return "Offline AI abhi busy hai, thoda ruk kar try karein.";
        File tmp = new File(ctx.getFilesDir(), "zoya-offline-import.tmp");
        File dst = new File(ctx.getFilesDir(), "zoya-offline-gemma.task");
        try (InputStream in = ctx.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(tmp)) {
            if (in == null) return "File read nahi ho paayi.";
            byte[] buf = new byte[65536];
            long total = 0L;
            int n;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > 3_500_000_000L) return "Model file bahut badi hai (>3.5 GB). 1B ya 2B .task file chunein.";
                out.write(buf, 0, n);
            }
            out.getFD().sync();
            if (total < 10_000_000L) return "Ye valid Gemma .task model nahi lag raha (size < 10 MB).";
            unload();
            if (dst.exists()) dst.delete();
            if (!tmp.renameTo(dst)) return "Model save nahi ho paaya.";
            return "✅ Offline Gemma Model install ho gaya (" + (total / (1024L * 1024L)) + " MB)! Ab bina internet ke bhi AI chalega.";
        } catch (Exception e) {
            return "Model import error: " + e.getMessage();
        } finally {
            try { if (tmp.exists()) tmp.delete(); } catch (Exception ignored) {}
            BUSY.set(false);
        }
    }

    static synchronized void unload() {
        if (cachedLlm != null) {
            try { cachedLlm.close(); } catch (Exception ignored) {}
            cachedLlm = null;
            cachedPath = "";
        }
    }

    static String removeInstalledModel(Context ctx) {
        unload();
        boolean removed = false;
        File f1 = new File(ctx.getFilesDir(), "zoya-offline-gemma.task");
        if (f1.exists() && f1.delete()) removed = true;
        File f2 = new File(ctx.getNoBackupFilesDir(), "offline-llm.task");
        if (f2.exists() && f2.delete()) removed = true;
        return removed ? "Offline Gemma model delete kar diya gaya hai." : "Koi installed offline model nahi mila.";
    }

    static String generateOfflineReply(Context ctx, AbuzarVault vault, String userPrompt) {
        File modelFile = findInstalledModel(ctx);
        if (modelFile == null) return "";
        ActivityManager am = ctx.getSystemService(ActivityManager.class);
        if (am != null) {
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            if (mi.lowMemory || mi.availMem < 900_000_000L) {
                return "Offline AI ke liye phone mein thodi free RAM kam hai. Kuch background apps band karke dobara try karein.";
            }
        }
        if (!BUSY.compareAndSet(false, true)) return "";
        try {
            LlmInference llm = getOrInit(ctx, modelFile);
            if (llm == null) return "";
            String persona = vault == null ? "Zoya" : vault.activePersonaName();
            String speaker = vault == null ? "Boss" : vault.activeSpeakerName();
            String prompt = "You are " + persona + ", a helpful personal AI assistant for " + speaker
                + ". Answer briefly and naturally in Hinglish (1-3 sentences).\nUser: " + userPrompt + "\n" + persona + ":";
            String raw = llm.generateResponse(prompt);
            if (raw == null) return "";
            String clean = raw.trim();
            return clean.length() > 900 ? clean.substring(0, 900) : clean;
        } catch (RuntimeException | LinkageError e) {
            unload();
            return "";
        } finally {
            BUSY.set(false);
        }
    }

    private static synchronized LlmInference getOrInit(Context ctx, File modelFile) {
        String path = modelFile.getAbsolutePath();
        if (cachedLlm != null && path.equals(cachedPath)) return cachedLlm;
        unload();
        try {
            LlmInference.LlmInferenceOptions opts = LlmInference.LlmInferenceOptions.builder()
                .setModelPath(path)
                .setMaxTokens(384)
                .build();
            cachedLlm = LlmInference.createFromOptions(ctx.getApplicationContext(), opts);
            cachedPath = path;
            return cachedLlm;
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }
}
