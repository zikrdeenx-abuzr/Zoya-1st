package com.neuropilot.assistant;

import android.content.Context;
import android.os.SystemClock;
import java.util.HashSet;
import java.util.Set;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Big-Tech Grade Native Function-Calling ReAct Autonomous Agent Loop.
 * Executes Plan -> Tool Call -> Observe -> Verify -> Final Answer across up to 5 autonomous steps,
 * supporting both Gemini 2.5 Native Function Calling and OpenAI/Groq/NVIDIA/Grok Tool Calling.
 */
final class ZoyaAutonomousReActEngine {
    interface AgentListener {
        void onStep(int step, String statusText);
        void onComplete(AbuzarBrainApi.Reply reply, int stepsUsed, long totalMs);
    }

    private static final MediaType JSON_MT = MediaType.parse("application/json; charset=utf-8");
    private static final String GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta/models/";
    private static final String GROQ_URL = "https://api.groq.com/openai/v1/chat/completions";
    private static final String NVIDIA_URL = "https://integrate.api.nvidia.com/v1/chat/completions";
    private static final String OPENAI_URL = "https://api.openai.com/v1/chat/completions";
    private static final String XAI_GROK_URL = "https://api.x.ai/v1/chat/completions";
    private static final int MAX_STEPS = 5;

    private ZoyaAutonomousReActEngine() {}

    /**
     * Lightweight detector for multi-step or tool-requiring commands so pure Q&A stays on sub-second SSE stream.
     */
    static boolean needsAutonomousTools(String query) {
        if (query == null) return false;
        String q = query.trim().toLowerCase(java.util.Locale.ROOT);
        if (q.isEmpty()) return false;
        return q.matches(".*\\b(open|kholo|khol|launch|click|tap|dabao|scroll|swipe|screen|padho|read screen|alarm|volume|awaz|mute|pc|laptop|computer|save note|yaad rakho|remember|recall|memory|whatsapp|youtube|settings|battery|telemetry|back jao|home jao|screen dekho|dikh raha|icon|button|screenshot|analyze screen|dekh kar|flipkart|amazon|myntra|meesho|blinkit|zepto|swiggy|zomato|shop|shopping|kharid|order|cart|mangwa|security|fingerprint|face lock|voice lock|deep research|research karo|detail mein batao|poori jankari|report banao|compare karo)\\b.*");
    }

    static void run(
            Context ctx,
            AbuzarVault vault,
            String baseSystemPrompt,
            String userGoal,
            AgentListener listener) {
        final long t0 = SystemClock.elapsedRealtimeNanos();
        String agentSys = (baseSystemPrompt == null ? "" : baseSystemPrompt + "\n")
            + "You are NeuroPilot Zoya + JARVIS Autonomous ReAct Agent on Android. "
            + "You have real tools to inspect device telemetry, open apps, read/click/tap/type on screen, set alarms, adjust volume, run PC bridge commands, and save/recall memory. "
            + "Call tools step-by-step whenever needed, observe their real results, never invent tool outcomes, and finish with a crisp 1-3 line Hinglish confirmation.";

        if (vault != null && AbuzarNet.isOnline(ctx)) {
            // 1. Try Gemini 2.5 Native Function Calling first
            String gemKey = !vault.apiKey().isBlank() ? vault.apiKey() : vault.geminiBackupKey();
            if (!gemKey.isBlank() && ZoyaStreamingBrain.isCircuitClosed("gemini")) {
                try {
                    AbuzarBrainApi.Reply rep = runGeminiLoop(ctx, vault, gemKey, vault.chatModel(), agentSys, userGoal, t0, listener);
                    if (rep != null && rep.ok()) {
                        ZoyaStreamingBrain.resetCircuit("gemini");
                        return;
                    }
                    if (rep != null && (rep.statusCode() == 401 || rep.statusCode() == 429 || rep.statusCode() >= 500)) {
                        ZoyaStreamingBrain.tripCircuit("gemini");
                    }
                } catch (Throwable t) {
                    ZoyaStreamingBrain.tripCircuit("gemini");
                    ZoyaRealtimeEngine.recordFault("react_gemini", t);
                }
            }

            // 2. Try OpenAI-compatible Native Tool Calling (Groq LPU -> NVIDIA NIM -> OpenAI -> xAI Grok)
            String[][] compat = {
                {"groq", GROQ_URL, vault.groqKey(), "llama-3.3-70b-versatile"},
                {"nvidia", NVIDIA_URL, vault.nvidiaKey(), "meta/llama-3.3-70b-instruct"},
                {"openai", OPENAI_URL, vault.openAiKey(), "gpt-4o-mini"},
                {"grok", XAI_GROK_URL, vault.xaiGrokKey(), "grok-3-mini"}
            };
            for (String[] c : compat) {
                String prov = c[0], url = c[1], key = c[2], model = c[3];
                if (key == null || key.isBlank() || !ZoyaStreamingBrain.isCircuitClosed(prov)) continue;
                try {
                    AbuzarBrainApi.Reply rep = runOpenAiLoop(ctx, vault, url, key, model, agentSys, userGoal, t0, listener);
                    if (rep != null && rep.ok()) {
                        ZoyaStreamingBrain.resetCircuit(prov);
                        return;
                    }
                    if (rep != null && (rep.statusCode() == 401 || rep.statusCode() == 429 || rep.statusCode() >= 500)) {
                        ZoyaStreamingBrain.tripCircuit(prov);
                    }
                } catch (Throwable t) {
                    ZoyaStreamingBrain.tripCircuit(prov);
                    ZoyaRealtimeEngine.recordFault("react_" + prov, t);
                }
            }
        }

        // Guaranteed fallback to unified brain
        AbuzarBrainApi.Reply fallback = ZoyaRealtimeEngine.brain(ctx)
            .generateWithSystem(agentSys, userGoal, null, true, 320, 0.3, true);
        long ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000L;
        if (listener != null) listener.onComplete(fallback, 1, ms);
    }

