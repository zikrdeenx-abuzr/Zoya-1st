package com.neuropilot.assistant;

import android.content.Context;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

final class AbuzarBrainApi {
    record Reply(boolean ok, String text, String modelUsed, int statusCode) {}

    private static final MediaType JSON_MT = MediaType.parse("application/json; charset=utf-8");
    private static final String INTERACTIONS_URL = "https://generativelanguage.googleapis.com/v1beta/interactions";
    private static final String OPENAI_URL = "https://api.openai.com/v1/chat/completions";
    private static final String GROQ_URL = "https://api.groq.com/openai/v1/chat/completions";
    private static final String XAI_GROK_URL = "https://api.x.ai/v1/chat/completions";
    private static final String DEEPSEEK_URL = "https://api.deepseek.com/chat/completions";
    private static final String OPENROUTER_URL = "https://openrouter.ai/api/v1/chat/completions";
    private static final String VERTEX_EXPRESS_BASE = "https://aiplatform.googleapis.com/v1/publishers/google/models/";
    private static final String PRIMARY_MODEL = "gemini-2.5-flash";
    private static final String FAST_FALLBACK_MODEL = "gemini-2.5-flash-lite";

    private final Context ctx;
    private final AbuzarVault vault;
    private final Deque<String> history = new ArrayDeque<>();
    private boolean historyPublicMode;

    AbuzarBrainApi(Context ctx, AbuzarVault vault) {
        this.ctx = ctx.getApplicationContext();
        this.vault = vault;
        historyPublicMode = vault.isPublicUserMode();
    }

    synchronized void clearHistory() {
        history.clear();
    }

    private synchronized String buildPromptWithHistory(String userText, boolean includeHistory) {
        if (historyPublicMode != vault.isPublicUserMode()) { history.clear(); historyPublicMode = vault.isPublicUserMode(); }
        if (!includeHistory || history.isEmpty()) return userText;
        StringBuilder sb = new StringBuilder("Previous conversation:\n");
        for (String h : history) sb.append(h).append('\n');
        sb.append("User: ").append(userText);
        return sb.toString();
    }

    private synchronized void rememberTurn(String userText, String modelText) {
        if (historyPublicMode != vault.isPublicUserMode()) { history.clear(); historyPublicMode = vault.isPublicUserMode(); return; }
        if (userText == null || modelText == null) return;
        history.addLast("User: " + userText.trim());
        history.addLast("Zoya: " + modelText.trim());
        while (history.size() > 10) history.removeFirst();
    }

