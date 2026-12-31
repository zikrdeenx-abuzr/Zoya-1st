package com.neuropilot.assistant;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.SystemClock;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * v17.1 0ms Instant Filler Beats Engine (ported from EricTechPro/jarvis speaker.mjs + beats/*.pcm).
 * Eliminates awkward 2-3 second silence while AI thinks:
 *   - JARVIS / ULTRON: plays crisp pre-recorded 24kHz PCM micro-beats ("One sec.", "On it.",
 *     "Checking.", "Got it.", "Hold on.") directly from cached RAM at 0ms (0 API credits!).
 *   - Zoya: plays short natural Hindi/Hinglish local cue ("Ji Boss, ek second.", "Dekh rahi hoon.").
 * Automatically stops cleanly via stopNow() the instant the real AI reply starts speaking.
 */
final class ZoyaInstantBeats {
    private static final String PREFS = "zoya_instant_beats_v17";
    private static final String KEY_ENABLED = "beats_enabled";
    private static final int SAMPLE_RATE = 24000;
    private static final int RECENT_LIMIT = 6;

    private static final String[] ZOYA_HINDI_BEATS = {
        "Ji Boss, ek second.",
        "Dekh rahi hoon.",
        "Samajh gayi, check kar rahi hoon.",
        "Bas ek pal Boss."
    };

    private record BeatSlice(String text, int offset, int length) {}

    private static final Object LOAD_LOCK = new Object();
    private static final Object TRACK_LOCK = new Object();
    private static final ExecutorService BEAT_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "zoya-instant-beat");
        t.setDaemon(true);
        return t;
    });
    private static final AtomicLong BEAT_GEN = new AtomicLong(0L);
    private static final Deque<Integer> RECENT = new ArrayDeque<>();
    private static final Random RNG = new Random();

    private static volatile byte[] cachedPcm;
    private static volatile List<BeatSlice> cachedSlices;
    private static volatile boolean loadAttempted = false;
    private static volatile AudioTrack activeTrack;
    private static volatile long lastBeatPlayedMs = 0L;
    private static int zoyaCueIdx = 0;

    private ZoyaInstantBeats() {}

    static boolean isEnabled(Context ctx) {
        if (ctx == null) return true;
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true);
    }

    static void setEnabled(Context ctx, boolean enable) {
        if (ctx == null) return;
        ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enable).apply();
        if (!enable) stopNow();
    }

    static void preloadAsync(Context ctx) {
        if (ctx == null || loadAttempted) return;
        final Context app = ctx.getApplicationContext();
        BEAT_EXEC.execute(() -> ensureLoaded(app));
    }

    private static boolean ensureLoaded(Context app) {
        if (cachedPcm != null && cachedSlices != null && !cachedSlices.isEmpty()) return true;
        synchronized (LOAD_LOCK) {
            if (cachedPcm != null && cachedSlices != null && !cachedSlices.isEmpty()) return true;
            loadAttempted = true;
            try {
                byte[] jsonBytes = readAssetBytes(app, "jarvis_beats.json");
                byte[] pcmBytes = readAssetBytes(app, "jarvis_beats.pcm");
                if (jsonBytes == null || pcmBytes == null || pcmBytes.length < 4000) return false;
                JSONObject root = new JSONObject(new String(jsonBytes, StandardCharsets.UTF_8));
                JSONArray arr = root.optJSONArray("beats");
                if (arr == null || arr.length() == 0) return false;
                List<BeatSlice> list = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject b = arr.optJSONObject(i);
                    if (b == null) continue;
                    int off = b.optInt("offset", 0);
                    int len = b.optInt("length", 0);
                    if (off >= 0 && len > 2000 && off + len <= pcmBytes.length) {
                        list.add(new BeatSlice(b.optString("text", "One sec."), off, len));
                    }
                }
                if (list.isEmpty()) return false;
                cachedPcm = pcmBytes;
                cachedSlices = list;
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }
    }

    static void playIfEnabled(Context ctx, AbuzarVault vault, AbuzarTtsEngine tts, String personaId) {
        if (ctx == null || AbuzarBus.silentModeActive || AbuzarBus.liveActive || AbuzarBus.isTtsBusy()) return;
        if (!isEnabled(ctx)) return;
        long now = SystemClock.elapsedRealtime();
        if (now - lastBeatPlayedMs < 2400L) return;
        lastBeatPlayedMs = now;

        String pid = ZoyaPersonaEngine.normalizeId(personaId);
        if ("jarvis".equals(pid) || "ultron".equals(pid)) {
            playJarvisPcmBeatAsync(ctx.getApplicationContext(), vault);
        } else if (tts != null) {
            String cue = ZOYA_HINDI_BEATS[(zoyaCueIdx++) % ZOYA_HINDI_BEATS.length];
            tts.speakInstantBeatCue(cue);
            ZoyaCreditLedger.recordTtsUsage(ctx, "local_beat", cue.length());
        }
    }

    static void previewJarvisBeat(Context ctx, AbuzarVault vault) {
        if (ctx == null || AbuzarBus.silentModeActive) return;
        lastBeatPlayedMs = 0L;
        playJarvisPcmBeatAsync(ctx.getApplicationContext(), vault);
    }

    private static void playJarvisPcmBeatAsync(Context app, AbuzarVault vault) {
        final long gen = BEAT_GEN.incrementAndGet();
        final boolean earbudsMode = vault != null && vault.isEarbudsCallMode();
        BEAT_EXEC.execute(() -> {
            if (gen != BEAT_GEN.get() || AbuzarBus.silentModeActive) return;
            if (!ensureLoaded(app)) return;
            List<BeatSlice> slices = cachedSlices;
            byte[] pcm = cachedPcm;
            if (slices == null || slices.isEmpty() || pcm == null) return;

            int pickIdx = pickNextIndex(slices.size());
            BeatSlice slice = slices.get(pickIdx);
            ZoyaCreditLedger.recordTtsUsage(app, "local_beat", slice.text().length());
            AbuzarBus.update(AbuzarBus.OrbState.THINK, "⚡ " + slice.text());

            AudioTrack t = null;
            try {
                ZoyaAudioRouter.applyMode(app, earbudsMode);
                int minBuf = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                t = new AudioTrack.Builder()
                    .setAudioAttributes(ZoyaAudioRouter.buildPlaybackAttributes(earbudsMode))
                    .setAudioFormat(new AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build())
                    .setBufferSizeInBytes(Math.max(minBuf, 12000))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    .build();
                try { t.setVolume(AudioTrack.getMaxVolume()); } catch (Throwable ignored) {}
                synchronized (TRACK_LOCK) {
                    if (gen != BEAT_GEN.get()) {
                        try { t.release(); } catch (Throwable ignored) {}
                        return;
                    }
                    stopTrackLocked();
                    activeTrack = t;
                }
                t.play();
                int off = slice.offset();
                int end = slice.offset() + slice.length();
                while (off < end && gen == BEAT_GEN.get() && !AbuzarBus.silentModeActive) {
                    int len = Math.min(2400, end - off);
                    byte[] loud = AbuzarTtsEngine.boostPcmLoudness(pcm, off, len, 1.55f);
                    AbuzarBus.publishVoiceLevel(loud, 0, loud.length);
                    synchronized (TRACK_LOCK) {
                        if (activeTrack != t || gen != BEAT_GEN.get()) break;
                        t.write(loud, 0, loud.length);
                    }
                    off += len;
                }
            } catch (Throwable ignored) {
            } finally {
                synchronized (TRACK_LOCK) {
                    if (activeTrack == t) {
                        stopTrackLocked();
                    }
                }
                if (!AbuzarBus.ttsSpeaking && !AbuzarBus.liveActive) {
                    AbuzarBus.clearVoiceLevel();
                }
            }
        });
    }

    static void stopNow() {
        BEAT_GEN.incrementAndGet();
        synchronized (TRACK_LOCK) {
            stopTrackLocked();
        }
    }

    private static void stopTrackLocked() {
        AudioTrack t = activeTrack;
        activeTrack = null;
        if (t != null) {
            try { t.pause(); } catch (Throwable ignored) {}
            try { t.flush(); } catch (Throwable ignored) {}
            try { t.stop(); } catch (Throwable ignored) {}
            try { t.release(); } catch (Throwable ignored) {}
        }
    }

    private static synchronized int pickNextIndex(int size) {
        if (size <= 1) return 0;
        for (int tries = 0; tries < 10; tries++) {
            int idx = RNG.nextInt(size);
            if (!RECENT.contains(idx)) {
                RECENT.addLast(idx);
                while (RECENT.size() > Math.min(RECENT_LIMIT, size - 1)) RECENT.removeFirst();
                return idx;
            }
        }
        return RNG.nextInt(size);
    }

    private static byte[] readAssetBytes(Context app, String name) {
        try (InputStream in = app.getAssets().open(name);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        } catch (Throwable ignored) {
            return null;
        }
    }
}
