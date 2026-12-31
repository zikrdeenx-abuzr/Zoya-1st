package com.neuropilot.assistant;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * v16.9 Tool Loop-Guard & Interruption Cancellation Guard (ported from EricTechPro/jarvis loopguard.mjs).
 * Prevents the AI from endlessly repeating the same tool call when screen state doesn't change,
 * and tracks Gemini Live toolCallCancellation IDs so interrupted tools abort cleanly.
 */
final class ZoyaLoopGuard {
    static final int LOOP_LIMIT = 3;
    static final int FAIL_LIMIT = 3;
    static final String LOOP_MESSAGE =
        "LOOP_STOP: Nothing changed after 3 identical tries. Stop repeating this tool, inspect the current screen or ask the user what to do next.";
    static final String STUCK_MESSAGE =
        "STUCK_STOP: Repeated UI steps keep failing. Stop retrying automatically and tell the user clearly what is blocking the action.";

    private final Map<String, Integer> unchangedStreak = new HashMap<>();
    private final Map<String, String> lastSigByTool = new HashMap<>();
    private final Set<String> cancelledIds = ConcurrentHashMap.newKeySet();
    private int consecutiveFailures = 0;

    synchronized void resetTurn() {
        unchangedStreak.clear();
        lastSigByTool.clear();
        cancelledIds.clear();
        consecutiveFailures = 0;
    }

    void cancelToolId(String id) {
        if (id != null && !id.isBlank()) cancelledIds.add(id.trim());
    }

    boolean isCancelled(String id) {
        return id != null && !id.isBlank() && cancelledIds.contains(id.trim());
    }

    /** Returns non-null refusal message if this tool call is stuck in a loop. */
    synchronized String checkBeforeExecute(String toolName, String argsJson) {
        if (toolName == null || toolName.isBlank()) return null;
        String key = normalizeCallKey(toolName, argsJson);
        int streak = unchangedStreak.getOrDefault(key, 0);
        if (streak >= LOOP_LIMIT) {
            return LOOP_MESSAGE;
        }
        if (consecutiveFailures >= FAIL_LIMIT && isUiActionTool(toolName)) {
            return STUCK_MESSAGE;
        }
        return null;
    }

    synchronized void recordOutcome(String toolName, String argsJson, String result, boolean ok) {
        if (toolName == null || toolName.isBlank()) return;
        String key = normalizeCallKey(toolName, argsJson);
        String resSig = String.valueOf((result == null ? "" : result.trim()).hashCode());
        String prevSig = lastSigByTool.put(key, resSig);
        if (resSig.equals(prevSig)) {
            unchangedStreak.put(key, unchangedStreak.getOrDefault(key, 0) + 1);
        } else {
            unchangedStreak.put(key, 1);
        }
        if (!ok) {
            consecutiveFailures++;
        } else if (isUiActionTool(toolName)) {
            consecutiveFailures = 0;
        }
    }

    private static boolean isUiActionTool(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        return low.contains("control_phone") || low.contains("run_ui_sequence")
            || low.contains("tap") || low.contains("click") || low.contains("shizuku");
    }

    private static String normalizeCallKey(String name, String argsJson) {
        String a = argsJson == null ? "" : argsJson.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        if (a.length() > 160) a = a.substring(0, 160);
        return name.trim().toLowerCase(Locale.ROOT) + "|" + a;
    }
}