    Reply generateWithSystem(String customSys, String prompt, String imageB64, boolean keepHistory, int maxTokens, double temperature, boolean enableSearch) {
        if (!vault.hasAnyAiKey() && !ZoyaOfflineLlmEngine.isInstalled(ctx)) {
            return new Reply(false, "Please enter at least one API Key (Gemini, OpenAI, xAI Grok, Groq, DeepSeek or OpenRouter) in Settings first.", "", 401);
        }
        if (!AbuzarNet.isOnline(ctx) || "offline_first".equalsIgnoreCase(vault.brainMode())) {
            String localAns = ZoyaOfflineLlmEngine.generateOfflineReply(ctx, vault, prompt);
            if (!localAns.isEmpty()) {
                ZoyaCreditLedger.recordBrainSuccess(ctx, "offline", "offline-gemma", prompt.length(), localAns.length(), 150L);
                AbuzarBus.log("sys", "🧠 Offline Local Gemma AI replied (100% On-Device · 0 Credit)");
                if (keepHistory) rememberTurn(prompt, localAns);
                return new Reply(true, localAns, "offline-gemma", 200);
            }
            if (!AbuzarNet.isOnline(ctx)) {
                return new Reply(false, "Internet OFF hai aur Offline Gemma .task model abhi installed nahi hai. Tools Folder -> OFFLINE AI se .task file import karein.", "", 0);
            }
        }

        String fullPrompt = buildPromptWithHistory(prompt, keepHistory);
        String sys = (customSys == null || customSys.isBlank()) ? vault.systemPrompt(false) : customSys;

        ZoyaHybridRouter.RouteDecision route = ZoyaHybridRouter.classify(prompt, imageB64 != null && !imageB64.isEmpty());
        if (enableSearch) {
            String k1 = vault.apiKey();
            if (!k1.isBlank() && ZoyaModelLimits.isAvailable("gemini1")) {
                long tS1 = android.os.SystemClock.elapsedRealtime();
                Reply rs = tryGeminiSearch(k1, sys, fullPrompt, imageB64, maxTokens, temperature);
                long dS1 = Math.max(1L, android.os.SystemClock.elapsedRealtime() - tS1);
                if (rs.ok()) {
                    ZoyaModelLimits.recordSuccess("gemini1");
                    String cleanS1 = ZoyaSpeechCleaner.cleanForDisplay(rs.text());
                    Reply out1 = cleanS1.isEmpty() ? rs : new Reply(true, cleanS1, rs.modelUsed(), rs.statusCode());
                    ZoyaCreditLedger.recordBrainSuccess(ctx, "gemini1", out1.modelUsed(), fullPrompt.length(), out1.text().length(), dS1);
                    if (keepHistory) rememberTurn(prompt, out1.text());
                    return out1;
                }
                ZoyaModelLimits.recordFailure("gemini1", rs.statusCode(), rs.text());
                ZoyaCreditLedger.recordBrainFailure(ctx, "gemini1", rs.statusCode());
            }
            String k2 = vault.geminiBackupKey();
            if (!k2.isBlank() && ZoyaModelLimits.isAvailable("gemini2")) {
                long tS2 = android.os.SystemClock.elapsedRealtime();
                Reply rs2 = tryGeminiSearch(k2, sys, fullPrompt, imageB64, maxTokens, temperature);
                long dS2 = Math.max(1L, android.os.SystemClock.elapsedRealtime() - tS2);
                if (rs2.ok()) {
                    ZoyaModelLimits.recordSuccess("gemini2");
                    String cleanS2 = ZoyaSpeechCleaner.cleanForDisplay(rs2.text());
                    Reply out2 = cleanS2.isEmpty() ? rs2 : new Reply(true, cleanS2, rs2.modelUsed(), rs2.statusCode());
                    ZoyaCreditLedger.recordBrainSuccess(ctx, "gemini2", out2.modelUsed(), fullPrompt.length(), out2.text().length(), dS2);
                    AbuzarBus.log("sys", "⚡ Auto-Failover → Gemini Backup Account #2 (Search)");
                    if (keepHistory) rememberTurn(prompt, out2.text());
                    return out2;
                }
                ZoyaModelLimits.recordFailure("gemini2", rs2.statusCode(), rs2.text());
                ZoyaCreditLedger.recordBrainFailure(ctx, "gemini2", rs2.statusCode());
            }
        }

        return runFailoverChain(sys, prompt, fullPrompt, imageB64, keepHistory, maxTokens, temperature, route);
    }

    Reply generate(String prompt, String imageB64, boolean keepHistory, int maxTokens, double temperature) {
        if (!vault.hasAnyAiKey() && !ZoyaOfflineLlmEngine.isInstalled(ctx)) {
            return new Reply(false, "Please enter your Gemini / OpenAI / xAI Grok / Groq / DeepSeek / OpenRouter API Key in Settings (⚙) first.", "", 401);
        }
        if (!AbuzarNet.isOnline(ctx) || "offline_first".equalsIgnoreCase(vault.brainMode())) {
            String localAns = ZoyaOfflineLlmEngine.generateOfflineReply(ctx, vault, prompt);
            if (!localAns.isEmpty()) {
                ZoyaCreditLedger.recordBrainSuccess(ctx, "offline", "offline-gemma", prompt.length(), localAns.length(), 150L);
                AbuzarBus.log("sys", "🧠 Offline Local Gemma AI replied (100% On-Device · 0 Credit)");
                if (keepHistory) rememberTurn(prompt, localAns);
                return new Reply(true, localAns, "offline-gemma", 200);
            }
            if (!AbuzarNet.isOnline(ctx)) {
                return new Reply(false, "Internet OFF hai aur Offline Gemma .task model abhi installed nahi hai. Tools Folder -> OFFLINE AI se .task file import karein.", "", 0);
            }
        }

        String fullPrompt = buildPromptWithHistory(prompt, keepHistory);
        String sys = vault.systemPrompt(false);
        ZoyaHybridRouter.RouteDecision route = ZoyaHybridRouter.classify(prompt, imageB64 != null && !imageB64.isEmpty());
        if (!route.chitchat()) {
            String qMem = ZoyaInfiniteMemoryDb.get(ctx).buildPromptMemoryBlock(prompt, !vault.isPublicUserMode());
            if (!qMem.isEmpty()) sys = sys + "\nRelevant Recalled Memories for this query: " + qMem;
        }
        return runFailoverChain(sys, prompt, fullPrompt, imageB64, keepHistory, maxTokens, temperature, route);
    }

