package com.neuropilot.assistant;

import android.os.SystemClock;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Destructive Action Confirmation & Undo Safety Gate.
 * Prevents accidental execution of high-impact actions (PC shutdown/sleep,
 * Phone shutdown/reboot, clearing all notes/memories, deleting saved skills)
 * caused by misheard voice or background room chatter.
 */
final class ZoyaSafetyGate {
    private static final long CONFIRM_WINDOW_MS = 18_000L;

    private static final Pattern CONFIRM_P = Pattern.compile(
        "^(?:please\\s+|zoya\\s+|jarvis\\s+)?(?:confirm|confirm\\s+karo|confirm\\s+kro|yes\\s+confirm|haan\\s+confirm|han\\s+confirm|haan\\s+kar\\s+do|kar\\s+do\\s+confirm|proceed|execute\\s+now|कन्फर्म\\s*करो|हाँ\\s*कर\\s*दो|کنفرم\\s*کرو)[\\s.!]*$",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern CANCEL_P = Pattern.compile(
        "^(?:please\\s+|zoya\\s+|jarvis\\s+)?(?:cancel|cancel\\s+karo|cancel\\s+kro|undo|mat\\s+karo|mat\\s+kro|rehne\\s+do|nahi\\s+chahiye|रद्द\\s*करो|मत\\s*करो|کینسل\\s*کرو)[\\s.!]*$",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final Object LOCK = new Object();
    private static String pendingLabel = "";
    private static long pendingExpiresMs = 0L;
    private static Supplier<String> pendingAction = null;

    private ZoyaSafetyGate() {}

    static boolean hasPending() {
        synchronized (LOCK) {
            if (pendingAction == null) return false;
            if (SystemClock.elapsedRealtime() > pendingExpiresMs) {
                clearLocked();
                return false;
            }
            return true;
        }
    }

    static String arm(String label, Supplier<String> action) {
        String safeLabel = (label == null || label.isBlank()) ? "Destructive Action" : label.trim();
        synchronized (LOCK) {
            pendingLabel = safeLabel;
            pendingAction = action;
            pendingExpiresMs = SystemClock.elapsedRealtime() + CONFIRM_WINDOW_MS;
        }
        String msg = "🛡️ Safety Gate: '" + safeLabel + "' execute karne se pehle confirmation chahiye. "
            + "18 second ke andar 'Confirm karo' bolein, ya rokne ke liye 'Cancel' bolein.";
        AbuzarBus.log("sys", msg);
        return msg;
    }

    static String tryHandleResponse(String rawText) {
        if (rawText == null || rawText.isBlank() || !hasPending()) return null;
        String t = rawText.trim();
        if (CONFIRM_P.matcher(t).matches()) {
            return confirmNow();
        }
        if (CANCEL_P.matcher(t).matches()) {
            return cancelNow();
        }
        return null;
    }

    static String confirmNow() {
        Supplier<String> act;
        String lbl;
        synchronized (LOCK) {
            if (pendingAction == null || SystemClock.elapsedRealtime() > pendingExpiresMs) {
                clearLocked();
                return "Koi pending safety confirmation active nahi hai (time expire ho gaya).";
            }
            act = pendingAction;
            lbl = pendingLabel;
            clearLocked();
        }
        AbuzarBus.log("sys", "✅ Safety Gate confirmed: " + lbl);
        try {
            String res = act.get();
            return (res == null || res.isBlank()) ? ("Confirmed & executed: " + lbl) : res;
        } catch (Throwable e) {
            return "Execution error (" + lbl + "): " + e.getMessage();
        }
    }

    static String cancelNow() {
        String lbl;
        synchronized (LOCK) {
            if (pendingAction == null) return "Koi pending action cancel karne ke liye nahi hai.";
            lbl = pendingLabel;
            clearLocked();
        }
        String msg = "🛡️ Cancelled: '" + lbl + "' rok diya gaya hai.";
        AbuzarBus.log("sys", msg);
        return msg;
    }

    static String pendingSummary() {
        synchronized (LOCK) {
            if (pendingAction == null || SystemClock.elapsedRealtime() > pendingExpiresMs) {
                clearLocked();
                return "";
            }
            long remSec = Math.max(1L, (pendingExpiresMs - SystemClock.elapsedRealtime()) / 1000L);
            return pendingLabel + " (" + remSec + "s left)";
        }
    }

    private static void clearLocked() {
        pendingLabel = "";
        pendingAction = null;
        pendingExpiresMs = 0L;
    }
}
