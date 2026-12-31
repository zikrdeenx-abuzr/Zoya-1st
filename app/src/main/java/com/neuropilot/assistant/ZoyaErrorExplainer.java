package com.neuropilot.assistant;

import java.util.Locale;
import org.json.JSONObject;

/**
 * v16.9 Single Clean Error Explainer (ported from EricTechPro/jarvis errors.mjs).
 * Converts raw HTTP codes, JSON errors & socket failures into one short actionable user line.
 */
final class ZoyaErrorExplainer {
    private ZoyaErrorExplainer() {}

    static String explain(int statusCode, String rawBody, String modelOrProvider) {
        String low = rawBody == null ? "" : rawBody.toLowerCase(Locale.ROOT);
        String tag = (modelOrProvider == null || modelOrProvider.isBlank()) ? "" : (" [" + modelOrProvider + "]");

        if (statusCode == 401 || statusCode == 403
            || (statusCode == 400 && (low.contains("api_key_invalid") || low.contains("api key not valid") || low.contains("invalid api key")))) {
            return "API Key invalid (" + statusCode + "). Google AI Studio (aistudio.google.com/apikey) se 'AIzaSy...' key paste karein.";
        }
        if (statusCode == 402 || low.contains("insufficient_quota") || low.contains("credit balance") || low.contains("billing")) {
            return "Account credits khatam ho gaye hain (E42)" + tag + ". Backup key (Gemini #2 / Groq) add karein.";
        }
        if (statusCode == 429 || low.contains("resource_exhausted") || low.contains("rate limit") || low.contains("too many requests")) {
            return "Free rate limit reach ho gayi hai (429)" + tag + ". 1 minute ruk kar try karein ya Backup Gemini #2 / Groq key add karein.";
        }
        if (statusCode == 503 || statusCode == 529 || low.contains("overloaded") || low.contains("unavailable")) {
            return "AI server abhi busy hai (" + statusCode + ")" + tag + ". 5 second baad dobara try karein.";
        }
        if (statusCode == 404 || low.contains("model_not_found") || low.contains("not found")) {
            return "Selected model available nahi mila (404)" + tag + ". Settings mein model naam check karein.";
        }
        if (statusCode <= 0 || low.contains("timeout") || low.contains("timed out") || low.contains("unknownhost") || low.contains("connect")) {
            return "Network slow ya disconnect ho gaya (E20). Wi-Fi / 5G check karke dobara try karein.";
        }
        String shortReason = extractShortJsonMessage(rawBody);
        return "API error (" + statusCode + ")" + tag + (shortReason.isEmpty() ? "" : (": " + shortReason));
    }

    private static String extractShortJsonMessage(String raw) {
        if (raw == null || raw.isBlank()) return "";
        try {
            JSONObject j = new JSONObject(raw);
            JSONObject err = j.optJSONObject("error");
            if (err != null) {
                String m = err.optString("message", "").trim();
                if (!m.isEmpty()) return m.length() > 110 ? m.substring(0, 110) + "…" : m;
            }
            String m = j.optString("message", "").trim();
            if (!m.isEmpty()) return m.length() > 110 ? m.substring(0, 110) + "…" : m;
        } catch (Exception ignored) {}
        String clean = raw.replaceAll("\\s+", " ").trim();
        return clean.length() > 95 ? clean.substring(0, 95) + "…" : clean;
    }
}