    private Reply runFailoverChain(String sys, String rawPrompt, String fullPrompt, String imageB64, boolean keepHistory, int maxTokens, double temperature, ZoyaHybridRouter.RouteDecision route) {
        boolean hasImage = imageB64 != null && !imageB64.isEmpty();
        List<String> order = buildProviderOrder(vault.brainMode(), hasImage, route);
        Reply lastErr = new Reply(false, "No active AI provider responded.", "", 0);
        int attempted = 0;

        for (int pass = 0; pass < 2; pass++) {
            boolean allowCooled = (pass == 1);
            for (String provider : order) {
                if (!allowCooled && !ZoyaModelLimits.isAvailable(provider)) continue;
                if (allowCooled && ZoyaModelLimits.isAvailable(provider)) continue;
                Reply res = null;
                long tCall0 = android.os.SystemClock.elapsedRealtime();
                if ("gemini1".equals(provider)) {
                    String k1 = vault.apiKey();
                    if (k1.isBlank()) continue;
                    attempted++;
                    res = tryGeminiChain(k1, sys, fullPrompt, imageB64, maxTokens, temperature, route);
                } else if ("gemini2".equals(provider)) {
                    String k2 = vault.geminiBackupKey();
                    if (k2.isBlank()) continue;
                    attempted++;
                    res = tryGeminiChain(k2, sys, fullPrompt, imageB64, maxTokens, temperature, route);
                } else if ("openai".equals(provider)) {
                    String oak = vault.openAiKey();
                    if (oak.isBlank()) continue;
                    attempted++;
                    res = tryOpenAiChain(oak, sys, fullPrompt, imageB64, maxTokens, temperature, route);
                } else if ("xai_grok".equals(provider)) {
                    String xk = vault.xaiGrokKey();
                    if (xk.isBlank() || hasImage) continue;
                    attempted++;
                    res = tryXaiGrokChain(xk, sys, fullPrompt, maxTokens, temperature);
                } else if ("groq".equals(provider)) {
                    String gk = vault.groqKey();
                    if (gk.isBlank() || hasImage) continue;
                    attempted++;
                    res = tryGroqChain(gk, sys, fullPrompt, maxTokens, temperature);
                } else if ("deepseek".equals(provider)) {
                    String dk = vault.deepseekKey();
                    if (dk.isBlank() || hasImage) continue;
                    attempted++;
                    res = callOpenAiCompatible(DEEPSEEK_URL, dk, "deepseek-chat", sys, fullPrompt, null, maxTokens, temperature, false);
                } else if ("openrouter".equals(provider)) {
                    String ok = vault.openRouterKey();
                    if (ok.isBlank()) continue;
                    attempted++;
                    res = tryOpenRouterChain(ok, sys, fullPrompt, imageB64, maxTokens, temperature);
                }

                if (res != null) {
                    long elapsedMs = Math.max(1L, android.os.SystemClock.elapsedRealtime() - tCall0);
                    if (res.ok()) {
                        ZoyaModelLimits.recordSuccess(provider);
                        String cleanText = ZoyaSpeechCleaner.cleanForDisplay(res.text());
                        Reply cleaned = cleanText.isEmpty() ? res : new Reply(true, cleanText, res.modelUsed(), res.statusCode());
                        ZoyaCreditLedger.recordBrainSuccess(ctx, provider, cleaned.modelUsed(), fullPrompt.length(), cleaned.text().length(), elapsedMs);
                        if (attempted > 1) {
                            AbuzarBus.log("sys", "⚡ Auto-Failover → " + providerLabel(provider) + " (" + cleaned.modelUsed() + ")");
                        }
                        if (keepHistory) rememberTurn(rawPrompt, cleaned.text());
                        return cleaned;
                    }
                    ZoyaModelLimits.recordFailure(provider, res.statusCode(), res.text());
                    ZoyaCreditLedger.recordBrainFailure(ctx, provider, res.statusCode());
                    lastErr = res;
                }
            }
        }

        int code = lastErr.statusCode();
        String errMsg = ZoyaErrorExplainer.explain(code, lastErr.text(), lastErr.modelUsed());
        return new Reply(false, errMsg, lastErr.modelUsed(), code);
    }

