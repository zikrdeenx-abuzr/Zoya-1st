package com.neuropilot.assistant;

import android.content.Context;
import android.os.SystemClock;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Flagship Multi-Provider SSE Streaming Brain (Gemini 2.5 + Groq LPU + NVIDIA NIM + OpenAI + xAI Grok + DeepSeek).
 * Delivers sub-second Time-To-First-Token (TTFT), sentence-chunked TTS callbacks, and 0ms circuit-breaker failover.
 */
final class ZoyaStreamingBrain {
    interface StreamListener {
        void onToken(String delta, String fullSoFar, long ttftMs);
        void onSentence(String sentence, boolean isFirst);
        void onComplete(AbuzarBrainApi.Reply reply, long ttftMs, long totalMs);
    }

    private static final MediaType JSON_MT = MediaType.parse("application/json; charset=utf-8");
    private static final String GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta/models/";
    private static final String GROQ_URL = "https://api.groq.com/openai/v1/chat/completions";
    private static final String NVIDIA_URL = "https://integrate.api.nvidia.com/v1/chat/completions";
    private static final String OPENAI_URL = "https://api.openai.com/v1/chat/completions";
    private static final String XAI_GROK_URL = "https://api.x.ai/v1/chat/completions";
    private static final String DEEPSEEK_URL = "https://api.deepseek.com/chat/completions";

    private static final ConcurrentHashMap<String, Long> CIRCUIT_OPEN_UNTIL = new ConcurrentHashMap<>();
    private static final long COOLDOWN_MS = 45_000L;

    private ZoyaStreamingBrain() {}

    static boolean isCircuitClosed(String provider) {
        Long until = CIRCUIT_OPEN_UNTIL.get(provider);
        return until == null || SystemClock.elapsedRealtime() >= until;
    }

    static void tripCircuit(String provider) {
        CIRCUIT_OPEN_UNTIL.put(provider, SystemClock.elapsedRealtime() + COOLDOWN_MS);
    }

    static void resetCircuit(String provider) {
        CIRCUIT_OPEN_UNTIL.remove(provider);
    }

    static void stream(
            Context ctx,
            AbuzarVault vault,
            String systemPrompt,
            String userPrompt,
            int maxTokens,
            double temperature,
            StreamListener listener) {
        final long startNs = SystemClock.elapsedRealtimeNanos();
        if (vault != null && AbuzarNet.isOnline(ctx)) {
        List<String> providers = buildFastOrder(vault);

        for (String provider : providers) {
            if (!isCircuitClosed(provider)) continue;
            try {
                AbuzarBrainApi.Reply rep = null;
                if ("gemini".equals(provider)) {
                    String key = !vault.apiKey().isBlank() ? vault.apiKey() : vault.geminiBackupKey();
                    if (!key.isBlank()) {
                        rep = streamGemini(key, vault.chatModel(), systemPrompt, userPrompt, maxTokens, temperature, startNs, listener);
                    }
                } else if ("groq".equals(provider) && !vault.groqKey().isBlank()) {
                    rep = streamOpenAiCompat(GROQ_URL, vault.groqKey(), "llama-3.3-70b-versatile", systemPrompt, userPrompt, maxTokens, temperature, startNs, listener);
                } else if ("nvidia".equals(provider) && !vault.nvidiaKey().isBlank()) {
                    rep = streamOpenAiCompat(NVIDIA_URL, vault.nvidiaKey(), "meta/llama-3.3-70b-instruct", systemPrompt, userPrompt, maxTokens, temperature, startNs, listener);
                } else if ("openai".equals(provider) && !vault.openAiKey().isBlank()) {
                    rep = streamOpenAiCompat(OPENAI_URL, vault.openAiKey(), "gpt-4o-mini", systemPrompt, userPrompt, maxTokens, temperature, startNs, listener);
                } else if ("grok".equals(provider) && !vault.xaiGrokKey().isBlank()) {
                    rep = streamOpenAiCompat(XAI_GROK_URL, vault.xaiGrokKey(), "grok-3-mini", systemPrompt, userPrompt, maxTokens, temperature, startNs, listener);
                } else if ("deepseek".equals(provider) && !vault.deepseekKey().isBlank()) {
                    rep = streamOpenAiCompat(DEEPSEEK_URL, vault.deepseekKey(), "deepseek-chat", systemPrompt, userPrompt, maxTokens, temperature, startNs, listener);
                }

                if (rep != null && rep.ok()) {
                    resetCircuit(provider);
                    return;
                } else if (rep != null && (rep.statusCode() == 401 || rep.statusCode() == 429 || rep.statusCode() >= 500)) {
                    tripCircuit(provider);
                }
            } catch (Throwable t) {
                tripCircuit(provider);
                ZoyaRealtimeEngine.recordFault("stream_" + provider, t);
            }
        }

        }

        // Guaranteed fallback to unified non-streaming / offline MediaPipe engine
        AbuzarBrainApi.Reply fallback = ZoyaRealtimeEngine.brain(ctx)
            .generateWithSystem(systemPrompt, userPrompt, null, true, maxTokens, temperature, true);
        long totalMs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L;
        if (listener != null) {
            if (fallback.ok() && fallback.text() != null && !fallback.text().isBlank()) {
                listener.onSentence(fallback.text(), true);
            }
            listener.onComplete(fallback, totalMs, totalMs);
        }
    }

    private static List<String> buildFastOrder(AbuzarVault vault) {
        List<String> order = new ArrayList<>();
        // Ultra-low-latency priority: Groq LPU / Gemini 2.5 Flash / NVIDIA NIM / OpenAI / Grok / DeepSeek
        if (vault != null && !vault.groqKey().isBlank()) order.add("groq");
        order.add("gemini");
        if (vault == null || vault.groqKey().isBlank()) order.add("groq");
        order.add("nvidia");
        order.add("openai");
        order.add("grok");
        order.add("deepseek");
        return order;
    }

