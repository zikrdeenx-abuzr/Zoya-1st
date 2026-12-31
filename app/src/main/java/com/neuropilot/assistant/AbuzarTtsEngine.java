package com.neuropilot.assistant;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaPlayer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Base64;
import android.os.SystemClock;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

final class AbuzarTtsEngine {
    record VoiceProfile(String id, String folder, String character, String gender) {}

    static boolean isMaleVoice(String voiceId) {
        if (voiceId == null || voiceId.isBlank()) return false;
        for (VoiceProfile vp : allGeminiVoices()) {
            if (vp.id().equalsIgnoreCase(voiceId.trim())) {
                return "Male".equalsIgnoreCase(vp.gender());
            }
        }
        return false;
    }

    static List<VoiceProfile> allGeminiVoices() {
        List<VoiceProfile> v = new ArrayList<>();
        v.add(new VoiceProfile("Fola", "Female · Warm", "Warm, caring & emotional (Default Zoya ★)", "Female"));
        v.add(new VoiceProfile("Aoede", "Female · Warm", "Breezy, melodic & natural companion", "Female"));
        v.add(new VoiceProfile("Sulafat", "Female · Warm", "Deeply warm, comforting & empathetic", "Female"));
        v.add(new VoiceProfile("Vindemiatrix", "Female · Warm", "Gentle, calm & soothing late-night tone", "Female"));
        v.add(new VoiceProfile("Despina", "Female · Warm", "Smooth, soft & graceful delivery", "Female"));
        v.add(new VoiceProfile("Achernar", "Female · Warm", "Soft, delicate & reassuring voice", "Female"));
        v.add(new VoiceProfile("Callirrhoe", "Female · Warm", "Easy-going, relaxed & friendly", "Female"));
        v.add(new VoiceProfile("Leda", "Female · Warm", "Youthful, sweet & cheerful", "Female"));

        v.add(new VoiceProfile("Zephyr", "Female · Bright", "Bright, lively & crystal clear", "Female"));
        v.add(new VoiceProfile("Kore", "Female · Bright", "Firm, confident & articulate", "Female"));
        v.add(new VoiceProfile("Autonoe", "Female · Bright", "Radiant, bright & engaging", "Female"));
        v.add(new VoiceProfile("Erinome", "Female · Bright", "Clear, refined & balanced", "Female"));
        v.add(new VoiceProfile("Gacrux", "Female · Bright", "Mature, poised & steady", "Female"));
        v.add(new VoiceProfile("Laomedeia", "Female · Bright", "Upbeat, expressive & bubbly", "Female"));
        v.add(new VoiceProfile("Pulcherrima", "Female · Bright", "Forward, bold & energetic", "Female"));

        v.add(new VoiceProfile("Charon", "Male · Calm", "Informative, calm & grounded", "Male"));
        v.add(new VoiceProfile("Orus", "Male · Calm", "Firm, decisive & authoritative", "Male"));
        v.add(new VoiceProfile("Enceladus", "Male · Calm", "Breathy, soft & thoughtful", "Male"));
        v.add(new VoiceProfile("Algenib", "Male · Calm", "Gravelly, deep & resonant", "Male"));
        v.add(new VoiceProfile("Alnilam", "Male · Calm", "Firm, strong & composed", "Male"));
        v.add(new VoiceProfile("Iapetus", "Male · Calm", "Clear, steady & natural", "Male"));
        v.add(new VoiceProfile("Schedar", "Male · Calm", "Even, balanced & trustworthy", "Male"));
        v.add(new VoiceProfile("Umbriel", "Male · Calm", "Easy-going, mellow & relaxed", "Male"));
        v.add(new VoiceProfile("Rasalgethi", "Male · Calm", "Informative, crisp & analytical", "Male"));

        v.add(new VoiceProfile("Puck", "Male · Upbeat", "Upbeat, playful & energetic", "Male"));
        v.add(new VoiceProfile("Fenrir", "Male · Upbeat", "Excitable, dynamic & bold", "Male"));
        v.add(new VoiceProfile("Achird", "Male · Upbeat", "Friendly, warm & approachable", "Male"));
        v.add(new VoiceProfile("Algieba", "Male · Upbeat", "Smooth, polished & charismatic", "Male"));
        v.add(new VoiceProfile("Sadachbia", "Male · Upbeat", "Lively, spirited & engaging", "Male"));
        v.add(new VoiceProfile("Sadaltager", "Male · Upbeat", "Knowledgeable, articulate & sharp", "Male"));
        v.add(new VoiceProfile("Zubenelgenubi", "Male · Upbeat", "Casual, conversational & chill", "Male"));
        return v;
    }

    record VoiceOption(String id, String displayName, String language, String description) {
        String label() {
            String title = (displayName == null || displayName.isBlank()) ? id : displayName + " (" + id + ")";
            String desc = (description == null || description.isBlank()) ? "" : " — " + description;
            return title + desc;
        }
    }

    private static final MediaType JSON_MT = MediaType.parse("application/json; charset=utf-8");
    private static final String INTERACTIONS_URL = "https://generativelanguage.googleapis.com/v1beta/interactions";
    private static final String VOICES_URL = "https://generativelanguage.googleapis.com/v1beta/voices";
    private static final String LEGACY_TTS_MODEL = "gemini-2.5-flash-preview-tts";

    private final Context ctx;
    private final AbuzarVault vault;
    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private TextToSpeech localTts;
    private volatile boolean localReady = false;
    private volatile boolean localHindi = false;
    private volatile AudioTrack track;
    private volatile MediaPlayer mpPlayer;
    private volatile Runnable pendingGreetDone;
    private volatile long playbackGen = 0L;