    private static AbuzarBrainApi.Reply runGeminiLoop(
            Context ctx, AbuzarVault vault, String apiKey, String model,
            String sys, String userGoal, long t0, AgentListener listener) throws Exception {
        String safeModel = (model == null || model.isBlank()) ? "gemini-2.5-flash" : model.trim();
        String url = GEMINI_BASE + safeModel + ":generateContent?key=" + apiKey;

        JSONArray contents = new JSONArray();
        contents.put(new JSONObject()
            .put("role", "user")
            .put("parts", new JSONArray().put(new JSONObject().put("text", userGoal))));
        JSONArray tools = ZoyaToolRegistry.buildGeminiTools();
        Set<String> seenCalls = new HashSet<>();

        for (int step = 1; step <= MAX_STEPS; step++) {
            JSONObject body = new JSONObject()
                .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", sys))))
                .put("contents", contents)
                .put("tools", tools)
                .put("generationConfig", new JSONObject().put("maxOutputTokens", 380).put("temperature", 0.25));

            Request req = new Request.Builder()
                .url(url)
                .post(RequestBody.create(body.toString(), JSON_MT))
                .build();

            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                int code = resp.code();
                String raw = resp.body() == null ? "" : resp.body().string();
                if (!resp.isSuccessful()) return new AbuzarBrainApi.Reply(false, "HTTP " + code, safeModel, code);

                JSONObject rootObj = new JSONObject(raw);
                JSONArray cands = rootObj.optJSONArray("candidates");
                if (cands == null || cands.length() == 0) return new AbuzarBrainApi.Reply(false, "Empty Gemini response", safeModel, 200);
                JSONObject modelContent = cands.getJSONObject(0).optJSONObject("content");
                if (modelContent == null) return new AbuzarBrainApi.Reply(false, "No content in Gemini response", safeModel, 200);
                JSONArray parts = modelContent.optJSONArray("parts");
                if (parts == null || parts.length() == 0) return new AbuzarBrainApi.Reply(false, "No parts", safeModel, 200);

                contents.put(modelContent);

                JSONArray responseParts = new JSONArray();
                StringBuilder finalText = new StringBuilder();
                boolean hadToolCall = false;

                for (int i = 0; i < parts.length(); i++) {
                    JSONObject part = parts.getJSONObject(i);
                    if (part.has("functionCall")) {
                        hadToolCall = true;
                        JSONObject fc = part.getJSONObject("functionCall");
                        String fnName = fc.optString("name", "");
                        JSONObject fnArgs = fc.optJSONObject("args");
                        String sig = fnName + ":" + (fnArgs == null ? "{}" : fnArgs.toString());

                        if (listener != null) listener.onStep(step, "⚡ Step " + step + ": " + fnName + "...");
                        ZoyaToolRegistry.ToolResult tr = seenCalls.add(sig)
                            ? ZoyaToolRegistry.execute(ctx, vault, fnName, fnArgs)
                            : new ZoyaToolRegistry.ToolResult(false, "Loop guard: identical tool call already executed.");

                        JSONObject fnResp = new JSONObject()
                            .put("name", fnName)
                            .put("response", new JSONObject().put("ok", tr.ok()).put("result", tr.output()));
                        responseParts.put(new JSONObject().put("functionResponse", fnResp));
                    } else if (part.has("text")) {
                        finalText.append(part.optString("text", ""));
                    }
                }

                if (!hadToolCall) {
                    long ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000L;
                    AbuzarBrainApi.Reply done = new AbuzarBrainApi.Reply(true, finalText.toString().trim(), safeModel + "-react", 200);
                    if (listener != null) listener.onComplete(done, step, ms);
                    return done;
                }

                contents.put(new JSONObject().put("role", "user").put("parts", responseParts));
            }
        }

