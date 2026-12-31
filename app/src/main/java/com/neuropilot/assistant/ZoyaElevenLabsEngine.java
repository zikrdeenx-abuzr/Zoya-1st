package com.neuropilot.assistant;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

final class ZoyaElevenLabsEngine {
    static final String DEFAULT_VOICE_ID = "o6oGcD5sIe5jfDb62Del";
    static final String DEFAULT_VOICE_NAME = "Tia Mirza";

    record ElVoice(String voiceId, String name, String folder, String description, String gender) {}
    record SynthResult(boolean ok, File mp3File, int httpCode, String error) {}

    private static final MediaType JSON_MT = MediaType.parse("application/json; charset=utf-8");
    private static final String BASE_URL = "https://api.elevenlabs.io/v1";

    private ZoyaElevenLabsEngine() {}

    static List<ElVoice> defaultVoices() {
        List<ElVoice> list = new ArrayList<>();
        list.add(new ElVoice("o6oGcD5sIe5jfDb62Del", "Tia Mirza", "Female · Romantic", "Sweet Romantic AI Girlfriend · Expressive, human-like & genuine (Default ★)", "Female"));
        list.add(new ElVoice("IDtcuDsxYTOIGN7AjCvp", "Laila", "Female · Romantic", "Soft, Romantic & Enchanting · Captivating, soft & deep", "Female"));
        list.add(new ElVoice("PId0lEbL3SOYkQZSraml", "Tara", "Female · Romantic", "Love Story & Romance Narrator · Calm, intimate & heartfelt", "Female"));
        list.add(new ElVoice("qkLUiyjSsACrPg8T6WoF", "Sia", "Female · Romantic", "Warm & Intimate Late Night Voice · Intimate & expressive", "Female"));
        return list;
    }

    static String resolveNameById(String voiceId, String fallback) {
        if (voiceId != null) {
            String trimmed = voiceId.trim();
            for (ElVoice v : defaultVoices()) {
                if (v.voiceId().equalsIgnoreCase(trimmed)) return v.name();
            }
        }
        return (fallback == null || fallback.isBlank()) ? DEFAULT_VOICE_NAME : fallback.trim();
    }

