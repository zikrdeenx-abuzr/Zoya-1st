package com.neuropilot.assistant;

import android.content.Context;
import android.util.Base64;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Multi-Provider HD Cloud TTS Engine for NeuroPilot Zoya.
 * Adds 4 top-tier voice providers alongside Gemini & ElevenLabs:
 *   1. Sarvam AI (bulbul:v4-flash / bulbul:v3) — Best Indian Hindi/Hinglish
 *   2. Cartesia (sonic-3) — Ultra-fast <90ms expressive voice
 *   3. Microsoft Azure Speech Neural (F0 5L chars/mo free) — SwaraNeural / NeerjaNeural
 *   4. Google Cloud TTS (Neural2 10L + WaveNet 40L chars/mo free)
 * Includes automatic credit-exhaustion failover across all configured API keys.
 */
final class ZoyaMultiTtsEngine {
    static final String PROV_GEMINI = "gemini";
    static final String PROV_ELEVENLABS = "elevenlabs";
    static final String PROV_MAYA = "maya";
    static final String PROV_SARVAM = "sarvam";
    static final String PROV_CARTESIA = "cartesia";
    static final String PROV_AZURE = "azure";
    static final String PROV_GCLOUD = "gcloud";

    static final String DEFAULT_MAYA_VOICE = "Ananya";
    static final String DEFAULT_MAYA_MODEL = "Maya 2 Native";
    static final String DEFAULT_SARVAM_VOICE = "sanchita_hi_assistant";
    static final String DEFAULT_CARTESIA_VOICE = "e07c00bc-4134-4eae-9ea4-1a55fb45746b";
    static final String DEFAULT_AZURE_REGION = "centralindia";
    static final String DEFAULT_AZURE_VOICE = "hi-IN-SwaraNeural";
    static final String DEFAULT_GCLOUD_VOICE = "hi-IN-Neural2-A";

    private static final MediaType JSON_MT = MediaType.parse("application/json; charset=utf-8");
    private static final MediaType SSML_MT = MediaType.parse("application/ssml+xml; charset=utf-8");

    record SynthResult(boolean ok, String provider, File audioFile, int httpCode, String error) {
        boolean isQuotaOrAuthError() {
            return httpCode == 401 || httpCode == 402 || httpCode == 403 || httpCode == 429;
        }
    }

    private ZoyaMultiTtsEngine() {}

    static String normalizeProvider(String raw) {
        if (raw == null || raw.isBlank()) return PROV_GEMINI;
        String low = raw.trim().toLowerCase(Locale.ROOT);
        if (low.contains("eleven")) return PROV_ELEVENLABS;
        if (low.contains("maya") || low.contains("ananya") || low.contains("arjun")) return PROV_MAYA;
        if (low.contains("sarvam") || low.contains("bulbul")) return PROV_SARVAM;
        if (low.contains("cartesia") || low.contains("sonic")) return PROV_CARTESIA;
        if (low.contains("azure") || low.contains("microsoft") || low.contains("swara")) return PROV_AZURE;
        if (low.contains("gcloud") || low.contains("google_cloud") || low.contains("google cloud") || low.contains("wavenet") || low.contains("neural2")) {
            return PROV_GCLOUD;
        }
        return PROV_GEMINI;
    }

    static String displayLabel(String provider, AbuzarVault vault) {
        String p = normalizeProvider(provider);
        return switch (p) {
            case PROV_ELEVENLABS -> "ElevenLabs (" + vault.elevenLabsVoiceName() + ")";
            case PROV_MAYA -> "Maya (" + vault.mayaVoice() + " · " + vault.mayaModel() + ")";
            case PROV_SARVAM -> "Sarvam AI (" + vault.sarvamVoice() + ")";
            case PROV_CARTESIA -> "Cartesia Sonic";
            case PROV_AZURE -> "Azure (" + vault.azureTtsVoice() + ")";
            case PROV_GCLOUD -> "Google Cloud (" + vault.gcloudTtsVoice() + ")";
            default -> "Gemini (" + vault.geminiVoiceForPersona(vault.activePersona()) + ")";
        };
    }