        long ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000L;
        AbuzarBrainApi.Reply maxRep = new AbuzarBrainApi.Reply(true, "Autonomous steps complete ho gaye (max " + MAX_STEPS + " steps).", safeModel + "-react", 200);
        if (listener != null) listener.onComplete(maxRep, MAX_STEPS, ms);
        return maxRep;
    }

    private static AbuzarBrainApi.Reply runOpenAiLoop(
            Context ctx, AbuzarVault vault, String url, String apiKey, String model,
            String sys, String userGoal, long t0, AgentListener listener) throws Exception {
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", sys));
        messages.put(new JSONObject().put("role", "user").put("content", userGoal));
        JSONArray tools = ZoyaToolRegistry.buildOpenAiTools();
        Set<String> seenCalls = new HashSet<>();

        for (int step = 1; step <= MAX_STEPS; step++) {
            JSONObject body = new JSONObject()
                .put("model", model)
                .put("messages", messages)
                .put("tools", tools)
                .put("tool_choice", "auto")
                .put("max_tokens", 380)
                .put("temperature", 0.25);

            Request req = new Request.Builder()
                .url(url)
                .header("Authorization", "Bearer " + apiKey)
                .post(RequestBody.create(body.toString(), JSON_MT))
                .build();

            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                int code = resp.code();
                String raw = resp.body() == null ? "" : resp.body().string();
                if (!resp.isSuccessful()) return new AbuzarBrainApi.Reply(false, "HTTP " + code, model, code);

                JSONObject rootObj = new JSONObject(raw);
                JSONArray choices = rootObj.optJSONArray("choices");
                if (choices == null || choices.length() == 0) return new AbuzarBrainApi.Reply(false, "Empty choices", model, 200);
                JSONObject msg = choices.getJSONObject(0).getJSONObject("message");
                messages.put(msg);

                JSONArray toolCalls = msg.optJSONArray("tool_calls");
                if (toolCalls == null || toolCalls.length() == 0) {
                    String content = msg.optString("content", "").trim();
                    long ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000L;
                    AbuzarBrainApi.Reply done = new AbuzarBrainApi.Reply(!content.isEmpty(), content, model + "-react", 200);
                    if (done.ok() && listener != null) listener.onComplete(done, step, ms);
                    return done;
                }

                for (int i = 0; i < toolCalls.length(); i++) {
                    JSONObject tc = toolCalls.getJSONObject(i);
                    String tcId = tc.optString("id", "call_" + step + "_" + i);
                    JSONObject fn = tc.getJSONObject("function");
                    String fnName = fn.optString("name", "");
                    String rawArgs = fn.optString("arguments", "{}");
                    JSONObject fnArgs;
                    try { fnArgs = new JSONObject(rawArgs); } catch (Exception e) { fnArgs = new JSONObject(); }

                    String sig = fnName + ":" + fnArgs.toString();
                    if (listener != null) listener.onStep(step, "⚡ Step " + step + ": " + fnName + "...");
                    ZoyaToolRegistry.ToolResult tr = seenCalls.add(sig)
                        ? ZoyaToolRegistry.execute(ctx, vault, fnName, fnArgs)
                        : new ZoyaToolRegistry.ToolResult(false, "Loop guard: identical tool call already executed.");

                    messages.put(new JSONObject()
                        .put("role", "tool")
                        .put("tool_call_id", tcId)
                        .put("name", fnName)
                        .put("content", new JSONObject().put("ok", tr.ok()).put("result", tr.output()).toString()));
                }
            }
        }

        long ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000L;
        AbuzarBrainApi.Reply maxRep = new AbuzarBrainApi.Reply(true, "Autonomous steps complete ho gaye (max " + MAX_STEPS + " steps).", model + "-react", 200);
        if (listener != null) listener.onComplete(maxRep, MAX_STEPS, ms);
        return maxRep;
    }
}
