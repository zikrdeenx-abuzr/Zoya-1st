package com.neuropilot.assistant;

import android.content.Context;
import android.os.SystemClock;
import com.neuropilot.core.PaymentPolicy;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Upgrade #3: Multimodal Vision-Guided Universal Screen Control (Project Mariner / Computer-Use Architecture).
 * Captures live non-protected Android screen JPEG -> Gemini 2.5 Flash Vision / OpenAI GPT-4o Vision ->
 * returns normalized (0..1000) coordinates or visual understanding -> executes verified Accessibility gesture.
 */
final class ZoyaVisionScreenAgent {
    record VisionResult(boolean ok, String summary, float x, float y, double confidence) {}

    private static final MediaType JSON_MT = MediaType.parse("application/json; charset=utf-8");
    private static final String GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta/models/";
    private static final String OPENAI_URL = "https://api.openai.com/v1/chat/completions";

    private ZoyaVisionScreenAgent() {}

    static VisionResult locateAndOptionallyTap(Context ctx, AbuzarVault vault, String targetDesc, boolean executeTap) {
        if (!ZoyaAccessibilityService.isConnected()) {
            return new VisionResult(false, "Accessibility Service OFF hai. Vision control ke liye Settings mein ON karein.", -1, -1, 0);
        }
        String pkg = ZoyaAccessibilityService.activePackageName();
        if (PaymentPolicy.isProtectedPaymentPackage(pkg)) {
            return new VisionResult(false, "Safety Gate: Protected payment app (" + pkg + ") par vision tap blocked hai.", -1, -1, 0);
        }
        if (vault == null || !AbuzarNet.isOnline(ctx)) {
            return new VisionResult(false, "Vision grounding ke liye internet connection chahiye.", -1, -1, 0);
        }

        final long t0 = SystemClock.elapsedRealtimeNanos();
        String b64 = ZoyaAccessibilityService.captureNonProtectedScreenBase64();
        if (b64 == null || b64.isEmpty()) {
            return new VisionResult(false, "Screen capture unavailable (Android 11+ Accessibility screenshot required).", -1, -1, 0);
        }

        String prompt = "You are an Android Vision UI Grounding model. Active app: " + pkg + ". "
            + "Find the exact center of this UI target on the screenshot: \"" + targetDesc + "\". "
            + "Return ONLY strict JSON with no markdown: "
            + "{\"found\":true/false,\"x\":0-1000,\"y\":0-1000,\"confidence\":0.0-1.0,\"element\":\"short label\"} "
            + "where x=0 is left edge, x=1000 is right edge, y=0 is top edge, y=1000 is bottom edge.";

        String rawJson = callVisionModel(vault, b64, prompt, true);
        if (rawJson == null || rawJson.isBlank()) {
            return new VisionResult(false, "Vision model se response nahi mila (Gemini/OpenAI key check karein).", -1, -1, 0);
        }

        try {
            JSONObject obj = extractJsonObject(rawJson);
            if (obj == null) return new VisionResult(false, "Vision output parse error: " + rawJson, -1, -1, 0);
            boolean found = obj.optBoolean("found", false);
            float x = (float) obj.optDouble("x", -1);
            float y = (float) obj.optDouble("y", -1);
            double conf = obj.optDouble("confidence", 0.0);
            String label = obj.optString("element", targetDesc);
            long ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000L;

            if (!found || x < 0 || x > 1000 || y < 0 || y > 1000 || conf < 0.55) {
                return new VisionResult(false, "Target '" + targetDesc + "' screen par clearly nahi mila (conf=" + String.format(java.util.Locale.US, "%.2f", conf) + ", " + ms + "ms).", x, y, conf);
            }

            if (executeTap) {
                // Re-verify safety gate immediately before dispatch
                String curPkg = ZoyaAccessibilityService.activePackageName();
                if (PaymentPolicy.isProtectedPaymentPackage(curPkg)) {
                    return new VisionResult(false, "Safety Gate: Payment app detected before tap.", x, y, conf);
                }
                boolean tapped = ZoyaAccessibilityService.tapNorm1000(x, y);
                return new VisionResult(tapped,
                    (tapped ? "Vision tapped '" : "Vision tap failed on '") + label + "' at (" + Math.round(x) + "," + Math.round(y) + ") in " + ms + "ms.",
                    x, y, conf);
            }
            return new VisionResult(true, "Located '" + label + "' at (" + Math.round(x) + "," + Math.round(y) + ") conf=" + String.format(java.util.Locale.US, "%.2f", conf) + " (" + ms + "ms).", x, y, conf);
        } catch (Throwable t) {
            ZoyaRealtimeEngine.recordFault("vision_locate", t);
            return new VisionResult(false, "Vision grounding error: " + t.getMessage(), -1, -1, 0);
        }
    }