    private static AbuzarBrainApi.Reply streamGemini(
            String apiKey, String model, String sys, String prompt,
            int maxTokens, double temp, long startNs, StreamListener listener) throws Exception {
        String safeModel = (model == null || model.isBlank()) ? "gemini-2.5-flash" : model.trim();
        String url = GEMINI_BASE + safeModel + ":streamGenerateContent?alt=sse&key=" + apiKey;

        JSONObject body = new JSONObject();
        if (sys != null && !sys.isBlank()) {
            body.put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", sys))));
        }
        body.put("contents", new JSONArray().put(new JSONObject()
            .put("role", "user")
            .put("parts", new JSONArray().put(new JSONObject().put("text", prompt)))));
        JSONObject genCfg = new JSONObject()
            .put("maxOutputTokens", maxTokens)
            .put("temperature", temp)
            .put("thinkingConfig", new JSONObject().put("thinkingBudget", 0));
        body.put("generationConfig", genCfg);

        Request req = new Request.Builder()
            .url(url)
            .post(RequestBody.create(body.toString(), JSON_MT))
            .header("Accept", "text/event-stream")
            .build();

        return readSseResponse(req, safeModel, true, startNs, listener);
    }

    private static AbuzarBrainApi.Reply streamOpenAiCompat(
            String url, String apiKey, String model, String sys, String prompt,
            int maxTokens, double temp, long startNs, StreamListener listener) throws Exception {
        JSONArray messages = new JSONArray();
        if (sys != null && !sys.isBlank()) {
            messages.put(new JSONObject().put("role", "system").put("content", sys));
        }
        messages.put(new JSONObject().put("role", "user").put("content", prompt));

        JSONObject body = new JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("max_tokens", maxTokens)
            .put("temperature", temp)
            .put("stream", true);

        Request req = new Request.Builder()
            .url(url)
            .header("Authorization", "Bearer " + apiKey)
            .header("Accept", "text/event-stream")
            .post(RequestBody.create(body.toString(), JSON_MT))
            .build();

        return readSseResponse(req, model, false, startNs, listener);
    }

    private static AbuzarBrainApi.Reply readSseResponse(
            Request req, String model, boolean isGemini, long startNs, StreamListener listener) throws Exception {
        try (Response resp = AbuzarNet.client().newCall(req).execute()) {
            int code = resp.code();
            if (!resp.isSuccessful() || resp.body() == null) {
                return new AbuzarBrainApi.Reply(false, "HTTP " + code, model, code);
            }
            StringBuilder full = new StringBuilder();
            StringBuilder sentenceBuf = new StringBuilder();
            long ttftMs = -1L;
            boolean firstSentenceSent = false;

            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(resp.body().byteStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (!line.startsWith("data:")) continue;
                    String payload = line.substring(5).trim();
                    if (payload.isEmpty() || "[DONE]".equals(payload)) continue;
                    String delta = extractDelta(payload, isGemini);
                    if (delta == null || delta.isEmpty()) continue;

                    if (ttftMs < 0L) {
                        ttftMs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L;
                    }
                    full.append(delta);
                    sentenceBuf.append(delta);

                    if (listener != null) {
                        listener.onToken(delta, full.toString(), ttftMs);
                    }

                    // Flush complete sentence immediately for sub-second voice output
                    String chunk = sentenceBuf.toString();
                    int cut = findSentenceCut(chunk, !firstSentenceSent);
                    if (cut > 0 && listener != null) {
                        String ready = chunk.substring(0, cut).trim();
                        if (!ready.isEmpty()) {
                            listener.onSentence(ready, !firstSentenceSent);
                            firstSentenceSent = true;
                        }
                        sentenceBuf.delete(0, cut);
                    }
                }
            }

            String rem = sentenceBuf.toString().trim();
            if (!rem.isEmpty() && listener != null) {
                listener.onSentence(rem, !firstSentenceSent);
            }
            long totalMs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L;
            if (ttftMs < 0L) ttftMs = totalMs;

            String finalText = full.toString().trim();
            AbuzarBrainApi.Reply reply = new AbuzarBrainApi.Reply(!finalText.isEmpty(), finalText, model, 200);
            if (reply.ok() && listener != null) {
                listener.onComplete(reply, ttftMs, totalMs);
            }
            return reply;
        }
    }

    private static String extractDelta(String jsonStr, boolean isGemini) {
        try {
            JSONObject obj = new JSONObject(jsonStr);
            if (isGemini) {
                JSONArray cands = obj.optJSONArray("candidates");
                if (cands == null || cands.length() == 0) return "";
                JSONObject content = cands.getJSONObject(0).optJSONObject("content");
                if (content == null) return "";
                JSONArray parts = content.optJSONArray("parts");
                if (parts == null || parts.length() == 0) return "";
                return parts.getJSONObject(0).optString("text", "");
            } else {
                JSONArray choices = obj.optJSONArray("choices");
                if (choices == null || choices.length() == 0) return "";
                JSONObject delta = choices.getJSONObject(0).optJSONObject("delta");
                return delta == null ? "" : delta.optString("content", "");
            }
        } catch (Exception ignored) {
            return "";
        }
    }

    private static int findSentenceCut(String s, boolean isFirstChunk) {
        int minLen = isFirstChunk ? 16 : 24;
        if (s.length() < minLen) return -1;
        for (int i = minLen - 4; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '.' || c == '!' || c == '?' || c == '\u0964' || c == '\n') {
                return i + 1;
            }
            if (isFirstChunk && i >= 34 && (c == ',' || c == ':' || c == ';')) {
                return i + 1;
            }
        }
        return -1;
    }
}
