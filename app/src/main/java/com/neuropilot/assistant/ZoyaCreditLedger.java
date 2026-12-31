package com.neuropilot.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * v17.1 Complete Multi-Provider Credit, Quota, Token & Usage Ledger
 * (inspired by EricTechPro/jarvis usage.jsonl + limits.mjs, tailored for Android).
 * Tracks daily requests, estimated tokens, average latency, remaining free-tier credit %,
 * TTS character usage, and Credit-Saver mode across ALL AI & Voice providers.
 */
final class ZoyaCreditLedger {
    private static final String PREFS = "zoya_credit_ledger_v17";
    private static final String KEY_DAY = "ledger_day";
    private static final String KEY_SAVER = "credit_saver_on";

    private static final String[] BRAIN_IDS = {"gemini1", "gemini2", "openai", "xai_grok", "groq", "deepseek", "openrouter", "offline"};
    private static final String[] BRAIN_LABELS = {
        "Gemini Primary (#1)", "Gemini Backup (#2)", "OpenAI (GPT-4o)",
        "xAI Grok", "Groq (Llama 3.3)", "DeepSeek", "OpenRouter", "Offline Gemma (0-Credit)"
    };
    private static final int[] DAILY_BUDGETS = {250, 250, 300, 250, 500, 300, 200, 99999};

    private ZoyaCreditLedger() {}

    private static SharedPreferences prefs(Context ctx) {
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        ensureToday(sp);
        return sp;
    }

    private static String todayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    private static synchronized void ensureToday(SharedPreferences sp) {
        String today = todayKey();
        String saved = sp.getString(KEY_DAY, "");
        if (!today.equals(saved)) {
            boolean saver = sp.getBoolean(KEY_SAVER, false);
            sp.edit().clear().putString(KEY_DAY, today).putBoolean(KEY_SAVER, saver).apply();
        }
    }

    static boolean isCreditSaverEnabled(Context ctx) {
        if (ctx == null) return false;
        return prefs(ctx).getBoolean(KEY_SAVER, false);
    }

    static void setCreditSaverEnabled(Context ctx, boolean enable) {
        if (ctx == null) return;
        prefs(ctx).edit().putBoolean(KEY_SAVER, enable).apply();
    }

    static void recordBrainSuccess(Context ctx, String providerId, String modelUsed, int promptChars, int replyChars, long latencyMs) {
        if (ctx == null || providerId == null || providerId.isBlank()) return;
        String id = normalizeProvider(providerId);
        SharedPreferences sp = prefs(ctx);
        int calls = sp.getInt("c_" + id, 0) + 1;
        long estTokens = Math.max(12L, (promptChars + replyChars) / 4L);
        long tokens = sp.getLong("t_" + id, 0L) + estTokens;
        long totalMs = sp.getLong("ms_" + id, 0L) + Math.max(1L, latencyMs);
        sp.edit()
            .putInt("c_" + id, calls)
            .putLong("t_" + id, tokens)
            .putLong("ms_" + id, totalMs)
            .putString("m_" + id, modelUsed == null ? "" : modelUsed)
            .putBoolean("ex_" + id, false)
            .apply();

        int budget = budgetFor(id);
        if (budget < 90000 && calls == (int) (budget * 0.85f)) {
            AbuzarBus.log("sys", "💳 Credit Alert: " + labelFor(id) + " 85% daily free budget par pahunch gaya hai (" + calls + "/" + budget + "). Auto-failover ready hai.");
        }
    }

    static void recordBrainFailure(Context ctx, String providerId, int statusCode) {
        if (ctx == null || providerId == null || providerId.isBlank()) return;
        String id = normalizeProvider(providerId);
        SharedPreferences sp = prefs(ctx);
        int fails = sp.getInt("f_" + id, 0) + 1;
        boolean exhausted = (statusCode == 402 || statusCode == 429);
        SharedPreferences.Editor ed = sp.edit().putInt("f_" + id, fails);
        if (exhausted) ed.putBoolean("ex_" + id, true);
        ed.apply();
    }

    static void recordTtsUsage(Context ctx, String provider, int charCount) {
        if (ctx == null || charCount <= 0) return;
        String p = (provider == null || provider.isBlank()) ? "local" : provider.trim().toLowerCase(Locale.ROOT);
        boolean isLocal = p.contains("local") || p.contains("beat") || p.contains("offline");
        String keyCalls = isLocal ? "tts_local_calls" : "tts_cloud_calls";
        String keyChars = isLocal ? "tts_local_chars" : "tts_cloud_chars";
        SharedPreferences sp = prefs(ctx);
        sp.edit()
            .putInt(keyCalls, sp.getInt(keyCalls, 0) + 1)
            .putLong(keyChars, sp.getLong(keyChars, 0L) + charCount)
            .apply();
    }