    static void fetchAccountVoices(Context ctx, AbuzarVault vault, Consumer<List<ElVoice>> callback) {
        new Thread(() -> {
            List<ElVoice> out = new ArrayList<>();
            String key = vault.elevenLabsKey();
            if (!key.isBlank() && AbuzarNet.isOnline(ctx)) {
                try {
                    Request req = new Request.Builder()
                        .url(BASE_URL + "/voices")
                        .header("xi-api-key", key)
                        .header("Accept", "application/json")
                        .get()
                        .build();
                    try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                        if (resp.isSuccessful() && resp.body() != null) {
                            JSONObject j = new JSONObject(resp.body().string());
                            JSONArray arr = j.optJSONArray("voices");
                            if (arr != null) {
                                for (int i = 0; i < arr.length(); i++) {
                                    JSONObject v = arr.optJSONObject(i);
                                    if (v == null) continue;
                                    String vid = v.optString("voice_id", "").trim();
                                    String name = v.optString("name", "").trim();
                                    if (vid.isEmpty() || name.isEmpty()) continue;
                                    JSONObject labels = v.optJSONObject("labels");
                                    String gender = labels == null ? "" : labels.optString("gender", "");
                                    String accent = labels == null ? "" : labels.optString("accent", "");
                                    String desc = v.optString("description", "").trim();
                                    if (desc.isEmpty() && labels != null) {
                                        String dLbl = labels.optString("description", "");
                                        String uc = labels.optString("use_case", labels.optString("use case", ""));
                                        desc = (dLbl + (accent.isEmpty() ? "" : " · " + accent) + (uc.isEmpty() ? "" : " · " + uc)).trim();
                                    }
                                    if (desc.isEmpty()) desc = "My ElevenLabs Voice (" + v.optString("category", "custom") + ")";
                                    boolean isMale = "male".equalsIgnoreCase(gender);
                                    if (!isMale) {
                                        out.add(new ElVoice(vid, name, "My Account", desc, "Female"));
                                    }
                                }
                            }
                        }
                    }
                } catch (Exception ignored) {}
            }
            callback.accept(out);
        }).start();
    }

    static File previewCacheFile(Context ctx, String voiceId) {
        File dir = new File(ctx.getCacheDir(), "zoya_el_previews_v98");
        if (!dir.exists()) dir.mkdirs();
        String safe = (voiceId == null ? "default" : voiceId).replaceAll("[^a-zA-Z0-9_-]", "_");
        return new File(dir, safe + ".mp3");
    }

    static SynthResult synthesizeToMp3(Context ctx, AbuzarVault vault, String text, String overrideVoiceId, boolean isPreview) {
        String key = vault.elevenLabsKey();
        if (key.isBlank()) {
            return new SynthResult(false, null, 401, "ElevenLabs API Key missing");
        }
        if (!AbuzarNet.isOnline(ctx)) {
            return new SynthResult(false, null, 0, "No internet connection");
        }
        String vid = (overrideVoiceId != null && !overrideVoiceId.isBlank())
            ? overrideVoiceId.trim()
            : vault.elevenLabsVoiceId();
        if (vid.isBlank()) vid = DEFAULT_VOICE_ID;

        String modelId = vault.elevenLabsModel();
        if (modelId.isBlank()) modelId = "eleven_multilingual_v2";

        if (isPreview) {
            File cached = previewCacheFile(ctx, vid);
            if (cached.isFile() && cached.length() > 3000L) {
                return new SynthResult(true, cached, 200, "cached");
            }
        }

        double stability = 0.38;
        double similarity = 0.82;
        double style = 0.54;
        double speed = Math.max(0.78, Math.min(1.12, (double) vault.voiceSpeed()));
        String mood = vault.zoyaMood();
        if (ZoyaEmotionCore.MOOD_FOCUSED.equalsIgnoreCase(mood)) {
            stability = 0.56;
            similarity = 0.82;
            style = 0.28;
        } else if (ZoyaEmotionCore.MOOD_DEEP_ROMANTIC.equalsIgnoreCase(mood)) {
            stability = 0.34;
            similarity = 0.82;
            style = 0.62;
            speed = Math.min(speed, 0.88);
        } else if (ZoyaEmotionCore.MOOD_HURT_SULKING.equalsIgnoreCase(mood) || ZoyaEmotionCore.MOOD_SOFT_CARING.equalsIgnoreCase(mood)) {
            stability = 0.35;
            similarity = 0.80;
            style = 0.58;
            speed = Math.min(speed, 0.88);
        } else if (ZoyaEmotionCore.MOOD_LATE_NIGHT.equalsIgnoreCase(mood) || ZoyaEmotionCore.MOOD_CALM_LOVELY.equalsIgnoreCase(mood)) {
            stability = 0.37;
            similarity = 0.81;
            style = 0.54;
            speed = Math.min(speed, 0.90);
        } else if (ZoyaEmotionCore.MOOD_EXCITED_HAPPY.equalsIgnoreCase(mood)) {
            stability = 0.44;
            similarity = 0.80;
            style = 0.60;
        }

        String shapedText = ZoyaEmotionCore.shapeRomanticSpeech(text, vault);
        try {
            JSONObject vs = new JSONObject()
                .put("stability", stability)
                .put("similarity_boost", similarity)
                .put("style", style)
                .put("speed", speed)
                .put("use_speaker_boost", true);
            JSONObject body = new JSONObject()
                .put("text", shapedText)
                .put("model_id", modelId)
                .put("voice_settings", vs);

            String url = BASE_URL + "/text-to-speech/" + vid + "?output_format=mp3_44100_128";
            Request req = new Request.Builder()
                .url(url)
                .header("xi-api-key", key)
                .header("Accept", "audio/mpeg")
                .post(RequestBody.create(body.toString(), JSON_MT))
                .build();

            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                int code = resp.code();
                if (!resp.isSuccessful() || resp.body() == null) {
                    String errBody = "";
                    try { if (resp.body() != null) errBody = resp.body().string(); } catch (Exception ignored) {}
                    if (code == 400 || code == 422) {
                        JSONObject safeVs = new JSONObject()
                            .put("stability", stability)
                            .put("similarity_boost", similarity)
                            .put("style", style)
                            .put("use_speaker_boost", true);
                        return retryFallbackModel(ctx, key, vid, shapedText, safeVs, isPreview);
                    }
                    return new SynthResult(false, null, code, "HTTP " + code + (errBody.isEmpty() ? "" : " " + errBody.substring(0, Math.min(80, errBody.length()))));
                }
                byte[] audioBytes = resp.body().bytes();
                if (audioBytes.length < 1500) {
                    return new SynthResult(false, null, code, "Empty audio response");
                }
                File outFile = isPreview
                    ? previewCacheFile(ctx, vid)
                    : new File(ctx.getCacheDir(), "zoya_el_live_" + System.currentTimeMillis() + ".mp3");
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    fos.write(audioBytes);
                }
                return new SynthResult(true, outFile, code, "");
            }
        } catch (Exception e) {
            return new SynthResult(false, null, -1, e.getClass().getSimpleName());
        }
    }

    private static SynthResult retryFallbackModel(Context ctx, String key, String vid, String text, JSONObject vs, boolean isPreview) {
        try {
            JSONObject body = new JSONObject()
                .put("text", text)
                .put("model_id", "eleven_multilingual_v2")
                .put("voice_settings", vs);
            String url = BASE_URL + "/text-to-speech/" + vid + "?output_format=mp3_44100_128";
            Request req = new Request.Builder()
                .url(url)
                .header("xi-api-key", key)
                .header("Accept", "audio/mpeg")
                .post(RequestBody.create(body.toString(), JSON_MT))
                .build();
            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                int code = resp.code();
                if (!resp.isSuccessful() || resp.body() == null) {
                    return new SynthResult(false, null, code, "HTTP " + code);
                }
                byte[] audioBytes = resp.body().bytes();
                if (audioBytes.length < 1500) return new SynthResult(false, null, code, "Empty audio");
                File outFile = isPreview
                    ? previewCacheFile(ctx, vid)
                    : new File(ctx.getCacheDir(), "zoya_el_live_" + System.currentTimeMillis() + ".mp3");
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    fos.write(audioBytes);
                }
                return new SynthResult(true, outFile, code, "");
            }
        } catch (Exception e) {
            return new SynthResult(false, null, -1, e.getClass().getSimpleName());
        }
    }
}