    static boolean hasKeyForProvider(AbuzarVault vault, String provider) {
        if (vault == null) return false;
        return switch (normalizeProvider(provider)) {
            case PROV_ELEVENLABS -> !vault.elevenLabsKey().isBlank();
            case PROV_MAYA -> !vault.mayaApiKey().isBlank();
            case PROV_SARVAM -> !vault.sarvamApiKey().isBlank();
            case PROV_CARTESIA -> !vault.cartesiaApiKey().isBlank();
            case PROV_AZURE -> !vault.azureTtsKey().isBlank();
            case PROV_GCLOUD -> !vault.gcloudTtsKey().isBlank();
            default -> !vault.apiKey().isBlank() || !vault.geminiBackupKey().isBlank();
        };
    }

    static SynthResult synthesizeForProvider(Context ctx, AbuzarVault vault, String provider, String text) {
        String p = normalizeProvider(provider);
        if (text == null || text.isBlank()) {
            return new SynthResult(false, p, null, 400, "Empty text");
        }
        if (!AbuzarNet.isOnline(ctx)) {
            return new SynthResult(false, p, null, 0, "No internet connection");
        }
        return switch (p) {
            case PROV_MAYA -> synthesizeMaya(ctx, vault, text);
            case PROV_SARVAM -> synthesizeSarvam(ctx, vault, text);
            case PROV_CARTESIA -> synthesizeCartesia(ctx, vault, text);
            case PROV_AZURE -> synthesizeAzure(ctx, vault, text);
            case PROV_GCLOUD -> synthesizeGoogleCloud(ctx, vault, text);
            case PROV_ELEVENLABS -> {
                ZoyaElevenLabsEngine.SynthResult er = ZoyaElevenLabsEngine.synthesizeToMp3(ctx, vault, text, null, false);
                yield new SynthResult(er.ok(), PROV_ELEVENLABS, er.mp3File(), er.httpCode(), er.error());
            }
            default -> new SynthResult(false, PROV_GEMINI, null, 0, "Use native Gemini TTS");
        };
    }

    /**
     * Synthesizes using the active external provider first. If its credits/quota are exhausted
     * (401/402/403/429) and auto-failover is enabled, automatically falls through every other
     * configured external TTS API key before letting AbuzarTtsEngine fall back to Gemini/Offline.
     */
    static SynthResult synthesizeWithAutoFailover(Context ctx, AbuzarVault vault, String text) {
        String primary = normalizeProvider(vault.voiceProvider());
        List<String> chain = new ArrayList<>();
        if (!PROV_GEMINI.equals(primary) && hasKeyForProvider(vault, primary)) {
            chain.add(primary);
        }
        if (vault.voiceAutoFailover()) {
            String[] order = {PROV_MAYA, PROV_SARVAM, PROV_AZURE, PROV_GCLOUD, PROV_CARTESIA, PROV_ELEVENLABS};
            for (String cand : order) {
                if (!chain.contains(cand) && hasKeyForProvider(vault, cand)) {
                    if (PROV_ELEVENLABS.equals(cand) && !ZoyaPersonaEngine.allowsElevenLabs(vault.activePersona())) {
                        continue;
                    }
                    chain.add(cand);
                }
            }
        }
        SynthResult lastFail = new SynthResult(false, primary, null, 0, "No external voice key active");
        for (int i = 0; i < chain.size(); i++) {
            String prov = chain.get(i);
            SynthResult r = synthesizeForProvider(ctx, vault, prov, text);
            if (r.ok() && r.audioFile() != null) {
                if (i > 0) {
                    AbuzarBus.log("sys", "⚡ Voice Credit Auto-Failover → Switched to " + displayLabel(prov, vault));
                }
                return r;
            }
            lastFail = r;
            if (r.isQuotaOrAuthError()) {
                AbuzarBus.log("sys", "⚠️ " + prov.toUpperCase(Locale.ROOT) + " credits/quota issue (" + r.error() + ") — trying next voice engine…");
            }
        }
        return lastFail;
    }