    /** Returns true if Credit-Saver is ON or provider is above 80% of its daily free credit budget. */
    static boolean shouldConserveCredits(Context ctx, String providerId) {
        if (ctx == null) return false;
        SharedPreferences sp = prefs(ctx);
        if (sp.getBoolean(KEY_SAVER, false)) return true;
        String id = normalizeProvider(providerId);
        int budget = budgetFor(id);
        if (budget >= 90000) return false;
        return sp.getInt("c_" + id, 0) >= (int) (budget * 0.80f);
    }

    static void resetToday(Context ctx) {
        if (ctx == null) return;
        SharedPreferences sp = prefs(ctx);
        boolean saver = sp.getBoolean(KEY_SAVER, false);
        sp.edit().clear().putString(KEY_DAY, todayKey()).putBoolean(KEY_SAVER, saver).apply();
        ZoyaModelLimits.resetAll();
    }

    static String buildDetailedReport(Context ctx, AbuzarVault vault) {
        if (ctx == null) return "Credit Ledger unavailable.";
        SharedPreferences sp = prefs(ctx);
        StringBuilder sb = new StringBuilder();
        sb.append("💳 CREDIT & USAGE LEDGER (").append(todayKey()).append(")\n");
        sb.append("• Credit-Saver Mode: ").append(sp.getBoolean(KEY_SAVER, false) ? "🟢 ON (Fast-Lite priority)" : "⚪ OFF (Balanced Hybrid)").append("\n");
        sb.append("• 0ms Instant Filler Beats: ").append(ZoyaInstantBeats.isEnabled(ctx) ? "🟢 ON (Zero Dead-Air)" : "⚪ OFF").append("\n\n");

        int totalCalls = 0;
        long totalTokens = 0L;
        for (int i = 0; i < BRAIN_IDS.length; i++) {
            String id = BRAIN_IDS[i];
            boolean configured = isConfigured(ctx, vault, id);
            int calls = sp.getInt("c_" + id, 0);
            long tokens = sp.getLong("t_" + id, 0L);
            long totalMs = sp.getLong("ms_" + id, 0L);
            long cdSec = ZoyaModelLimits.remainingCooldownSeconds(id);
            boolean exhausted = sp.getBoolean("ex_" + id, false);
            totalCalls += calls;
            totalTokens += tokens;

            if (!configured && calls == 0) continue;
            int budget = DAILY_BUDGETS[i];
            String status;
            if (cdSec > 0) status = "⏳ Cooldown (" + cdSec + "s)";
            else if (exhausted) status = "🔴 Limit/Credit Hit";
            else if ("offline".equals(id)) status = "🟢 Unlimited (0-Credit)";
            else {
                int remPct = Math.max(0, Math.min(100, Math.round(((budget - calls) * 100f) / budget)));
                status = (remPct <= 20 ? "🟡 " : "🟢 ") + remPct + "% left";
            }
            sb.append("▸ ").append(BRAIN_LABELS[i]).append(" · ").append(status).append("\n");
            if (calls > 0) {
                long avgMs = totalMs / Math.max(1, calls);
                sb.append("   Calls: ").append(calls);
                if (budget < 90000) sb.append("/").append(budget);
                sb.append(" · ~").append(formatTokens(tokens)).append(" tok · Avg ").append(avgMs).append("ms\n");
            }
        }

        int cloudTtsCalls = sp.getInt("tts_cloud_calls", 0);
        long cloudTtsChars = sp.getLong("tts_cloud_chars", 0L);
        int localTtsCalls = sp.getInt("tts_local_calls", 0);
        sb.append("\n🎙️ VOICE CREDITS TODAY\n");
        sb.append("• Cloud TTS: ").append(cloudTtsCalls).append(" clips · ").append(cloudTtsChars).append(" chars\n");
        sb.append("• Free Local / 0ms Beats: ").append(localTtsCalls).append(" clips (0 credit used)\n");
        sb.append("• Total AI Calls Today: ").append(totalCalls).append(" (~").append(formatTokens(totalTokens)).append(" tokens)");
        return sb.toString();
    }

