package com.neuropilot.assistant;

import android.content.Context;
import android.content.Intent;
import android.os.Build;

final class ZoyaSafeUtil {
    private ZoyaSafeUtil() {}

    static int parseIntClamped(String raw, int fallback, int min, int max) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            String digits = raw.trim();
            if (digits.length() > 9) {
                return digits.startsWith("-") ? min : max;
            }
            int v = Integer.parseInt(digits);
            return Math.max(min, Math.min(max, v));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    static boolean startForegroundServiceSafe(Context ctx, Intent intent) {
        if (ctx == null || intent == null) return false;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                ctx.startForegroundService(intent);
            } else {
                ctx.startService(intent);
            }
            return true;
        } catch (Throwable fgsErr) {
            try {
                ctx.startService(intent);
                return true;
            } catch (Throwable fallbackErr) {
                AbuzarBus.log("sys", "Service launch deferred by OS: " + fgsErr.getClass().getSimpleName());
                return false;
            }
        }
    }
}