    private static List<String> buildProviderOrder(String mode, boolean hasImage, ZoyaHybridRouter.RouteDecision route) {
        List<String> out = new ArrayList<>();
        if (hasImage) {
            out.add("gemini1");
            out.add("openai");
            out.add("gemini2");
            out.add("openrouter");
            return out;
        }
        String m = mode == null ? "auto" : mode.trim().toLowerCase(java.util.Locale.ROOT);
        if ("openai_first".equals(m)) {
            addUnique(out, "openai", "gemini1", "xai_grok", "deepseek", "groq", "gemini2", "openrouter");
        } else if ("grok_first".equals(m)) {
            addUnique(out, "xai_grok", "gemini1", "openai", "deepseek", "groq", "gemini2", "openrouter");
        } else if ("groq_first".equals(m)) {
            addUnique(out, "groq", "gemini1", "openai", "xai_grok", "deepseek", "gemini2", "openrouter");
        } else if ("deepseek_first".equals(m)) {
            addUnique(out, "deepseek", "openai", "gemini1", "xai_grok", "groq", "gemini2", "openrouter");
        } else if ("openrouter_first".equals(m)) {
            addUnique(out, "openrouter", "gemini1", "openai", "deepseek", "xai_grok", "groq", "gemini2");
        } else {
            // Smart Task-Aware Auto-Router: picks strongest available API for each job type!
            ZoyaHybridRouter.JobKind kind = route == null ? ZoyaHybridRouter.JobKind.CHAT : route.kind();
            if (kind == ZoyaHybridRouter.JobKind.CODE || kind == ZoyaHybridRouter.JobKind.SUBAGENT) {
                addUnique(out, "deepseek", "openai", "gemini1", "xai_grok", "openrouter", "gemini2", "groq");
            } else if (kind == ZoyaHybridRouter.JobKind.WEB) {
                addUnique(out, "gemini1", "openai", "xai_grok", "deepseek", "gemini2", "openrouter", "groq");
            } else if (kind == ZoyaHybridRouter.JobKind.CHAT && route != null && route.preferFastLite()) {
                addUnique(out, "groq", "gemini1", "openai", "xai_grok", "gemini2", "deepseek", "openrouter");
            } else {
                addUnique(out, "gemini1", "openai", "xai_grok", "deepseek", "groq", "gemini2", "openrouter");
            }
        }
        return out;
    }

    private static void addUnique(List<String> list, String... ids) {
        for (String id : ids) {
            if (!list.contains(id)) list.add(id);
        }
    }

    private static String providerLabel(String p) {
        return switch (p) {
            case "gemini1" -> "Gemini #1";
            case "gemini2" -> "Gemini Backup #2";
            case "openai" -> "OpenAI GPT";
            case "xai_grok" -> "xAI Grok";
            case "groq" -> "Groq Llama 3";
            case "deepseek" -> "DeepSeek";
            case "openrouter" -> "OpenRouter";
            default -> p;
        };
    }

    private static boolean isVertexExpressKey(String key) {
        return key != null && key.trim().startsWith("AQ.");
    }

    private static boolean isInvalidKeyError(Reply r) {
        if (r == null) return false;
        if (r.statusCode() == 401 || r.statusCode() == 403) return true;
        if (r.statusCode() == 400 && r.text() != null) {
            String low = r.text().toLowerCase(java.util.Locale.ROOT);
            return low.contains("api_key_invalid") || low.contains("api key not valid") || low.contains("invalid api key");
        }
        return false;
    }

    private static String extractShortErrorReason(String rawBody) {
        if (rawBody == null || rawBody.isBlank()) return "";
        try {
            JSONObject j = new JSONObject(rawBody);
            JSONObject err = j.optJSONObject("error");
            if (err != null) {
                String msg = err.optString("message", "").trim();
                if (!msg.isEmpty()) return msg.length() > 120 ? msg.substring(0, 120) + "…" : msg;
            }
            String msg = j.optString("message", "").trim();
            if (!msg.isEmpty()) return msg.length() > 120 ? msg.substring(0, 120) + "…" : msg;
        } catch (Exception ignored) {}
        String clean = rawBody.replaceAll("\\s+", " ").trim();
        return clean.length() > 100 ? clean.substring(0, 100) + "…" : clean;
    }

