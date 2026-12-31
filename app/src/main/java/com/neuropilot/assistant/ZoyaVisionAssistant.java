package com.neuropilot.assistant;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

final class ZoyaVisionAssistant {
    private final Context ctx;
    private final AbuzarVault vault;
    private final AbuzarVisionEngine vision;
    private final AbuzarBrainApi brainApi;
    private final Consumer<String> speaker;
    private final Runnable onFinishIdle;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService exec = Executors.newSingleThreadExecutor();

    ZoyaVisionAssistant(
        Context ctx,
        AbuzarVault vault,
        AbuzarVisionEngine vision,
        AbuzarBrainApi brainApi,
        Consumer<String> speaker,
        Runnable onFinishIdle
    ) {
        this.ctx = ctx.getApplicationContext();
        this.vault = vault;
        this.vision = vision;
        this.brainApi = brainApi;
        this.speaker = speaker;
        this.onFinishIdle = onFinishIdle;
    }

    boolean handle(String raw) {
        if (raw == null) return false;
        String low = raw.trim().toLowerCase(Locale.ROOT);
        boolean wantsPdfOrScreenCopy = (low.contains("pdf") || low.contains("screen") || low.contains("document"))
            && (low.contains("copy") || low.contains("कॉपी"));
        if (wantsPdfOrScreenCopy) {
            AbuzarBus.log("me", raw);
            exec.execute(() -> {
                String res = ZoyaDocumentCreatorEngine.copyScreenOrPdfToClipboard(ctx, vault, low.contains("pdf") ? "pdf" : "screen", "");
                speaker.accept(res.startsWith("VERIFIED_COPIED:") ? "PDF aur screen ka text clipboard par copy kar diya hai, " + vault.activeSpeakerName() + "." : res);
                onFinishIdle.run();
            });
            return true;
        }
        if (low.contains("text copy") || low.contains("copy text") || low.contains("scan text") || low.contains("copy from camera") || low.contains("camera copy")) {
            AbuzarBus.log("me", raw);
            if (vision != null && vision.isRunning()) {
                scanAndCopyText();
            } else {
                exec.execute(() -> {
                    String res = ZoyaDocumentCreatorEngine.copyScreenOrPdfToClipboard(ctx, vault, "auto", "");
                    speaker.accept(res.startsWith("VERIFIED_COPIED:") ? "Text clipboard par copy kar diya hai, " + vault.activeSpeakerName() + "." : res);
                    onFinishIdle.run();
                });
            }
            return true;
        }
        if (low.contains("code solve") || low.contains("isme kya error") || low.contains("simple hindi mein samjhao") || low.contains("ye samjhao") || low.contains("question solve") || low.contains("camera study") || low.contains("notes samjhao")) {
            AbuzarBus.log("me", raw);
            solveFromCamera(raw);
            return true;
        }
        return false;
    }

    void scanAndCopyText() {
        if (vision == null || !vision.isRunning()) {
            String msg = vault.activeSpeakerName() + ", pehle Camera button dabakar camera ON kar dijiye, phir main screen ya book ka text copy kar dungi.";
            AbuzarBus.log("ai", msg);
            speaker.accept(msg);
            return;
        }
        AbuzarBus.update(AbuzarBus.OrbState.THINK, "Scanning camera text…");
        exec.execute(() -> {
            Bitmap bmp = vision.latestBitmapCopy();
            if (bmp == null) {
                AbuzarBus.log("sys", "Camera frame ready nahi hai. 1 second baad try karein.");
                onFinishIdle.run();
                return;
            }
            try {
                String txt = LocalVision.text(bmp, false);
                if (txt == null || txt.trim().length() < 3) {
                    String hi = LocalVision.text(bmp, true);
                    if (hi != null && !hi.isBlank()) txt = hi;
                }
                String clean = txt == null ? "" : txt.trim();
                if (clean.isEmpty()) {
                    String msg = "Camera mein koi clear text nazar nahi aaya, " + vault.activeSpeakerName() + ". Thoda paas ya roshni mein pakadiye.";
                    AbuzarBus.log("ai", msg);
                    speaker.accept(msg);
                    return;
                }
                final String toCopy = clean;
                main.post(() -> {
                    ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Zoya Camera Copy", toCopy));
                });
                String preview = toCopy.length() > 140 ? toCopy.substring(0, 140) + "..." : toCopy;
                AbuzarBus.log("ai", "📋 COPIED TO CLIPBOARD:\n" + toCopy);
                speaker.accept(vault.activeSpeakerName() + ", text clipboard par copy kar diya hai: " + preview);
            } catch (Exception e) {
                AbuzarBus.log("sys", "OCR failed: " + e.getMessage());
                onFinishIdle.run();
            } finally {
                if (!bmp.isRecycled()) bmp.recycle();
            }
        });
    }

    void solveFromCamera(String userQuestion) {
        if (vision == null || !vision.isRunning()) {
            String msg = vault.activeSpeakerName() + ", pehle Camera ON kar dijiye aur book ya code ke saamne rakhiye, main turant solve karke samjha dungi.";
            AbuzarBus.log("ai", msg);
            speaker.accept(msg);
            return;
        }
        String b64 = vision.latestJpegBase64();
        if (b64 == null || b64.isEmpty()) {
            String msg = "Camera frame capture ho raha hai, 1 second baad dobara bolein.";
            AbuzarBus.log("ai", msg);
            speaker.accept(msg);
            return;
        }
        AbuzarBus.update(AbuzarBus.OrbState.THINK, "Analyzing Notes / Code…");
        exec.execute(() -> {
            try {
                String sys = "You are Zoya, a brilliant, warm tutor and senior software debugger helping " + vault.activeSpeakerName() + ". "
                    + "Inspect the camera image carefully (notes, math/science question, or computer code). "
                    + "Explain clearly in simple Hinglish (no markdown symbols): 1) What is shown, 2) Exact error or solution step-by-step, 3) Quick tip so the user never forgets it.";
                AbuzarBrainApi.Reply r = brainApi.generateWithSystem(sys, userQuestion, b64, false, 700, 0.3, false);
                if (!r.ok()) {
                    AbuzarBus.log("sys", "Camera Study error: " + r.text());
                    onFinishIdle.run();
                    return;
                }
                String ans = r.text().replaceAll("[*_#`]", "").trim();
                AbuzarBus.log("ai", "📖 CAMERA STUDY / CODE SOLVER\n" + ans);
                String spoken = ans.length() > 420 ? ans.substring(0, 420) : ans;
                speaker.accept(spoken);
            } catch (Exception e) {
                AbuzarBus.log("sys", "Camera Study failed: " + e.getMessage());
                onFinishIdle.run();
            }
        });
    }

    void shutdown() {
        exec.shutdownNow();
    }
}