    static String buildVoiceSummary(Context ctx, AbuzarVault vault) {
        if (ctx == null) return "Credit status abhi available nahi hai.";
        SharedPreferences sp = prefs(ctx);
        int g1 = sp.getInt("c_gemini1", 0);
        int g2 = sp.getInt("c_gemini2", 0);
        int gr = sp.getInt("c_groq", 0);
        int total = g1 + g2 + gr + sp.getInt("c_openai", 0) + sp.getInt("c_xai_grok", 0)
            + sp.getInt("c_deepseek", 0) + sp.getInt("c_openrouter", 0);
        int remG1 = Math.max(0, Math.min(100, Math.round(((250 - g1) * 100f) / 250f)));
        String saver = sp.getBoolean(KEY_SAVER, false) ? "ON" : "OFF";
        String beats = ZoyaInstantBeats.isEnabled(ctx) ? "ON" : "OFF";
        return "Aaj total " + total + " AI calls hue hain. Gemini Primary ka lagbhag " + remG1
            + " percent daily free budget baaki hai. Credit Saver " + saver + " hai aur 0ms Instant Beats " + beats + " hain.";
    }

    static void openCreditAndBeatsDialog(Activity act, AbuzarVault vault) {
        if (act == null || act.isFinishing()) return;
        String report = buildDetailedReport(act, vault);
        boolean saverOn = isCreditSaverEnabled(act);
        boolean beatsOn = ZoyaInstantBeats.isEnabled(act);

        new AlertDialog.Builder(act)
            .setTitle("💳 Credits, Quota & 0ms Beats")
            .setMessage(report)
            .setPositiveButton(beatsOn ? "🔇 Turn Beats OFF" : "⚡ Turn 0ms Beats ON", (d, w) -> {
                boolean next = !beatsOn;
                ZoyaInstantBeats.setEnabled(act, next);
                Toast.makeText(act, "0ms Instant Filler Beats: " + (next ? "ON" : "OFF"), Toast.LENGTH_SHORT).show();
                if (next) ZoyaInstantBeats.previewJarvisBeat(act, vault);
            })
            .setNeutralButton(saverOn ? "Credit-Saver OFF" : "🌿 Credit-Saver ON", (d, w) -> {
                boolean next = !saverOn;
                setCreditSaverEnabled(act, next);
                Toast.makeText(act, "Credit-Saver Mode: " + (next ? "ON (Fast-Lite)" : "OFF"), Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("Reset Stats", (d, w) -> {
                resetToday(act);
                Toast.makeText(act, "Daily credit counters & cooldowns reset!", Toast.LENGTH_SHORT).show();
            })
            .show();
    }

    private static boolean isConfigured(Context ctx, AbuzarVault vault, String id) {
        if (vault == null) return false;
        return switch (id) {
            case "gemini1" -> !vault.apiKey().isBlank();
            case "gemini2" -> !vault.geminiBackupKey().isBlank();
            case "openai" -> !vault.openAiKey().isBlank();
            case "xai_grok" -> !vault.xaiGrokKey().isBlank();
            case "groq" -> !vault.groqKey().isBlank();
            case "deepseek" -> !vault.deepseekKey().isBlank();
            case "openrouter" -> !vault.openRouterKey().isBlank();
            case "offline" -> ZoyaOfflineLlmEngine.isInstalled(ctx);
            default -> false;
        };
    }

    private static String normalizeProvider(String raw) {
        String low = raw.trim().toLowerCase(Locale.ROOT);
        if (low.contains("offline") || low.contains("gemma")) return "offline";
        if (low.contains("gemini2") || low.contains("backup")) return "gemini2";
        if (low.contains("gemini")) return "gemini1";
        if (low.contains("openai") || low.contains("gpt")) return "openai";
        if (low.contains("xai") || low.contains("grok")) return "xai_grok";
        if (low.contains("groq")) return "groq";
        if (low.contains("deepseek")) return "deepseek";
        if (low.contains("openrouter")) return "openrouter";
        return "gemini1";
    }

    private static int budgetFor(String id) {
        for (int i = 0; i < BRAIN_IDS.length; i++) {
            if (BRAIN_IDS[i].equals(id)) return DAILY_BUDGETS[i];
        }
        return 250;
    }

    private static String labelFor(String id) {
        for (int i = 0; i < BRAIN_IDS.length; i++) {
            if (BRAIN_IDS[i].equals(id)) return BRAIN_LABELS[i];
        }
        return id;
    }

    private static String formatTokens(long t) {
        if (t >= 1_000_000L) return String.format(Locale.US, "%.1fM", t / 1_000_000.0);
        if (t >= 1_000L) return String.format(Locale.US, "%.1fK", t / 1_000.0);
        return String.valueOf(t);
    }
}