    private Reply tryGeminiSearch(String rawKey, String sys, String fullPrompt, String imageB64, int maxTokens, double temp) {
        String key = rawKey == null ? "" : rawKey.replaceAll("\\s+", "").trim();
        String[] searchModels = {PRIMARY_MODEL, FAST_FALLBACK_MODEL, "gemini-2.5-flash"};
        Reply last = new Reply(false, "Search unavailable", "", 0);
        for (String sm : searchModels) {
            Reply rs = callGenerateContentSearch(key, sm, sys, fullPrompt, imageB64, maxTokens, temp);
            if (rs.ok()) return rs;
            if (isInvalidKeyError(rs)) return rs;
            last = rs;
            if (rs.statusCode() == 503 || rs.statusCode() == 429) {
                try { Thread.sleep(350L); } catch (Exception ignored) {}
            }
        }
        Reply fallback = tryGeminiChain(key, sys, fullPrompt, imageB64, maxTokens, temp);
        if (fallback.ok()) return fallback;
        return last;
    }

    private Reply tryGeminiChain(String rawKey, String sys, String fullPrompt, String imageB64, int maxTokens, double temperature) {
        return tryGeminiChain(rawKey, sys, fullPrompt, imageB64, maxTokens, temperature, null);
    }

    private Reply tryGeminiChain(String rawKey, String sys, String fullPrompt, String imageB64, int maxTokens, double temperature, ZoyaHybridRouter.RouteDecision route) {
        String key = rawKey == null ? "" : rawKey.replaceAll("\\s+", "").trim();
        String primary = vault.chatModel();
        String secondary = vault.fallbackChatModel();
        boolean conserve = ZoyaCreditLedger.shouldConserveCredits(ctx, "gemini1")
            && (route == null || (route.kind() != ZoyaHybridRouter.JobKind.CODE && route.kind() != ZoyaHybridRouter.JobKind.VISUAL));
        boolean preferFast = (conserve || (route != null && route.preferFastLite())) && (imageB64 == null || imageB64.isEmpty());
        int thinkBudget = route != null ? route.thinkingBudget() : 0;

        String firstModel = (preferFast && !secondary.isBlank()) ? secondary : primary;
        String secondModel = firstModel.equalsIgnoreCase(primary) ? secondary : primary;

        // 1. Standard Gemini generateContent endpoint FIRST (works for all AIzaSy... keys without 403 /interactions restrictions)
        Reply r3 = callGenerateContent(key, firstModel, sys, fullPrompt, imageB64, maxTokens, temperature, thinkBudget, false);
        if (r3.ok()) return r3;

        if (!secondModel.equalsIgnoreCase(firstModel) && r3.statusCode() != 429) {
            Reply r4 = callGenerateContent(key, secondModel, sys, fullPrompt, imageB64, maxTokens, temperature, 0, false);
            if (r4.ok()) return r4;
        }

        // Secondary fallback to Interactions API only if generateContent didn't succeed
        if (!isInvalidKeyError(r3)) {
            Reply r1 = callInteractions(key, firstModel, sys, fullPrompt, imageB64, maxTokens, temperature);
            if (r1.ok()) return r1;
        }

        // 2. Vertex AI Express fallback ONLY if key starts with AQ. and standard endpoint didn't succeed
        if (isVertexExpressKey(key)) {
            Reply vr1 = callGenerateContent(key, primary, sys, fullPrompt, imageB64, maxTokens, temperature, 0, true);
            if (vr1.ok()) return vr1;
            if (!secondary.equalsIgnoreCase(primary)) {
                Reply vr2 = callGenerateContent(key, secondary, sys, fullPrompt, imageB64, maxTokens, temperature, 0, true);
                if (vr2.ok()) return vr2;
            }
            Reply vr3 = callGenerateContent(key, "gemini-2.5-flash", sys, fullPrompt, imageB64, maxTokens, temperature, 0, true);
            if (vr3.ok()) return vr3;
            return vr1;
        }

        if (!FAST_FALLBACK_MODEL.equalsIgnoreCase(firstModel) && !FAST_FALLBACK_MODEL.equalsIgnoreCase(secondModel)) {
            Reply r5 = callGenerateContent(key, FAST_FALLBACK_MODEL, sys, fullPrompt, imageB64, maxTokens, temperature, 0, false);
            if (r5.ok()) return r5;
        }
        if (!"gemini-2.5-flash".equalsIgnoreCase(firstModel) && !"gemini-2.5-flash".equalsIgnoreCase(secondModel) && !isInvalidKeyError(r3)) {
            Reply r6 = callGenerateContent(key, "gemini-2.5-flash", sys, fullPrompt, imageB64, maxTokens, temperature, 0, false);
            if (r6.ok()) return r6;
        }
        return r3;
    }

