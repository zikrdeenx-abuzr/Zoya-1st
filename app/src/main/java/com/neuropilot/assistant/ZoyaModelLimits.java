package com.neuropilot.assistant;

import android.os.SystemClock;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * v16.9 Smart Provider Cooldown & Quota Tracker (ported from EricTechPro/jarvis limits.mjs).
 * Skips rate-limited, out-of-credit, or invalid-key providers temporarily so chat failover stays instant.
 */
final class ZoyaModelLimits {
    private static final long MIN_MS = 60_000L;
    private static final long COOLDOWN_LIMIT_MS = 5 * MIN_MS;
    private static final long COOLDOWN_CREDIT_MS = 30 * MIN_MS;
    private static final long COOLDOWN_BUSY_MS = 2 * MIN_MS;
    private static final long COOLDOWN_AUTH_MS = 10 * MIN_MS;
    private static final long COOLDOWN_MISSING_MS = 15 * MIN_MS;
    private static final long COOLDOWN_DOWN_MS = 90_000L;

    private static final ConcurrentHashMap<String, Long> COOLDOWN_UNTIL = new ConcurrentHashMap<>();

    private ZoyaModelLimits() {}

    static boolean isAvailable(String provider) {
        if (provider == null || provider.isBlank()) return true;
        Long until = COOLDOWN_UNTIL.get(provider);
        if (until == null) return true;
        if (SystemClock.elapsedRealtime() >= until) {
            COOLDOWN_UNTIL.remove(provider);
            return true;
        }
        return false;
    }

    static void recordSuccess(String provider) {
        if (provider != null) COOLDOWN_UNTIL.remove(provider);
    }

    static void recordFailure(String provider, int statusCode, String rawBody) {
        if (provider == null || provider.isBlank()) return;
        String low = rawBody == null ? "" : rawBody.toLowerCase(Locale.ROOT);
        long dur = 0L;
        if (statusCode == 402 || low.contains("insufficient_quota") || low.contains("credit balance") || low.contains("billing")) {
            dur = COOLDOWN_CREDIT_MS;
        } else if (statusCode == 429 || low.contains("rate_limit") || low.contains("resource_exhausted") || low.contains("too many requests")) {
            dur = COOLDOWN_LIMIT_MS;
        } else if (statusCode == 401 || statusCode == 403 || (statusCode == 400 && (low.contains("api_key_invalid") || low.contains("api key not valid")))) {
            dur = COOLDOWN_AUTH_MS;
        } else if (statusCode == 503 || statusCode == 529 || low.contains("overloaded") || low.contains("service unavailable")) {
            dur = COOLDOWN_BUSY_MS;
        } else if (statusCode == 404 || low.contains("not_found") || low.contains("does not exist")) {
            dur = COOLDOWN_MISSING_MS;
        } else if (statusCode <= 0 || statusCode >= 500) {
            dur = COOLDOWN_DOWN_MS;
        }
        if (dur > 0L) {
            COOLDOWN_UNTIL.put(provider, SystemClock.elapsedRealtime() + dur);
        }
    }

    static long remainingCooldownSeconds(String provider) {
        if (provider == null || provider.isBlank()) return 0L;
        Long until = COOLDOWN_UNTIL.get(provider);
        if (until == null) return 0L;
        long remMs = until - SystemClock.elapsedRealtime();
        if (remMs <= 0L) {
            COOLDOWN_UNTIL.remove(provider);
            return 0L;
        }
        return Math.max(1L, (remMs + 999L) / 1000L);
    }

    static void resetAll() {
        COOLDOWN_UNTIL.clear();
    }
}