    static VisionResult analyzeScreen(Context ctx, AbuzarVault vault, String question) {
        if (!ZoyaAccessibilityService.isConnected()) {
            return new VisionResult(false, "Accessibility Service OFF hai.", -1, -1, 0);
        }
        String pkg = ZoyaAccessibilityService.activePackageName();
        if (PaymentPolicy.isProtectedPaymentPackage(pkg)) {
            return new VisionResult(false, "Safety Gate: Protected payment app (" + pkg + ") ka screenshot blocked hai.", -1, -1, 0);
        }
        if (vault == null || !AbuzarNet.isOnline(ctx)) {
            return new VisionResult(false, "Visual screen analysis ke liye internet chahiye.", -1, -1, 0);
        }
        final long t0 = SystemClock.elapsedRealtimeNanos();
        String b64 = ZoyaAccessibilityService.captureNonProtectedScreenBase64();
        if (b64 == null || b64.isEmpty()) {
            return new VisionResult(false, "Screen capture unavailable.", -1, -1, 0);
        }
        String q = (question == null || question.isBlank()) ? "Is screen par kya dikh raha hai? 2-3 lines mein Hinglish mein samjhao." : question.trim();
        String prompt = "Active Android app: " + pkg + ". Answer concisely in Hinglish (2-4 lines, no markdown stars): " + q;
        String ans = callVisionModel(vault, b64, prompt, false);
        long ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000L;
        if (ans == null || ans.isBlank()) {
            return new VisionResult(false, "Vision analysis failed (check Gemini/OpenAI key).", -1, -1, 0);
        }
        return new VisionResult(true, ans.trim() + " (" + ms + "ms)", -1, -1, 1.0);
    }

    private static String callVisionModel(AbuzarVault vault, String jpegB64, String prompt, boolean expectJson) {
        // 1. Gemini 2.5 Flash Vision (Primary)
        String gemKey = !vault.apiKey().isBlank() ? vault.apiKey() : vault.geminiBackupKey();
        if (!gemKey.isBlank() && ZoyaStreamingBrain.isCircuitClosed("gemini")) {
            try {
                String model = !vault.chatModel().isBlank() ? vault.chatModel() : "gemini-2.5-flash";
                String url = GEMINI_BASE + model + ":generateContent?key=" + gemKey;
                JSONArray parts = new JSONArray()
                    .put(new JSONObject().put("text", prompt))
                    .put(new JSONObject().put("inlineData", new JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", jpegB64)));
                JSONObject genCfg = new JSONObject().put("maxOutputTokens", 260).put("temperature", 0.15);
                if (expectJson) genCfg.put("responseMimeType", "application/json");
                JSONObject body = new JSONObject()
                    .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)))
                    .put("generationConfig", genCfg);
                Request req = new Request.Builder().url(url).post(RequestBody.create(body.toString(), JSON_MT)).build();
                try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                    if (resp.isSuccessful() && resp.body() != null) {
                        JSONObject root = new JSONObject(resp.body().string());
                        JSONArray cands = root.optJSONArray("candidates");
                        if (cands != null && cands.length() > 0) {
                            JSONArray outParts = cands.getJSONObject(0).getJSONObject("content").getJSONArray("parts");
                            if (outParts.length() > 0) {
                                ZoyaStreamingBrain.resetCircuit("gemini");
                                return outParts.getJSONObject(0).optString("text", "");
                            }
                        }
                    } else if (resp.code() == 401 || resp.code() == 429 || resp.code() >= 500) {
                        ZoyaStreamingBrain.tripCircuit("gemini");
                    }
                }
            } catch (Throwable t) {
                ZoyaStreamingBrain.tripCircuit("gemini");
                ZoyaRealtimeEngine.recordFault("vision_gemini", t);
            }
        }

        // 2. OpenAI GPT-4o-mini Vision Fallback
        if (!vault.openAiKey().isBlank() && ZoyaStreamingBrain.isCircuitClosed("openai")) {
            try {
                JSONArray content = new JSONArray()
                    .put(new JSONObject().put("type", "text").put("text", prompt))
                    .put(new JSONObject().put("type", "image_url")
                        .put("image_url", new JSONObject().put("url", "data:image/jpeg;base64," + jpegB64)));
                JSONObject body = new JSONObject()
                    .put("model", "gpt-4o-mini")
                    .put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", content)))
                    .put("max_tokens", 260)
                    .put("temperature", 0.15);
                Request req = new Request.Builder()
                    .url(OPENAI_URL)
                    .header("Authorization", "Bearer " + vault.openAiKey())
                    .post(RequestBody.create(body.toString(), JSON_MT))
                    .build();
                try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                    if (resp.isSuccessful() && resp.body() != null) {
                        JSONObject root = new JSONObject(resp.body().string());
                        JSONArray choices = root.optJSONArray("choices");
                        if (choices != null && choices.length() > 0) {
                            ZoyaStreamingBrain.resetCircuit("openai");
                            return choices.getJSONObject(0).getJSONObject("message").optString("content", "");
                        }
                    } else if (resp.code() == 401 || resp.code() == 429 || resp.code() >= 500) {
                        ZoyaStreamingBrain.tripCircuit("openai");
                    }
                }
            } catch (Throwable t) {
                ZoyaStreamingBrain.tripCircuit("openai");
                ZoyaRealtimeEngine.recordFault("vision_openai", t);
            }
        }
        return "";
    }

    private static JSONObject extractJsonObject(String raw) {
        if (raw == null) return null;
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) return null;
        try {
            return new JSONObject(raw.substring(start, end + 1));
        } catch (Exception e) {
            return null;
        }
    }
}