    // -------------------------------------------------------------------------
    // 0. MAYA RESEARCH (Maya 2 Native / Emotional / Global)
    //    POST https://tts.mayaresearch.ai/v1/tts -> raw 24kHz 16-bit LE mono PCM
    //    Wrapped with a valid 44-byte RIFF WAV header for native Android MediaPlayer.
    // -------------------------------------------------------------------------
    static String normalizeMayaVoice(String raw) {
        if (raw == null || raw.isBlank()) return DEFAULT_MAYA_VOICE;
        return raw.trim().toLowerCase(Locale.ROOT).contains("arjun") ? "Arjun" : "Ananya";
    }

    static String normalizeMayaModel(String raw) {
        if (raw == null || raw.isBlank()) return DEFAULT_MAYA_MODEL;
        String low = raw.trim().toLowerCase(Locale.ROOT);
        if (low.contains("emotional")) return "Maya 2 Native Emotional";
        if (low.contains("global")) return "Maya 2 Global";
        return "Maya 2 Native";
    }

    private static SynthResult synthesizeMaya(Context ctx, AbuzarVault vault, String text) {
        String key = vault.mayaApiKey();
        if (key.isBlank()) return new SynthResult(false, PROV_MAYA, null, 401, "Maya API Key missing");
        // Maya voice names are strictly case-sensitive: "Ananya" or "Arjun"
        String voice = normalizeMayaVoice(vault.mayaVoice());
        String model = normalizeMayaModel(vault.mayaModel());

        // Maya supports up to ~130 words per single HTTP clip cleanly; keep clean plain text
        String cleanTxt = text.replaceAll("\\s+", " ").trim();
        if (cleanTxt.length() > 950) cleanTxt = cleanTxt.substring(0, 950);

        // If Maya 2 Native Emotional is selected, optionally apply verified official emotion tags
        if ("Maya 2 Native Emotional".equals(model) && !cleanTxt.startsWith("[")) {
            String mood = vault.zoyaMood();
            if (ZoyaEmotionCore.MOOD_LATE_NIGHT.equalsIgnoreCase(mood)) {
                cleanTxt = "[whispers] " + cleanTxt;
            } else if (ZoyaEmotionCore.MOOD_EXCITED_HAPPY.equalsIgnoreCase(mood)) {
                cleanTxt = "[excited] " + cleanTxt;
            } else if (ZoyaEmotionCore.MOOD_HURT_SULKING.equalsIgnoreCase(mood)) {
                cleanTxt = "[sad] " + cleanTxt;
            }
        }

        try {
            // Omit `language` so Maya auto-detects code-mixed Hindi + English (Hinglish) naturally
            JSONObject body = new JSONObject()
                .put("text", cleanTxt)
                .put("voice", voice)
                .put("model", model);

            Request req = new Request.Builder()
                .url("https://tts.mayaresearch.ai/v1/tts")
                .header("Authorization", "Bearer " + key)
                .header("Content-Type", "application/json")
                .post(RequestBody.create(body.toString(), JSON_MT))
                .build();

            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                int code = resp.code();
                if (!resp.isSuccessful() || resp.body() == null) {
                    String err = resp.body() == null ? "" : resp.body().string();
                    return new SynthResult(false, PROV_MAYA, null, code, "HTTP " + code + " " + compactErr(err));
                }
                String ct = resp.header("Content-Type", "");
                if (ct != null && ct.toLowerCase(Locale.ROOT).contains("json")) {
                    String err = resp.body().string();
                    return new SynthResult(false, PROV_MAYA, null, code, "Maya JSON error: " + compactErr(err));
                }
                byte[] pcm = resp.body().bytes();
                if (pcm.length < 512) {
                    return new SynthResult(false, PROV_MAYA, null, code, "Empty PCM audio from Maya");
                }
                File wav = writeTempWavFromPcm24k(ctx, "maya", pcm);
                return wav != null
                    ? new SynthResult(true, PROV_MAYA, wav, code, "")
                    : new SynthResult(false, PROV_MAYA, null, code, "WAV header write error");
            }
        } catch (Exception e) {
            return new SynthResult(false, PROV_MAYA, null, 0, e.getMessage() == null ? "Maya network error" : e.getMessage());
        }
    }

    private static File writeTempWavFromPcm24k(Context ctx, String prefix, byte[] pcm) {
        if (pcm == null || pcm.length < 256) return null;
        pruneOldTempAudio(ctx);
        // If server already returned a valid RIFF WAV container, write directly without double-wrapping header
        if (pcm.length >= 44 && pcm[0] == 'R' && pcm[1] == 'I' && pcm[2] == 'F' && pcm[3] == 'F') {
            return writeTempAudio(ctx, prefix, ".wav", pcm);
        }
        int sampleRate = 24000;
        int channels = 1;
        int bitsPerSample = 16;
        int byteRate = sampleRate * channels * (bitsPerSample / 8);
        int blockAlign = channels * (bitsPerSample / 8);
        int dataLen = pcm.length & ~1;
        int riffSize = 36 + dataLen;
        byte[] hdr = new byte[44];
        hdr[0] = 'R'; hdr[1] = 'I'; hdr[2] = 'F'; hdr[3] = 'F';
        hdr[4] = (byte) (riffSize & 0xff);
        hdr[5] = (byte) ((riffSize >> 8) & 0xff);
        hdr[6] = (byte) ((riffSize >> 16) & 0xff);
        hdr[7] = (byte) ((riffSize >> 24) & 0xff);
        hdr[8] = 'W'; hdr[9] = 'A'; hdr[10] = 'V'; hdr[11] = 'E';
        hdr[12] = 'f'; hdr[13] = 'm'; hdr[14] = 't'; hdr[15] = ' ';
        hdr[16] = 16; hdr[17] = 0; hdr[18] = 0; hdr[19] = 0;
        hdr[20] = 1; hdr[21] = 0; // PCM format
        hdr[22] = (byte) channels; hdr[23] = 0;
        hdr[24] = (byte) (sampleRate & 0xff);
        hdr[25] = (byte) ((sampleRate >> 8) & 0xff);
        hdr[26] = (byte) ((sampleRate >> 16) & 0xff);
        hdr[27] = (byte) ((sampleRate >> 24) & 0xff);
        hdr[28] = (byte) (byteRate & 0xff);
        hdr[29] = (byte) ((byteRate >> 8) & 0xff);
        hdr[30] = (byte) ((byteRate >> 16) & 0xff);
        hdr[31] = (byte) ((byteRate >> 24) & 0xff);
        hdr[32] = (byte) blockAlign; hdr[33] = 0;
        hdr[34] = (byte) bitsPerSample; hdr[35] = 0;
        hdr[36] = 'd'; hdr[37] = 'a'; hdr[38] = 't'; hdr[39] = 'a';
        hdr[40] = (byte) (dataLen & 0xff);
        hdr[41] = (byte) ((dataLen >> 8) & 0xff);
        hdr[42] = (byte) ((dataLen >> 16) & 0xff);
        hdr[43] = (byte) ((dataLen >> 24) & 0xff);
        try {
            File out = new File(ctx.getCacheDir(), "zoya_" + prefix + "_" + System.currentTimeMillis() + ".wav");
            try (FileOutputStream fos = new FileOutputStream(out)) {
                fos.write(hdr);
                fos.write(pcm, 0, dataLen);
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // 1. SARVAM AI (Bulbul v4-flash / Bulbul v3) — POST https://api.sarvam.ai/text-to-speech
    // -------------------------------------------------------------------------
    private static SynthResult synthesizeSarvam(Context ctx, AbuzarVault vault, String text) {
        String key = vault.sarvamApiKey();
        if (key.isBlank()) return new SynthResult(false, PROV_SARVAM, null, 401, "Sarvam API Key missing");
        String speaker = vault.sarvamVoice().trim().toLowerCase(Locale.ROOT);
        if (speaker.isEmpty()) speaker = DEFAULT_SARVAM_VOICE;
        String model = speaker.contains("_") ? "bulbul:v4-flash" : "bulbul:v3";
        String safeTxt = text.length() > 2400 ? text.substring(0, 2400) : text;
        double pace = Math.max(0.5, Math.min(2.0, (double) vault.voiceSpeed()));

        SynthResult first = callSarvamOnce(ctx, key, safeTxt, model, speaker, pace);
        if (!first.ok() && first.httpCode() == 400 && "bulbul:v4-flash".equals(model)) {
            return callSarvamOnce(ctx, key, safeTxt, "bulbul:v3", "priya", pace);
        }
        return first;
    }

    private static SynthResult callSarvamOnce(Context ctx, String key, String text, String model, String speaker, double pace) {
        try {
            JSONObject body = new JSONObject()
                .put("text", text)
                .put("language_code", "hi-IN")
                .put("model", model)
                .put("speaker", speaker)
                .put("output_audio_codec", "mp3")
                .put("speech_sample_rate", 24000)
                .put("pace", pace);

            Request req = new Request.Builder()
                .url("https://api.sarvam.ai/text-to-speech")
                .header("api-subscription-key", key)
                .header("Content-Type", "application/json")
                .post(RequestBody.create(body.toString(), JSON_MT))
                .build();

            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                int code = resp.code();
                String raw = resp.body() == null ? "" : resp.body().string();
                if (!resp.isSuccessful() || raw.isEmpty()) {
                    return new SynthResult(false, PROV_SARVAM, null, code, "HTTP " + code + " " + compactErr(raw));
                }
                JSONObject j = new JSONObject(raw);
                JSONArray audios = j.optJSONArray("audios");
                if (audios == null || audios.length() == 0) {
                    return new SynthResult(false, PROV_SARVAM, null, code, "No audio in Sarvam response");
                }
                byte[] bytes = Base64.decode(audios.optString(0, ""), Base64.DEFAULT);
                File f = writeTempAudio(ctx, "sarvam", ".mp3", bytes);
                return f != null
                    ? new SynthResult(true, PROV_SARVAM, f, code, "")
                    : new SynthResult(false, PROV_SARVAM, null, code, "Audio write error");
            }
        } catch (Exception e) {
            return new SynthResult(false, PROV_SARVAM, null, 0, e.getMessage() == null ? "Sarvam network error" : e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // 2. CARTESIA (Sonic-3) — POST https://api.cartesia.ai/tts/bytes
    // -------------------------------------------------------------------------
    private static SynthResult synthesizeCartesia(Context ctx, AbuzarVault vault, String text) {
        String key = vault.cartesiaApiKey();
        if (key.isBlank()) return new SynthResult(false, PROV_CARTESIA, null, 401, "Cartesia API Key missing");
        String voiceId = vault.cartesiaVoiceId().trim();
        if (voiceId.isEmpty()) voiceId = DEFAULT_CARTESIA_VOICE;
        String safeTxt = text.length() > 2000 ? text.substring(0, 2000) : text;

        SynthResult r = callCartesiaOnce(ctx, key, safeTxt, "sonic-3", voiceId);
        if (!r.ok() && (r.httpCode() == 400 || r.httpCode() == 404)) {
            return callCartesiaOnce(ctx, key, safeTxt, "sonic-2", voiceId);
        }
        return r;
    }

    private static SynthResult callCartesiaOnce(Context ctx, String key, String text, String modelId, String voiceId) {
        try {
            JSONObject body = new JSONObject()
                .put("model_id", modelId)
                .put("transcript", text)
                .put("voice", new JSONObject().put("mode", "id").put("id", voiceId))
                .put("language", "hi")
                .put("output_format", new JSONObject()
                    .put("container", "mp3")
                    .put("bit_rate", 128000)
                    .put("sample_rate", 44100));

            Request req = new Request.Builder()
                .url("https://api.cartesia.ai/tts/bytes")
                .header("Authorization", "Bearer " + key)
                .header("X-API-Key", key)
                .header("Cartesia-Version", "2025-04-16")
                .header("Content-Type", "application/json")
                .post(RequestBody.create(body.toString(), JSON_MT))
                .build();

            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                int code = resp.code();
                if (!resp.isSuccessful() || resp.body() == null) {
                    String err = resp.body() == null ? "" : resp.body().string();
                    return new SynthResult(false, PROV_CARTESIA, null, code, "HTTP " + code + " " + compactErr(err));
                }
                byte[] bytes = resp.body().bytes();
                File f = writeTempAudio(ctx, "cartesia", ".mp3", bytes);
                return f != null
                    ? new SynthResult(true, PROV_CARTESIA, f, code, "")
                    : new SynthResult(false, PROV_CARTESIA, null, code, "Audio write error");
            }
        } catch (Exception e) {
            return new SynthResult(false, PROV_CARTESIA, null, 0, e.getMessage() == null ? "Cartesia network error" : e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // 3. MICROSOFT AZURE SPEECH NEURAL (F0 5L chars/mo Free)
    // -------------------------------------------------------------------------
    private static SynthResult synthesizeAzure(Context ctx, AbuzarVault vault, String text) {
        String key = vault.azureTtsKey();
        if (key.isBlank()) return new SynthResult(false, PROV_AZURE, null, 401, "Azure Speech Key missing");
        String region = vault.azureTtsRegion().trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9-]", "");
        if (region.isEmpty()) region = DEFAULT_AZURE_REGION;
        String voice = vault.azureTtsVoice().trim();
        if (voice.isEmpty()) voice = DEFAULT_AZURE_VOICE;
        String lang = voice.length() >= 5 ? voice.substring(0, 5) : "hi-IN";

        int ratePct = Math.round((vault.voiceSpeed() - 1.0f) * 100f);
        ratePct = Math.max(-35, Math.min(40, ratePct));
        String rateStr = (ratePct >= 0 ? "+" : "") + ratePct + "%";

        String safeXml = escapeXml(text.length() > 2600 ? text.substring(0, 2600) : text);
        String ssml = "<speak version='1.0' xml:lang='" + lang + "'>"
            + "<voice xml:lang='" + lang + "' name='" + escapeXml(voice) + "'>"
            + "<prosody rate='" + rateStr + "'>" + safeXml + "</prosody>"
            + "</voice></speak>";

        try {
            String url = "https://" + region + ".tts.speech.microsoft.com/cognitiveservices/v1";
            Request req = new Request.Builder()
                .url(url)
                .header("Ocp-Apim-Subscription-Key", key)
                .header("Content-Type", "application/ssml+xml")
                .header("X-Microsoft-OutputFormat", "audio-24khz-96kbitrate-mono-mp3")
                .header("User-Agent", "NeuroPilotZoya")
                .post(RequestBody.create(ssml, SSML_MT))
                .build();

            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                int code = resp.code();
                if (!resp.isSuccessful() || resp.body() == null) {
                    String err = resp.body() == null ? "" : resp.body().string();
                    return new SynthResult(false, PROV_AZURE, null, code, "HTTP " + code + " (" + region + ") " + compactErr(err));
                }
                byte[] bytes = resp.body().bytes();
                File f = writeTempAudio(ctx, "azure", ".mp3", bytes);
                return f != null
                    ? new SynthResult(true, PROV_AZURE, f, code, "")
                    : new SynthResult(false, PROV_AZURE, null, code, "Audio write error");
            }
        } catch (Exception e) {
            return new SynthResult(false, PROV_AZURE, null, 0, e.getMessage() == null ? "Azure network error" : e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // 4. GOOGLE CLOUD TTS (Neural2 10L/mo + WaveNet 40L/mo Free)
    // -------------------------------------------------------------------------
    private static SynthResult synthesizeGoogleCloud(Context ctx, AbuzarVault vault, String text) {
        String key = vault.gcloudTtsKey();
        if (key.isBlank()) return new SynthResult(false, PROV_GCLOUD, null, 401, "Google Cloud TTS Key missing");
        String voiceName = vault.gcloudTtsVoice().trim();
        if (voiceName.isEmpty()) voiceName = DEFAULT_GCLOUD_VOICE;
        String langCode = voiceName.length() >= 5 ? voiceName.substring(0, 5) : "hi-IN";
        double rate = Math.max(0.5, Math.min(2.0, (double) vault.voiceSpeed()));
        String safeTxt = text.length() > 3200 ? text.substring(0, 3200) : text;

        try {
            JSONObject body = new JSONObject()
                .put("input", new JSONObject().put("text", safeTxt))
                .put("voice", new JSONObject()
                    .put("languageCode", langCode)
                    .put("name", voiceName))
                .put("audioConfig", new JSONObject()
                    .put("audioEncoding", "MP3")
                    .put("speakingRate", rate));

            Request req = new Request.Builder()
                .url("https://texttospeech.googleapis.com/v1/text:synthesize?key=" + key)
                .header("Content-Type", "application/json")
                .post(RequestBody.create(body.toString(), JSON_MT))
                .build();

            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                int code = resp.code();
                String raw = resp.body() == null ? "" : resp.body().string();
                if (!resp.isSuccessful() || raw.isEmpty()) {
                    return new SynthResult(false, PROV_GCLOUD, null, code, "HTTP " + code + " " + compactErr(raw));
                }
                JSONObject j = new JSONObject(raw);
                String b64 = j.optString("audioContent", "");
                if (b64.isEmpty()) {
                    return new SynthResult(false, PROV_GCLOUD, null, code, "Empty audioContent");
                }
                byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
                File f = writeTempAudio(ctx, "gcloud", ".mp3", bytes);
                return f != null
                    ? new SynthResult(true, PROV_GCLOUD, f, code, "")
                    : new SynthResult(false, PROV_GCLOUD, null, code, "Audio write error");
            }
        } catch (Exception e) {
            return new SynthResult(false, PROV_GCLOUD, null, 0, e.getMessage() == null ? "Google Cloud TTS network error" : e.getMessage());
        }
    }

    private static volatile long lastPruneMs = 0L;

    private static void pruneOldTempAudio(Context ctx) {
        long now = System.currentTimeMillis();
        if (ctx == null || (now - lastPruneMs) < 300_000L) return;
        lastPruneMs = now;
        try {
            File[] files = ctx.getCacheDir().listFiles();
            if (files == null) return;
            for (File f : files) {
                if (f != null && f.isFile() && f.getName().startsWith("zoya_")
                    && (f.getName().endsWith(".mp3") || f.getName().endsWith(".wav"))
                    && (now - f.lastModified()) > 1_200_000L) {
                    try { f.delete(); } catch (Exception ignored) {}
                }
            }
        } catch (Exception ignored) {}
    }

    private static File writeTempAudio(Context ctx, String prefix, String ext, byte[] bytes) {
        if (bytes == null || bytes.length < 256) return null;
        pruneOldTempAudio(ctx);
        try {
            File out = new File(ctx.getCacheDir(), "zoya_" + prefix + "_" + System.currentTimeMillis() + ext);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                fos.write(bytes);
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    private static String escapeXml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;");
    }

    private static String compactErr(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String c = raw.replaceAll("\\s+", " ").trim();
        return c.length() > 110 ? c.substring(0, 110) + "…" : c;
    }
}