    private Reply tryOpenAiChain(String key, String sys, String fullPrompt, String imageB64, int maxTokens, double temp, ZoyaHybridRouter.RouteDecision route) {
        boolean fast = route != null && route.preferFastLite() && (imageB64 == null || imageB64.isEmpty());
        String first = fast ? "gpt-4o-mini" : "gpt-4o";
        String second = fast ? "gpt-4o" : "gpt-4o-mini";
        Reply r1 = callOpenAiCompatible(OPENAI_URL, key, first, sys, fullPrompt, imageB64, maxTokens, temp, false);
        if (r1.ok() || r1.statusCode() == 401 || r1.statusCode() == 403) return r1;
        return callOpenAiCompatible(OPENAI_URL, key, second, sys, fullPrompt, imageB64, maxTokens, temp, false);
    }

    private Reply tryXaiGrokChain(String key, String sys, String fullPrompt, int maxTokens, double temp) {
        Reply gx1 = callOpenAiCompatible(XAI_GROK_URL, key, "grok-3-mini", sys, fullPrompt, null, maxTokens, temp, false);
        if (gx1.ok() || gx1.statusCode() == 401 || gx1.statusCode() == 403) return gx1;
        return callOpenAiCompatible(XAI_GROK_URL, key, "grok-2-latest", sys, fullPrompt, null, maxTokens, temp, false);
    }

    private Reply tryGroqChain(String key, String sys, String fullPrompt, int maxTokens, double temp) {
        if (key != null && key.trim().startsWith("xai-")) {
            Reply gx1 = callOpenAiCompatible(XAI_GROK_URL, key, "grok-3-mini", sys, fullPrompt, null, maxTokens, temp, false);
            if (gx1.ok() || gx1.statusCode() == 401 || gx1.statusCode() == 403) return gx1;
            return callOpenAiCompatible(XAI_GROK_URL, key, "grok-2-latest", sys, fullPrompt, null, maxTokens, temp, false);
        }
        Reply r1 = callOpenAiCompatible(GROQ_URL, key, "llama-3.3-70b-versatile", sys, fullPrompt, null, maxTokens, temp, false);
        if (r1.ok() || r1.statusCode() == 401 || r1.statusCode() == 403) return r1;
        return callOpenAiCompatible(GROQ_URL, key, "llama-3.1-8b-instant", sys, fullPrompt, null, maxTokens, temp, false);
    }

    private Reply tryOpenRouterChain(String key, String sys, String fullPrompt, String imageB64, int maxTokens, double temp) {
        boolean hasImg = imageB64 != null && !imageB64.isEmpty();
        String[] models = hasImg
            ? new String[]{"google/gemini-2.0-flash-exp:free", "meta-llama/llama-3.2-11b-vision-instruct:free"}
            : new String[]{"meta-llama/llama-3.3-70b-instruct:free", "deepseek/deepseek-chat-v3-0324:free", "google/gemini-2.0-flash-exp:free"};
        Reply last = new Reply(false, "OpenRouter unavailable", "openrouter", 0);
        for (String m : models) {
            Reply r = callOpenAiCompatible(OPENROUTER_URL, key, m, sys, fullPrompt, imageB64, maxTokens, temp, true);
            if (r.ok() || r.statusCode() == 401 || r.statusCode() == 403) return r;
            last = r;
        }
        return last;
    }