    AbuzarTtsEngine(Context ctx, AbuzarVault vault) {
        this.ctx = ctx.getApplicationContext();
        this.vault = vault;
        this.localTts = new TextToSpeech(this.ctx, status -> {
            if (status == TextToSpeech.SUCCESS && localTts != null) {
                int r = localTts.setLanguage(new Locale("en", "IN"));
                localHindi = (r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED);
                localReady = true;
                localTts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String utteranceId) {
                        AbuzarBus.ttsSpeaking = true;
                        AbuzarBus.ttsSilentAfterMs = SystemClock.elapsedRealtime() + 8000L;
                    }
                    @Override public void onDone(String utteranceId) {
                        AbuzarBus.ttsSpeaking = false;
                        AbuzarBus.ttsSilentAfterMs = SystemClock.elapsedRealtime() + 900L;
                        fireGreetIfMatch(utteranceId);
                    }
                    @Override public void onError(String utteranceId) {
                        AbuzarBus.ttsSpeaking = false;
                        AbuzarBus.ttsSilentAfterMs = SystemClock.elapsedRealtime() + 400L;
                        fireGreetIfMatch(utteranceId);
                    }
                });
            }
        });
    }

    private void fireGreetIfMatch(String id) {
        if (!"greet".equals(id)) return;
        Runnable r = pendingGreetDone;
        pendingGreetDone = null;
        if (r != null) r.run();
    }

    boolean speakLocalGreeting(String bossName, Runnable onFinished) {
        if (!localReady || !localHindi || localTts == null) return false;
        pendingGreetDone = onFinished;
        localTts.speak("Yes " + bossName + "! How are you? Go ahead.", TextToSpeech.QUEUE_FLUSH, null, "greet");
        return true;
    }

    void speakLocalDeny(String bossName) {
        if (AbuzarBus.silentModeActive || !localReady || localTts == null) return;
        String msg = "Sorry, you are not my " + bossName + ". Until my " + bossName + " gives permission, I cannot talk to you.";
        localTts.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "deny");
    }

    private volatile long lastDenySpokenMs = 0L;

    void speakVoiceLockDenied(String bossName) {
        if (AbuzarBus.silentModeActive) return;
        long now = SystemClock.elapsedRealtime();
        if (now - lastDenySpokenMs < 6500L) return;
        lastDenySpokenMs = now;
        String boss = (bossName == null || bossName.isBlank()) ? "Boss" : bossName.trim();
        String msg = "Maaf kijiye, main sirf apne Boss " + boss + " ki aawaz par hi baat karti hoon.";
        AbuzarBus.log("ai", "🔒 " + msg);
        AbuzarBus.ttsSpeaking = true;
        AbuzarBus.ttsSilentAfterMs = now + 7000L;
        if (!vault.apiKey().isBlank() && AbuzarNet.isOnline(ctx)) {
            speakWithStyle(msg, "soft, polite, firm protective female voice", null);
            return;
        }
        if (localReady && localTts != null) {
            localTts.setSpeechRate(vault.voiceSpeed());
            localTts.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "deny_hi");
        }
    }

    void speakLocalFast(String text) {
        if (AbuzarBus.silentModeActive || !localReady || localTts == null || text == null || text.isBlank()) return;
        localTts.setSpeechRate(1.12f);
        localTts.speak(stripTags(text), TextToSpeech.QUEUE_ADD, null, "fast");
    }

    void speakInstantBeatCue(String cue) {
        if (AbuzarBus.silentModeActive || !localReady || localTts == null || cue == null || cue.isBlank()) return;
        try {
            ZoyaAudioRouter.applyMode(ctx, vault.isEarbudsCallMode());
            localTts.setAudioAttributes(ZoyaAudioRouter.buildPlaybackAttributes(vault.isEarbudsCallMode()));
            localTts.setSpeechRate(1.08f);
            android.os.Bundle params = new android.os.Bundle();
            params.putString(TextToSpeech.Engine.KEY_PARAM_STREAM,
                String.valueOf(vault.isEarbudsCallMode() ? AudioManager.STREAM_VOICE_CALL : AudioManager.STREAM_MUSIC));
            params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f);
            localTts.speak(cue.trim(), TextToSpeech.QUEUE_FLUSH, params, "instant_beat");
        } catch (Throwable ignored) {}
    }

    void speakUrgentFast(String text, Runnable onDone) {
        if (AbuzarBus.silentModeActive || text == null || text.isBlank()) {
            if (onDone != null) onDone.run();
            return;
        }
        String clean = stripTags(text).replace("...", ", ").trim();
        if (localReady && localTts != null) {
            try {
                localTts.setSpeechRate(1.15f);
                localTts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "urgent_fast");
                if (onDone != null) {
                    long estMs = Math.max(900L, Math.min(3500L, clean.length() * 55L));
                    new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(onDone, estMs);
                }
                return;
            } catch (Exception ignored) {}
        }
        speak(clean, onDone);
    }

    void speakForActiveCall(String text, Runnable onDone) {
        if (AbuzarBus.silentModeActive || text == null || text.isBlank()) {
            if (onDone != null) onDone.run();
            return;
        }
        String clean = stripTags(text).replace("...", ", ").trim();
        ZoyaCallDelegateEngine.boostLoudspeaker(ctx);
        if (localReady && localTts != null) {
            try {
                int hiRes = localTts.setLanguage(new Locale("hi", "IN"));
                if (hiRes == TextToSpeech.LANG_MISSING_DATA || hiRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                    localTts.setLanguage(new Locale("en", "IN"));
                }
                localTts.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
                localTts.setSpeechRate(0.98f);
                android.os.Bundle params = new android.os.Bundle();
                params.putString(TextToSpeech.Engine.KEY_PARAM_STREAM, String.valueOf(AudioManager.STREAM_MUSIC));
                params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f);
                localTts.speak(clean, TextToSpeech.QUEUE_FLUSH, params, "call_delegate_speak");
                if (onDone != null) {
                    long estMs = Math.max(2000L, Math.min(9000L, clean.length() * 80L));
                    new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(onDone, estMs);
                }
                return;
            } catch (Exception ignored) {}
        }
        speakUrgentFast(clean, onDone);
    }

    void speak(String text, Runnable onDone) {
        speakWithStyle(text, null, onDone);
    }

    private File previewCacheFile(String voiceId) {
        File dir = new File(ctx.getCacheDir(), "zoya_voice_previews_v88");
        if (!dir.exists()) dir.mkdirs();
        String safe = voiceId.replaceAll("[^a-zA-Z0-9_-]", "_").toLowerCase(Locale.ROOT);
        return new File(dir, safe + ".pcm");
    }

    private byte[] readCachedPreview(String voiceId) {
        File f = previewCacheFile(voiceId);
        if (!f.isFile() || f.length() < 4000L) return null;
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] buf = new byte[(int) f.length()];
            int off = 0;
            while (off < buf.length) {
                int r = fis.read(buf, off, buf.length - off);
                if (r <= 0) break;
                off += r;
            }
            return off == buf.length ? buf : null;
        } catch (Exception e) {
            return null;
        }
    }

    private void saveCachedPreview(String voiceId, byte[] pcm) {
        if (pcm == null || pcm.length < 4000) return;
        File f = previewCacheFile(voiceId);
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(pcm);
        } catch (Exception ignored) {}
    }

    void previewVoice(String voiceId, String characterDesc) {
        if (voiceId == null || voiceId.isBlank()) return;
        String id = voiceId.trim();
        String speakerName = vault.activeSpeakerName();
        String spokenLine = "Namaste " + speakerName + ", main " + id + " hoon. Zoya ke liye meri aawaz aisi sunai degi.";
        String promptLine = "Speak slowly, calmly, warmly and lovingly with gentle natural pauses: " + spokenLine;
        long gen = ++playbackGen;
        stopTrack();
        stopMediaPlayer();
        try { if (localTts != null) localTts.stop(); } catch (Exception ignored) {}
        AbuzarBus.voicePreviewPlaying = true;
        AbuzarBus.voicePreviewStatus = "⏳ Loading " + id + "…";
        AbuzarBus.update(AbuzarBus.OrbState.SPEAK, "Previewing " + id + "…");
        exec.execute(() -> {
            if (gen != playbackGen) return;
            byte[] cached = readCachedPreview(id);
            if (cached != null && gen == playbackGen) {
                AbuzarBus.voicePreviewStatus = "🔊 Playing " + id + " (Saved HD Cache)…";
                AbuzarBus.notifyListeners();
                playPreviewPcmLoud(cached, 24000, gen);
                if (gen == playbackGen) {
                    AbuzarBus.voicePreviewPlaying = false;
                    AbuzarBus.voicePreviewStatus = "✅ Played " + id + " (Cached HD)";
                    AbuzarBus.update(AbuzarBus.OrbState.IDLE, "Ready");
                }
                return;
            }

            String key = vault.apiKey();
            if (key.isBlank()) {
                AbuzarBus.voicePreviewStatus = "⚠️ Pehle Settings mein Gemini API Key save karein";
                AbuzarBus.voicePreviewPlaying = false;
                AbuzarBus.update(AbuzarBus.OrbState.IDLE, "Ready");
                return;
            }
            if (!AbuzarNet.isOnline(ctx)) {
                AbuzarBus.voicePreviewStatus = "⚠️ Internet OFF hai — Gemini voice ke liye net ON karein";
                AbuzarBus.voicePreviewPlaying = false;
                AbuzarBus.update(AbuzarBus.OrbState.IDLE, "Ready");
                return;
            }

            int[] lastCode = {0};
            boolean played = speakPreviewViaModel(promptLine, id, "gemini-2.5-flash-preview-tts", gen, lastCode);
            if (!played && gen == playbackGen && lastCode[0] == 503) {
                try { Thread.sleep(1000L); } catch (Exception ignored) {}
                played = speakPreviewViaModel(promptLine, id, "gemini-2.5-flash-preview-tts", gen, lastCode);
            }
            if (!played && gen == playbackGen && lastCode[0] != 429 && lastCode[0] != 401 && lastCode[0] != 403) {
                played = speakPreviewViaModel(promptLine, id, "gemini-2.5-pro-preview-tts", gen, lastCode);
            }

            if (gen == playbackGen) {
                AbuzarBus.voicePreviewPlaying = false;
                if (played) {
                    AbuzarBus.voicePreviewStatus = "✅ Played & Cached: " + id + " (Gemini HD)";
                } else if (lastCode[0] == 429) {
                    AbuzarBus.voicePreviewStatus = "⏳ Free API limit (429) — 15–20 sec ruk kar Play dabayein (ya Select karke Live mein sunein)";
                } else if (lastCode[0] == 401 || lastCode[0] == 403) {
                    AbuzarBus.voicePreviewStatus = "⚠️ Gemini API Key invalid ya blocked (" + lastCode[0] + ")";
                } else if (lastCode[0] == 503) {
                    AbuzarBus.voicePreviewStatus = "⏳ Gemini server busy (503) — 5 sec baad dobara Play dabayein";
                } else {
                    AbuzarBus.voicePreviewStatus = "⚠️ Voice preview error (HTTP " + lastCode[0] + ") — Dobara try karein";
                }
                AbuzarBus.update(AbuzarBus.OrbState.IDLE, "Ready");
            }
        });
    }

    private boolean speakPreviewViaModel(String text, String voiceId, String modelName, long gen, int[] codeOut) {
        String key = vault.apiKey();
        if (key.isBlank() || !AbuzarNet.isOnline(ctx)) return false;
        String apiVoice = "Fola".equalsIgnoreCase(voiceId) ? "Aoede" : voiceId;
        try {
            JSONObject payload = new JSONObject()
                .put("contents", new JSONArray().put(
                    new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", text)))
                ))
                .put("generationConfig", new JSONObject()
                    .put("responseModalities", new JSONArray().put("AUDIO"))
                    .put("speechConfig", new JSONObject().put("voiceConfig",
                        new JSONObject().put("prebuiltVoiceConfig", new JSONObject().put("voiceName", apiVoice))
                    ))
                );
            String url = "https://generativelanguage.googleapis.com/v1beta/models/" + modelName + ":generateContent";
            Request req = new Request.Builder()
                .url(url)
                .header("x-goog-api-key", key)
                .post(RequestBody.create(payload.toString(), JSON_MT))
                .build();
            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                if (codeOut != null && codeOut.length > 0) codeOut[0] = resp.code();
                if (!resp.isSuccessful() || resp.body() == null) return false;
                JSONObject j = new JSONObject(resp.body().string());
                JSONArray cands = j.optJSONArray("candidates");
                if (cands == null || cands.length() == 0) return false;
                JSONObject content = cands.optJSONObject(0).optJSONObject("content");
                JSONArray parts = content == null ? null : content.optJSONArray("parts");
                if (parts == null) return false;
                for (int i = 0; i < parts.length(); i++) {
                    JSONObject inline = parts.optJSONObject(i).optJSONObject("inlineData");
                    if (inline != null) {
                        String data = inline.optString("data", "");
                        String mime = inline.optString("mimeType", "");
                        int rate = parseSampleRate(mime, 24000);
                        if (!data.isEmpty() && gen == playbackGen) {
                            byte[] pcm = Base64.decode(data, Base64.DEFAULT);
                            if (rate == 24000) saveCachedPreview(voiceId, pcm);
                            AbuzarBus.voicePreviewStatus = "🔊 Playing " + voiceId + " (Gemini HD)…";
                            AbuzarBus.notifyListeners();
                            playPreviewPcmLoud(pcm, rate, gen);
                            return true;
                        }
                    }
                }
                return false;
            }
        } catch (Exception e) {
            if (codeOut != null && codeOut.length > 0) codeOut[0] = -1;
            return false;
        }
    }

    private static int parseSampleRate(String mime, int fallback) {
        if (mime == null || mime.isEmpty()) return fallback;
        int idx = mime.indexOf("rate=");
        if (idx < 0) return fallback;
        StringBuilder digits = new StringBuilder();
        for (int i = idx + 5; i < mime.length(); i++) {
            char c = mime.charAt(i);
            if (Character.isDigit(c)) digits.append(c);
            else break;
        }
        try {
            int r = Integer.parseInt(digits.toString());
            if (r >= 8000 && r <= 48000) return r;
        } catch (Exception ignored) {}
        return fallback;
    }

    private void playPreviewPcmLoud(byte[] pcm, int sampleRate, long gen) {
        stopTrack();
        ZoyaAudioRouter.applyMode(ctx, false);
        int minBuf = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioTrack t = new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build())
            .setAudioFormat(new AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .build())
            .setBufferSizeInBytes(Math.max(minBuf, sampleRate))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build();
        track = t;
        t.play();
        writePcmChunked(t, pcm, gen);
        closeTrackIfCurrent(t);
    }

    void speakWithStyle(String text, String overrideStyle, Runnable onDone) {
        if (AbuzarBus.silentModeActive || text == null) {
            if (onDone != null) onDone.run();
            return;
        }
        ZoyaInstantBeats.stopNow();
        String clean = ZoyaSpeechCleaner.cleanForSpeech(text);
        if (clean.isEmpty()) {
            if (onDone != null) onDone.run();
            return;
        }
        String style = (overrideStyle != null && !overrideStyle.isBlank())
            ? overrideStyle
            : ZoyaEmotionCore.detectVoiceStyle(clean, vault.ttsStyle(), vault.voiceSpeed(), vault.zoyaMood());
        long gen = ++playbackGen;
        exec.execute(() -> {
            if (gen != playbackGen) {
                if (onDone != null) onDone.run();
                return;
            }
            boolean extActive = vault.isExternalTtsActive() && AbuzarNet.isOnline(ctx);
            AbuzarBus.update(AbuzarBus.OrbState.SPEAK, extActive ? ("Speaking (" + vault.activeVoiceProviderLabel() + ")…") : "Speaking…");
            String k1Trim = vault.apiKey().replaceAll("\\s+", "").trim();
            String k2Trim = vault.geminiBackupKey().replaceAll("\\s+", "").trim();
            boolean hasAiStudioKey = (!k1Trim.isBlank() || !k2Trim.isBlank()) && AbuzarNet.isOnline(ctx);
            boolean played = false;
            if (extActive) {
                ZoyaMultiTtsEngine.SynthResult mr = ZoyaMultiTtsEngine.synthesizeWithAutoFailover(ctx, vault, stripTags(clean));
                if (mr.ok() && mr.audioFile() != null) {
                    if (gen == playbackGen) played = playMp3File(mr.audioFile(), false, true, gen);
                    else { try { mr.audioFile().delete(); } catch (Exception ignored) {} }
                } else if (!mr.ok() && gen == playbackGen) {
                    AbuzarBus.log("sys", "⚠️ " + mr.provider().toUpperCase(Locale.ROOT) + " (" + mr.error() + ") — Gemini fallback");
                }
            }
            if (!played && hasAiStudioKey && gen == playbackGen) {
                // Stream FIRST for lowest latency, then fall back to generateContent TTS
                played = speakViaInteractionsStream(clean, style, gen);
                if (!played && gen == playbackGen) played = speakViaLegacyGemini(stripTags(clean), style, gen);
                if (!played && gen == playbackGen) played = speakViaInteractionsOnce(clean, style, gen);
            }
            if (!played && !extActive && vault.voiceAutoFailover() && AbuzarNet.isOnline(ctx) && gen == playbackGen) {
                ZoyaMultiTtsEngine.SynthResult backupMr = ZoyaMultiTtsEngine.synthesizeWithAutoFailover(ctx, vault, stripTags(clean));
                if (backupMr.ok() && backupMr.audioFile() != null) {
                    if (gen == playbackGen) played = playMp3File(backupMr.audioFile(), false, true, gen);
                    else { try { backupMr.audioFile().delete(); } catch (Exception ignored) {} }
                }
            }
            if (played) {
                ZoyaCreditLedger.recordTtsUsage(ctx, extActive ? "external_cloud" : "gemini_cloud", clean.length());
            }
            // Fall back immediately to loud on-device Hindi/English TTS if no AI Studio TTS key or cloud TTS failed
            if (!played && gen == playbackGen && (!hasAiStudioKey || !vault.geminiOnlyVoice())) {
                speakOffline(stripTags(clean));
                ZoyaCreditLedger.recordTtsUsage(ctx, "local_free", clean.length());
            }
            if (gen == playbackGen) {
                AbuzarBus.OrbState next = AbuzarBus.watchActive ? AbuzarBus.OrbState.WATCH
                    : (AbuzarBus.handGestureActive || AbuzarBus.eyeGestureActive) ? AbuzarBus.OrbState.GESTURE
                    : AbuzarBus.OrbState.IDLE;
                AbuzarBus.update(next, "Ready");
            }
            if (onDone != null) onDone.run();
        });
    }


    private JSONObject buildInteractionsPayload(String text, String style, boolean stream) throws Exception {
        return buildInteractionsPayload(text, style, stream, vault.ttsVoice());
    }

    private JSONObject buildInteractionsPayload(String text, String style, boolean stream, String voiceId) throws Exception {
        JSONObject annotation = new JSONObject()
            .put("type", "speech_metadata")
            .put("style", style);
        JSONObject textBlock = new JSONObject()
            .put("type", "text")
            .put("text", text)
            .put("annotations", new JSONArray().put(annotation));
        JSONObject userInput = new JSONObject()
            .put("type", "user_input")
            .put("content", new JSONArray().put(textBlock));
        JSONObject responseFormat = new JSONObject()
            .put("type", "audio")
            .put("mime_type", "audio/l16")
            .put("sample_rate", 24000);
        JSONObject genConfig = new JSONObject()
            .put("speech_config", new JSONArray().put(new JSONObject().put("voice", voiceId)));
        JSONObject payload = new JSONObject()
            .put("model", vault.ttsModel())
            .put("input", new JSONArray().put(userInput))
            .put("response_format", responseFormat)
            .put("generation_config", genConfig);
        if (stream) payload.put("stream", true);
        return payload;
    }

    private boolean speakViaInteractionsStream(String text, String style, long gen) {
        String key = vault.apiKey().replaceAll("\\s+", "").trim();
        if (key.isBlank() || !AbuzarNet.isOnline(ctx)) return false;
        AudioTrack activeTrack = null;
        boolean wroteAudio = false;
        try {
            JSONObject payload = buildInteractionsPayload(text, style, true);
            Request req = new Request.Builder()
                .url(INTERACTIONS_URL)
                .header("x-goog-api-key", key)
                .header("Accept", "text/event-stream")
                .post(RequestBody.create(payload.toString(), JSON_MT))
                .build();
            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) return false;
                String ct = resp.header("Content-Type", "");
                if (ct != null && ct.contains("application/json")) {
                    byte[] pcm = extractInteractionAudio(resp.body().string());
                    if (pcm != null && pcm.length > 0 && gen == playbackGen) {
                        playPcm24k(pcm, gen);
                        return true;
                    }
                    return false;
                }
                activeTrack = openPcm24kTrack();
                BufferedReader reader = new BufferedReader(new InputStreamReader(resp.body().byteStream(), StandardCharsets.UTF_8));
                String line;
                while ((line = reader.readLine()) != null && gen == playbackGen && track == activeTrack) {
                    if (!line.startsWith("data:")) continue;
                    String jsonStr = line.substring(5).trim();
                    if (jsonStr.isEmpty() || "[DONE]".equals(jsonStr)) continue;
                    byte[] chunk = extractDeltaAudio(jsonStr);
                    if (chunk != null && chunk.length > 0) {
                        writePcmChunked(activeTrack, chunk, gen);
                        wroteAudio = true;
                    }
                }
                return wroteAudio;
            }
        } catch (Exception e) {
            return wroteAudio;
        } finally {
            closeTrackIfCurrent(activeTrack);
        }
    }

    private boolean speakViaInteractionsOnce(String text, String style, long gen) {
        return speakViaInteractionsOnceWithVoice(text, style, vault.ttsVoice(), gen);
    }

    private boolean speakViaInteractionsOnceWithVoice(String text, String style, String voiceId, long gen) {
        String key = vault.apiKey().replaceAll("\\s+", "").trim();
        if (key.isBlank() || !AbuzarNet.isOnline(ctx)) return false;
        try {
            JSONObject payload = buildInteractionsPayload(text, style, false, voiceId);
            Request req = new Request.Builder()
                .url(INTERACTIONS_URL)
                .header("x-goog-api-key", key)
                .post(RequestBody.create(payload.toString(), JSON_MT))
                .build();
            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) return false;
                byte[] pcm = extractInteractionAudio(resp.body().string());
                if (pcm != null && pcm.length > 0 && gen == playbackGen) {
                    playPcm24k(pcm, gen);
                    return true;
                }
                return false;
            }
        } catch (Exception e) {
            return false;
        }
    }

    private byte[] extractDeltaAudio(String jsonStr) {
        try {
            JSONObject ev = new JSONObject(jsonStr);
            String evType = ev.optString("event_type", ev.optString("type", ""));
            if ("step.delta".equals(evType) || ev.has("delta")) {
                JSONObject delta = ev.optJSONObject("delta");
                if (delta != null && "audio".equals(delta.optString("type", ""))) {
                    String data = delta.optString("data", "");
                    if (!data.isEmpty()) return Base64.decode(data, Base64.DEFAULT);
                }
            }
            return extractInteractionAudio(jsonStr);
        } catch (Exception e) {
            return null;
        }
    }

    private byte[] extractInteractionAudio(String body) {
        try {
            JSONObject j = new JSONObject(body);
            JSONObject outAudio = j.optJSONObject("output_audio");
            if (outAudio != null) {
                String d = outAudio.optString("data", "");
                if (!d.isEmpty()) return Base64.decode(d, Base64.DEFAULT);
            }
            JSONArray outputs = j.optJSONArray("outputs");
            if (outputs != null) {
                for (int i = 0; i < outputs.length(); i++) {
                    JSONObject o = outputs.optJSONObject(i);
                    if (o == null) continue;
                    String d = o.optString("data", "");
                    if (!d.isEmpty() && ("audio".equals(o.optString("type", "")) || o.optString("mime_type", "").startsWith("audio"))) {
                        return Base64.decode(d, Base64.DEFAULT);
                    }
                    JSONObject inner = o.optJSONObject("audio");
                    if (inner != null && !inner.optString("data", "").isEmpty()) {
                        return Base64.decode(inner.optString("data"), Base64.DEFAULT);
                    }
                }
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private boolean speakViaLegacyGemini(String text, String style, long gen) {
        String k1 = vault.apiKey();
        if (!k1.isBlank() && speakViaLegacyGeminiWithKey(k1, text, style, gen)) return true;
        String k2 = vault.geminiBackupKey();
        if (!k2.isBlank() && gen == playbackGen && speakViaLegacyGeminiWithKey(k2, text, style, gen)) {
            AbuzarBus.log("sys", "⚡ TTS Auto-Failover → Gemini Backup #2");
            return true;
        }
        return false;
    }

    private boolean speakViaLegacyGeminiWithKey(String rawKey, String text, String style, long gen) {
        String key = rawKey == null ? "" : rawKey.replaceAll("\\s+", "").trim();
        if (key.isBlank() || !AbuzarNet.isOnline(ctx)) return false;
        String directed = (style == null || style.isBlank())
            ? text
            : ("Speak aloud in a " + style + ". Express the emotion naturally with soft human pauses (do not read this direction):\n" + text);
        try {
            JSONObject payload = new JSONObject()
                .put("contents", new JSONArray().put(
                    new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", directed)))
                ))
                .put("generationConfig", new JSONObject()
                    .put("responseModalities", new JSONArray().put("AUDIO"))
                    .put("speechConfig", new JSONObject().put("voiceConfig",
                        new JSONObject().put("prebuiltVoiceConfig", new JSONObject().put("voiceName", "Fola".equalsIgnoreCase(vault.ttsVoice()) ? "Aoede" : vault.ttsVoice()))
                    ))
                );
            String url = "https://generativelanguage.googleapis.com/v1beta/models/" + LEGACY_TTS_MODEL + ":generateContent";
            Request req = new Request.Builder()
                .url(url)
                .header("x-goog-api-key", key)
                .post(RequestBody.create(payload.toString(), JSON_MT))
                .build();
            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) return false;
                JSONObject j = new JSONObject(resp.body().string());
                JSONArray cands = j.optJSONArray("candidates");
                if (cands == null || cands.length() == 0) return false;
                JSONObject content = cands.optJSONObject(0).optJSONObject("content");
                JSONArray parts = content == null ? null : content.optJSONArray("parts");
                if (parts == null) return false;
                for (int i = 0; i < parts.length(); i++) {
                    JSONObject inline = parts.optJSONObject(i).optJSONObject("inlineData");
                    if (inline != null) {
                        String data = inline.optString("data", "");
                        if (!data.isEmpty() && gen == playbackGen) {
                            playPcm24k(Base64.decode(data, Base64.DEFAULT), gen);
                            return true;
                        }
                    }
                }
                return false;
            }
        } catch (Exception e) {
            return false;
        }
    }

    static void fetchFemaleVoices(Context ctx, AbuzarVault vault, Consumer<List<VoiceOption>> callback) {
        new Thread(() -> {
            List<VoiceOption> list = new ArrayList<>();
            String key = vault.apiKey();
            if (!key.isBlank() && AbuzarNet.isOnline(ctx)) {
                list.addAll(queryVoiceLibrary(key, true));
                if (list.isEmpty()) list.addAll(queryVoiceLibrary(key, false));
            }
            if (list.isEmpty()) {
                list.add(new VoiceOption("Fola", "Fola", "hi-IN / en-IN", "Clear and friendly, Medium pitch (selected default ★)"));
                list.add(new VoiceOption("Aoede", "Aoede", "hi-IN / en-IN", "Warm, natural & breezy (supported on all models)"));
                list.add(new VoiceOption("Sulafat", "Sulafat", "hi-IN / en-IN", "Deeply warm, caring & emotional"));
                list.add(new VoiceOption("Vindemiatrix", "Vindemiatrix", "hi-IN / en-IN", "Gentle, calm & soothing"));
                list.add(new VoiceOption("Leda", "Leda", "hi-IN / en-IN", "Youthful, friendly & cheerful"));
                list.add(new VoiceOption("Kore", "Kore", "hi-IN / en-IN", "Clear, firm & articulate"));
            }
            callback.accept(list);
        }).start();
    }

    private static List<VoiceOption> queryVoiceLibrary(String key, boolean filterIndianLangs) {
        List<VoiceOption> out = new ArrayList<>();
        try {
            HttpUrl base = HttpUrl.parse(VOICES_URL);
            if (base == null) return out;
            HttpUrl.Builder b = base.newBuilder()
                .addQueryParameter("gender", "female")
                .addQueryParameter("type", "prebuilt")
                .addQueryParameter("page_size", "50");
            if (filterIndianLangs) {
                b.addQueryParameter("language_code", "hi-IN");
                b.addQueryParameter("language_code", "en-IN");
            }
            Request req = new Request.Builder()
                .url(b.build())
                .header("x-goog-api-key", key)
                .get()
                .build();
            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) return out;
                JSONObject j = new JSONObject(resp.body().string());
                JSONArray arr = j.optJSONArray("voices");
                if (arr == null) return out;
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject v = arr.optJSONObject(i);
                    if (v == null) continue;
                    String id = v.optString("id", v.optString("name", "")).trim();
                    if (id.isEmpty()) continue;
                    String dn = v.optString("display_name", v.optString("displayName", id));
                    String lang = v.optString("language_code", v.optString("languageCode", ""));
                    String desc = v.optString("description", "");
                    out.add(new VoiceOption(id, dn, lang, desc));
                }
            }
        } catch (Exception ignored) {}
        return out;
    }

    private AudioTrack openPcm24kTrack() {
        stopTrack();
        ZoyaAudioRouter.applyMode(ctx, vault.isEarbudsCallMode());
        int minBuf = AudioTrack.getMinBufferSize(24000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioTrack t = new AudioTrack.Builder()
            .setAudioAttributes(ZoyaAudioRouter.buildPlaybackAttributes(vault.isEarbudsCallMode()))
            .setAudioFormat(new AudioFormat.Builder()
                .setSampleRate(24000)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .build())
            .setBufferSizeInBytes(Math.max(minBuf, 16000))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build();
        try { t.setVolume(AudioTrack.getMaxVolume()); } catch (Throwable ignored) {}
        track = t;
        t.play();
        return t;
    }

    static byte[] boostPcmLoudness(byte[] src, int off, int len, float gain) {
        int safeLen = Math.min(len, src.length - off) & ~1;
        byte[] out = new byte[Math.max(0, safeLen)];
        for (int i = 0; i < safeLen; i += 2) {
            int s = (short) ((src[off + i + 1] << 8) | (src[off + i] & 0xFF));
            float v = s * gain;
            // Smooth soft-clipper above 27000 to keep loud voice crystal-clear without harsh clipping
            if (v > 27000f) v = 27000f + (5700f * (float) Math.tanh((v - 27000f) / 9000f));
            else if (v < -27000f) v = -27000f + (5700f * (float) Math.tanh((v + 27000f) / 9000f));
            int clamped = Math.max(-32767, Math.min(32767, Math.round(v)));
            out[i] = (byte) (clamped & 0xFF);
            out[i + 1] = (byte) ((clamped >> 8) & 0xFF);
        }
        return out;
    }

    private void writePcmChunked(AudioTrack t, byte[] pcm, long gen) {
        AbuzarBus.ttsSpeaking = true;
        AbuzarBus.ttsSilentAfterMs = SystemClock.elapsedRealtime() + 2000L;
        int off = 0;
        while (off < pcm.length && track == t && gen == playbackGen) {
            int len = Math.min(2400, pcm.length - off);
            byte[] loud = boostPcmLoudness(pcm, off, len, 1.85f);
            AbuzarBus.publishVoiceLevel(loud, 0, loud.length);
            AbuzarBus.ttsSilentAfterMs = SystemClock.elapsedRealtime() + 1200L;
            t.write(loud, 0, loud.length);
            off += len;
        }
        AbuzarBus.ttsSpeaking = false;
        AbuzarBus.ttsSilentAfterMs = SystemClock.elapsedRealtime() + 900L;
        AbuzarBus.clearVoiceLevel();
    }

    private void closeTrackIfCurrent(AudioTrack t) {
        if (t == null) return;
        try { t.stop(); } catch (Exception ignored) {}
        try { t.release(); } catch (Exception ignored) {}
        if (track == t) track = null;
    }

    private void playPcm24k(byte[] pcm, long gen) {
        AudioTrack t = openPcm24kTrack();
        writePcmChunked(t, pcm, gen);
        closeTrackIfCurrent(t);
    }

    private void speakOffline(String text) {
        if (AbuzarBus.silentModeActive || !localReady || localTts == null) return;
        ZoyaAudioRouter.applyMode(ctx, vault.isEarbudsCallMode());
        localTts.setAudioAttributes(ZoyaAudioRouter.buildPlaybackAttributes(vault.isEarbudsCallMode()));
        localTts.setSpeechRate(Math.max(0.95f, vault.voiceSpeed()));
        android.os.Bundle params = new android.os.Bundle();
        params.putString(TextToSpeech.Engine.KEY_PARAM_STREAM,
            String.valueOf(vault.isEarbudsCallMode() ? AudioManager.STREAM_VOICE_CALL : AudioManager.STREAM_MUSIC));
        params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f);
        localTts.speak(text, TextToSpeech.QUEUE_FLUSH, params, "abuzar_tts");
    }

    private static String stripTags(String text) {
        return text.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
    }

    void previewElevenLabsVoice(String voiceId, String voiceName) {
        if (voiceId == null || voiceId.isBlank()) return;
        String vid = voiceId.trim();
        String vname = (voiceName == null || voiceName.isBlank()) ? vid : voiceName.trim();
        String speakerName = vault.activeSpeakerName();
        boolean isMalePrev = "George".equalsIgnoreCase(vname) || "Daniel".equalsIgnoreCase(vname) || "Brian".equalsIgnoreCase(vname) || "Chris".equalsIgnoreCase(vname) || "Liam".equalsIgnoreCase(vname);
        String line = isMalePrev
            ? ("Good day " + speakerName + "... Main " + vname + " hoon. Aapka tactical AI voice system bilkul ready hai.")
            : ("Suniye " + speakerName + "... main " + vname + " hoon... aapki Zoya. Bataiye... aaj main aapka dil kaise khush karoon?");
        long gen = ++playbackGen;
        stopTrack();
        stopMediaPlayer();
        try { if (localTts != null) localTts.stop(); } catch (Exception ignored) {}
        AbuzarBus.voicePreviewPlaying = true;
        AbuzarBus.voicePreviewStatus = "⏳ Loading " + vname + " from ElevenLabs…";
        AbuzarBus.update(AbuzarBus.OrbState.SPEAK, "Previewing " + vname + " (ElevenLabs)…");
        exec.execute(() -> {
            if (gen != playbackGen) return;
            if (vault.elevenLabsKey().isBlank()) {
                AbuzarBus.voicePreviewStatus = "⚠️ Pehle Settings mein ElevenLabs API Key save karein";
                AbuzarBus.voicePreviewPlaying = false;
                AbuzarBus.update(AbuzarBus.OrbState.IDLE, "Ready");
                return;
            }
            ZoyaElevenLabsEngine.SynthResult er = ZoyaElevenLabsEngine.synthesizeToMp3(ctx, vault, line, vid, true);
            if (er.ok() && er.mp3File() != null && gen == playbackGen) {
                AbuzarBus.voicePreviewStatus = "🔊 Playing " + vname + " (ElevenLabs HD)…";
                AbuzarBus.notifyListeners();
                playMp3File(er.mp3File(), true, false, gen);
                if (gen == playbackGen) {
                    AbuzarBus.voicePreviewPlaying = false;
                    AbuzarBus.voicePreviewStatus = "✅ Played & Cached: " + vname + " (ElevenLabs HD)";
                    AbuzarBus.update(AbuzarBus.OrbState.IDLE, "Ready");
                }
            } else if (gen == playbackGen) {
                AbuzarBus.voicePreviewPlaying = false;
                if (er.httpCode() == 401 || er.httpCode() == 403) {
                    AbuzarBus.voicePreviewStatus = "⚠️ ElevenLabs API Key invalid/limit (" + er.httpCode() + ")";
                } else if (er.httpCode() == 429) {
                    AbuzarBus.voicePreviewStatus = "⏳ ElevenLabs rate limit (429) — 10 sec baad try karein";
                } else {
                    AbuzarBus.voicePreviewStatus = "⚠️ ElevenLabs error: " + er.error();
                }
                AbuzarBus.update(AbuzarBus.OrbState.IDLE, "Ready");
            }
        });
    }

    private boolean playMp3File(File file, boolean forceLoudSpeaker, boolean deleteAfter, long gen) {
        if (file == null || !file.isFile()) return false;
        stopTrack();
        stopMediaPlayer();
        boolean useEarbuds = !forceLoudSpeaker && vault.isEarbudsCallMode();
        ZoyaAudioRouter.applyMode(ctx, useEarbuds);
        CountDownLatch done = new CountDownLatch(1);
        MediaPlayer mp = new MediaPlayer();
        mpPlayer = mp;
        AbuzarBus.ttsSpeaking = true;
        AbuzarBus.ttsSilentAfterMs = SystemClock.elapsedRealtime() + 15000L;
        try {
            mp.setAudioAttributes(ZoyaAudioRouter.buildPlaybackAttributes(useEarbuds));
            mp.setDataSource(file.getAbsolutePath());
            mp.setOnCompletionListener(m -> done.countDown());
            mp.setOnErrorListener((m, w, e) -> { done.countDown(); return true; });
            mp.prepare();
            if (gen != playbackGen || mpPlayer != mp) {
                stopMediaPlayer();
                return false;
            }
            int durMs = Math.max(1500, mp.getDuration());
            AbuzarBus.ttsSilentAfterMs = SystemClock.elapsedRealtime() + durMs + 900L;
            mp.start();

            long endWait = SystemClock.elapsedRealtime() + durMs + 2500L;
            int step = 0;
            while (done.getCount() > 0 && gen == playbackGen && mpPlayer == mp && SystemClock.elapsedRealtime() < endWait) {
                float lvl = 0.34f + 0.36f * (float) Math.abs(Math.sin(step * 0.55));
                AbuzarBus.voiceLevel = lvl;
                AbuzarBus.ttsSilentAfterMs = SystemClock.elapsedRealtime() + 1200L;
                step++;
                try { done.await(65L, TimeUnit.MILLISECONDS); } catch (InterruptedException ie) { break; }
            }
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            stopMediaPlayer();
            AbuzarBus.ttsSpeaking = false;
            AbuzarBus.ttsSilentAfterMs = SystemClock.elapsedRealtime() + 900L;
            AbuzarBus.clearVoiceLevel();
            if (deleteAfter) {
                try { file.delete(); } catch (Exception ignored) {}
            }
        }
    }

    private void stopMediaPlayer() {
        MediaPlayer mp = mpPlayer;
        mpPlayer = null;
        if (mp != null) {
            try { if (mp.isPlaying()) mp.stop(); } catch (Exception ignored) {}
            try { mp.reset(); } catch (Exception ignored) {}
            try { mp.release(); } catch (Exception ignored) {}
        }
    }

    private void stopTrack() {
        AudioTrack t = track;
        track = null;
        if (t != null) {
            try { t.pause(); t.flush(); t.stop(); t.release(); } catch (Exception ignored) {}
        }
    }

    void stop() {
        ZoyaInstantBeats.stopNow();
        playbackGen++;
        pendingGreetDone = null;
        AbuzarBus.ttsSpeaking = false;
        AbuzarBus.ttsSilentAfterMs = 0L;
        AbuzarBus.voicePreviewPlaying = false;
        AbuzarBus.clearVoiceLevel();
        stopTrack();
        stopMediaPlayer();
        try { if (localTts != null) localTts.stop(); } catch (Exception ignored) {}
    }

    void shutdown() {
        stop();
        try { if (localTts != null) localTts.shutdown(); } catch (Exception ignored) {}
        exec.shutdownNow();
    }
}
