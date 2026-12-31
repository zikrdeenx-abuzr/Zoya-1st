package com.neuropilot.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * v16.9 Timed Focus Mode & Distraction Guardian (ported from EricTechPro/jarvis focus.mjs).
 * Watches the active foreground app every 20s during a focus block; a quick glance is fine,
 * but 2 consecutive checks on a distraction app triggers a friendly voice/HUD nudge (max 1 per 3m).
 */
final class ZoyaFocusGuardian {
    private static final long CHECK_MS = 20_000L;
    private static final int DRIFT_CHECKS = 2;
    private static final long NUDGE_GAP_MS = 180_000L;

    private static final String[] DISTRACTION_PKGS = {
        "com.google.android.youtube",
        "com.instagram.android",
        "com.facebook.katana",
        "com.facebook.lite",
        "com.twitter.android",
        "com.reddit.frontpage",
        "com.netflix.mediaclient",
        "com.snapchat.android",
        "com.zhiliaoapp.musically",
        "com.pubg.imobile",
        "com.dts.freefireth",
        "in.startv.hotstar"
    };

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean active = false;
    private static volatile long endsAtMs = 0L;
    private static volatile String focusGoal = "Deep Work";
    private static volatile String lastForegroundPkg = "";
    private static volatile int driftCount = 0;
    private static volatile long lastNudgeMs = 0L;
    private static volatile Consumer<String> nudgeSpeaker;

    private static final Runnable TICK = new Runnable() {
        @Override
        public void run() {
            if (!active) return;
            long now = SystemClock.elapsedRealtime();
            if (now >= endsAtMs) {
                String goalDone = focusGoal;
                stopInternal(false);
                String doneMsg = "🎯 Focus Session (" + goalDone + ") complete ho gaya, Boss! Shabash!";
                AbuzarBus.log("ai", doneMsg);
                Consumer<String> sp = nudgeSpeaker;
                if (sp != null && !AbuzarBus.silentModeActive) sp.accept(doneMsg);
                return;
            }
            String fg = lastForegroundPkg;
            String hit = matchDistractionLabel(fg);
            if (hit != null) {
                driftCount++;
                if (driftCount >= DRIFT_CHECKS && (now - lastNudgeMs) >= NUDGE_GAP_MS) {
                    lastNudgeMs = now;
                    driftCount = 0;
                    long remMin = Math.max(1L, (endsAtMs - now) / 60_000L);
                    String nudge = "🎯 Focus Guard: Aap " + hit + " par chale gaye hain — '" + focusGoal + "' ke " + remMin + " min baaki hain, wapas focus par aayein Boss!";
                    AbuzarBus.log("ai", nudge);
                    Consumer<String> sp = nudgeSpeaker;
                    if (sp != null && !AbuzarBus.silentModeActive) sp.accept(nudge);
                }
            } else {
                driftCount = 0;
            }
            MAIN.postDelayed(this, CHECK_MS);
        }
    };

    private ZoyaFocusGuardian() {}

    static void onForegroundPackageChanged(String pkgName) {
        if (pkgName != null && !pkgName.isBlank()) {
            lastForegroundPkg = pkgName.trim().toLowerCase(Locale.ROOT);
        }
    }

    static boolean isActive() {
        return active && SystemClock.elapsedRealtime() < endsAtMs;
    }

    static long remainingMinutes() {
        if (!isActive()) return 0L;
        return Math.max(1L, (endsAtMs - SystemClock.elapsedRealtime() + 59_999L) / 60_000L);
    }

    static String start(int minutes, String goal, Consumer<String> speaker) {
        int clamped = Math.max(5, Math.min(240, minutes));
        focusGoal = (goal == null || goal.isBlank()) ? "Deep Work" : goal.trim();
        nudgeSpeaker = speaker;
        endsAtMs = SystemClock.elapsedRealtime() + clamped * 60_000L;
        driftCount = 0;
        lastNudgeMs = 0L;
        active = true;
        MAIN.removeCallbacks(TICK);
        MAIN.postDelayed(TICK, CHECK_MS);
        String msg = "🎯 Focus Guard ON (" + clamped + " min · " + focusGoal + "). YouTube/Instagram par rukne par main aapko gently remind karunga.";
        AbuzarBus.log("sys", msg);
        return msg;
    }

    static String stop() {
        if (!active) return "Focus Guard abhi OFF hai.";
        stopInternal(true);
        return "🎯 Focus Guard band kar diya hai.";
    }

    private static void stopInternal(boolean log) {
        active = false;
        driftCount = 0;
        MAIN.removeCallbacks(TICK);
        if (log) AbuzarBus.log("sys", "🎯 Focus Guard stopped.");
    }

    private static String matchDistractionLabel(String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.contains("neuropilot")) return null;
        for (String d : DISTRACTION_PKGS) {
            if (pkg.equals(d)) {
                if (d.contains("youtube")) return "YouTube";
                if (d.contains("instagram")) return "Instagram";
                if (d.contains("facebook")) return "Facebook";
                if (d.contains("twitter")) return "X (Twitter)";
                if (d.contains("netflix")) return "Netflix";
                if (d.contains("reddit")) return "Reddit";
                if (d.contains("snapchat")) return "Snapchat";
                if (d.contains("pubg") || d.contains("freefire")) return "Gaming";
                if (d.contains("hotstar")) return "Hotstar";
                return "Distraction App";
            }
        }
        return null;
    }

    static void showDialog(Activity act, Consumer<String> speaker) {
        if (act == null || act.isFinishing()) return;
        String status = isActive()
            ? ("🟢 ACTIVE: " + focusGoal + " (" + remainingMinutes() + " min left)")
            : "⚪ OFF — Distraction Guard ready (YouTube · Instagram · Reels · Games)";
        String[] opts = {
            "🎯 Start 25 min Pomodoro Focus (Study / Work)",
            "🚀 Start 45 min Deep Coding / Work Block",
            "🔥 Start 90 min Ultra Focus Session",
            isActive() ? "⏹ Stop Active Focus Guard" : "ℹ️ Status: " + status
        };
        new AlertDialog.Builder(act)
            .setTitle("🎯 JARVIS Focus Guard")
            .setItems(opts, (d, idx) -> {
                String res;
                if (idx == 0) res = start(25, "Pomodoro Focus", speaker);
                else if (idx == 1) res = start(45, "Deep Work", speaker);
                else if (idx == 2) res = start(90, "Ultra Focus", speaker);
                else res = isActive() ? stop() : status;
                AbuzarBus.log("ai", res);
            })
            .setNegativeButton("Close", null)
            .show();
    }
}