    private Reply callOpenAiCompatible(String url, String key, String model, String sys, String prompt, String imageB64, int maxTokens, double temp, boolean openRouterHeaders) {
        try {
            JSONArray msgs = new JSONArray();
            if (sys != null && !sys.isBlank()) {
                msgs.put(new JSONObject().put("role", "system").put("content", sys));
            }
            if (imageB64 != null && !imageB64.isEmpty()) {
                JSONArray contentArr = new JSONArray()
                    .put(new JSONObject().put("type", "text").put("text", prompt))
                    .put(new JSONObject().put("type", "image_url").put("image_url",
                        new JSONObject().put("url", "data:image/jpeg;base64," + imageB64)));
                msgs.put(new JSONObject().put("role", "user").put("content", contentArr));
            } else {
                msgs.put(new JSONObject().put("role", "user").put("content", prompt));
            }
            JSONObject payload = new JSONObject()
                .put("model", model)
                .put("messages", msgs)
                .put("max_tokens", Math.max(128, maxTokens))
                .put("temperature", temp);

            Request.Builder rb = new Request.Builder()
                .url(url)
                .header("Authorization", "Bearer " + key)
                .header("Content-Type", "application/json")
                .post(RequestBody.create(payload.toString(), JSON_MT));
            if (openRouterHeaders) {
                rb.header("HTTP-Referer", "https://neuropilot.zoya.local");
                rb.header("X-Title", "NeuroPilot Zoya");
            }
            try (Response resp = AbuzarNet.client().newCall(rb.build()).execute()) {
                String body = resp.body() == null ? "" : resp.body().string();
                if (!resp.isSuccessful()) return new Reply(false, body, model, resp.code());
                JSONObject j = new JSONObject(body);
                JSONArray choices = j.optJSONArray("choices");
                if (choices == null || choices.length() == 0) return new Reply(false, "empty", model, resp.code());
                JSONObject msg = choices.optJSONObject(0).optJSONObject("message");
                String text = msg == null ? "" : msg.optString("content", "").trim();
                return text.isEmpty() ? new Reply(false, "empty", model, resp.code()) : new Reply(true, text, model, resp.code());
            }
        } catch (Exception e) {
            return new Reply(false, e.getMessage(), model, -1);
        }
    }

    private Reply callGenerateContentSearch(String key, String model, String sys, String prompt, String imageB64, int maxTokens, double temp) {
        try {
            JSONArray parts = new JSONArray().put(new JSONObject().put("text", prompt));
            if (imageB64 != null && !imageB64.isEmpty()) {
                parts.put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", "image/jpeg").put("data", imageB64)));
            }
            JSONObject cfg = new JSONObject().put("maxOutputTokens", maxTokens).put("temperature", temp);
            JSONArray tools = new JSONArray().put(new JSONObject().put("google_search", new JSONObject()));
            JSONObject payload = new JSONObject()
                .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", sys))))
                .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)))
                .put("tools", tools)
                .put("generationConfig", cfg);
            Request.Builder rb = new Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent")
                .header("x-goog-api-key", key)
                .post(RequestBody.create(payload.toString(), JSON_MT));
            Request req = rb.build();
            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                String body = resp.body() == null ? "" : resp.body().string();
                if (!resp.isSuccessful()) return new Reply(false, body, model, resp.code());
                JSONObject j = new JSONObject(body);
                JSONArray cands = j.optJSONArray("candidates");
                if (cands == null || cands.length() == 0) return new Reply(false, "empty", model, resp.code());
                JSONObject content = cands.optJSONObject(0).optJSONObject("content");
                JSONArray outParts = content == null ? null : content.optJSONArray("parts");
                StringBuilder ans = new StringBuilder();
                if (outParts != null) {
                    for (int i = 0; i < outParts.length(); i++) ans.append(outParts.optJSONObject(i).optString("text", ""));
                }
                String txt = ans.toString().trim();
                return txt.isEmpty() ? new Reply(false, "empty", model, resp.code()) : new Reply(true, txt, model, resp.code());
            }
        } catch (Exception e) {
            return new Reply(false, e.getMessage(), model, -1);
        }
    }

    private Reply callInteractions(String key, String model, String sys, String prompt, String imageB64, int maxTokens, double temp) {
        try {
            JSONObject payload = new JSONObject();
            payload.put("model", model);
            if (sys != null && !sys.isBlank()) payload.put("system_instruction", sys);

            if (imageB64 != null && !imageB64.isEmpty()) {
                JSONArray content = new JSONArray()
                    .put(new JSONObject().put("type", "text").put("text", prompt))
                    .put(new JSONObject().put("type", "image").put("data", imageB64).put("mime_type", "image/jpeg"));
                payload.put("input", new JSONArray().put(
                    new JSONObject().put("type", "user_input").put("content", content)
                ));
            } else {
                payload.put("input", prompt);
            }

            payload.put("generation_config", new JSONObject()
                .put("temperature", temp)
                .put("max_output_tokens", maxTokens));

            Reply res = postInteractions(key, model, payload);
            if (res.ok() || res.statusCode() == 429 || res.statusCode() == 401 || res.statusCode() == 403) return res;

            if (imageB64 == null || imageB64.isEmpty()) {
                JSONObject minimal = new JSONObject()
                    .put("model", model)
                    .put("input", sys + "\n\n" + prompt);
                return postInteractions(key, model, minimal);
            }
            return res;
        } catch (Exception e) {
            return new Reply(false, e.getMessage(), model, -1);
        }
    }

    private Reply postInteractions(String key, String model, JSONObject payload) {
        try {
            Request req = new Request.Builder()
                .url(INTERACTIONS_URL)
                .header("x-goog-api-key", key)
                .post(RequestBody.create(payload.toString(), JSON_MT))
                .build();
            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                String body = resp.body() == null ? "" : resp.body().string();
                if (!resp.isSuccessful()) return new Reply(false, body, model, resp.code());
                String text = extractInteractionsText(body);
                if (!text.isEmpty()) return new Reply(true, text, model, resp.code());
                return new Reply(false, "empty", model, resp.code());
            }
        } catch (Exception e) {
            return new Reply(false, e.getMessage(), model, -1);
        }
    }

    private String extractInteractionsText(String body) {
        try {
            JSONObject j = new JSONObject(body);
            String direct = j.optString("output_text", "").trim();
            if (!direct.isEmpty()) return direct;

            StringBuilder sb = new StringBuilder();
            JSONArray outputs = j.optJSONArray("outputs");
            if (outputs != null) {
                for (int i = 0; i < outputs.length(); i++) {
                    JSONObject item = outputs.optJSONObject(i);
                    if (item == null) continue;
                    String t = item.optString("text", "");
                    if (!t.isEmpty()) sb.append(t);
                    JSONArray content = item.optJSONArray("content");
                    if (content != null) {
                        for (int k = 0; k < content.length(); k++) {
                            JSONObject p = content.optJSONObject(k);
                            if (p != null) {
                                String pt = p.optString("text", "");
                                if (!pt.isEmpty()) sb.append(pt);
                            }
                        }
                    }
                }
            }
            if (sb.length() > 0) return sb.toString().trim();

            JSONObject out = j.optJSONObject("output");
            if (out != null) {
                String t = out.optString("text", "").trim();
                if (!t.isEmpty()) return t;
            }
            return "";
        } catch (Exception e) {
            return "";
        }
    }

    private Reply callGenerateContent(String key, String model, String sys, String prompt, String imageB64, int maxTokens, double temp) {
        return callGenerateContent(key, model, sys, prompt, imageB64, maxTokens, temp, 0, false);
    }

    private Reply callGenerateContent(String key, String model, String sys, String prompt, String imageB64, int maxTokens, double temp, int thinkingBudget, boolean useVertexEndpoint) {
        try {
            JSONArray parts = new JSONArray().put(new JSONObject().put("text", prompt));
            if (imageB64 != null && !imageB64.isEmpty()) {
                parts.put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", "image/jpeg").put("data", imageB64)));
            }
            JSONObject cfg = new JSONObject().put("maxOutputTokens", maxTokens).put("temperature", temp);
            if (!useVertexEndpoint && model.contains("2.5-flash")) {
                cfg.put("thinkingConfig", new JSONObject().put("thinkingBudget", Math.max(0, thinkingBudget)));
            }
            JSONObject payload = new JSONObject()
                .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", sys))))
                .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)))
                .put("generationConfig", cfg);
            Request.Builder rb = new Request.Builder().post(RequestBody.create(payload.toString(), JSON_MT));
            if (useVertexEndpoint) {
                rb.url(VERTEX_EXPRESS_BASE + model + ":generateContent?key=" + java.net.URLEncoder.encode(key, java.nio.charset.StandardCharsets.UTF_8.name()));
            } else {
                rb.url("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent")
                  .header("x-goog-api-key", key);
            }
            Request req = rb.build();
            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                String body = resp.body() == null ? "" : resp.body().string();
                if (!resp.isSuccessful()) return new Reply(false, body, model, resp.code());
                JSONObject j = new JSONObject(body);
                JSONArray cands = j.optJSONArray("candidates");
                if (cands == null || cands.length() == 0) return new Reply(false, "empty", model, resp.code());
                JSONObject content = cands.optJSONObject(0).optJSONObject("content");
                JSONArray outParts = content == null ? null : content.optJSONArray("parts");
                StringBuilder ans = new StringBuilder();
                if (outParts != null) {
                    for (int i = 0; i < outParts.length(); i++) ans.append(outParts.optJSONObject(i).optString("text", ""));
                }
                String txt = ans.toString().trim();
                return txt.isEmpty() ? new Reply(false, "empty", model, resp.code()) : new Reply(true, txt, model, resp.code());
            }
        } catch (Exception e) {
            return new Reply(false, e.getMessage(), model, -1);
        }
    }
}
