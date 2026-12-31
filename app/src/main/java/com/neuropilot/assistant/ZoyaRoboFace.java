package com.neuropilot.assistant;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.AudioTrack;
import android.os.SystemClock;
import java.util.ArrayDeque;

/** Live robot face: mouth follows the audio that is actually being heard. UI-thread drawing only. */
final class ZoyaRoboFace {
    private static final ArrayDeque<long[]> CUES = new ArrayDeque<>(); // {audible at ms, level x1000}
    private static long written, lastHead, lastCueAt;
    private static float shownLevel, cueLevel, mouth;
    private static long cueSetAt;
    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path PATH = new Path();
    private static final RectF R = new RectF();
    private static final Shader HEAD = new RadialGradient(-30f, -80f, 190f,
        new int[]{0xFFFFFFFF, 0xFFCFD9E8, 0xFF8392AB}, new float[]{0f, 0.65f, 1f}, Shader.TileMode.CLAMP);

    private ZoyaRoboFace() {}

    /** Call just before track.write() with 16-bit mono 24 kHz PCM. */
    static synchronized void cue(AudioTrack track, byte[] pcm) {
        long head = track.getPlaybackHeadPosition() & 0xffffffffL;
        if (head < lastHead || written < head) written = head;
        lastHead = head;
        long delay = Math.min(700L, (written - head) / 24L);
        double sum = 0;
        int n = pcm.length / 2;
        for (int i = 0; i < n; i++) {
            int v = (pcm[2 * i + 1] << 8) | (pcm[2 * i] & 0xFF);
            sum += (double) v * v;
        }
        double rms = n == 0 ? 0 : Math.sqrt(sum / n) / 32768.0;
        long at = SystemClock.elapsedRealtime() + delay;
        CUES.add(new long[]{at, (long) (Math.min(1.0, Math.pow(rms * 6.2, 0.65)) * 1000)});
        lastCueAt = at;
        written += n;
        while (CUES.size() > 200) CUES.poll();
    }

    static synchronized void clear() {
        CUES.clear();
        written = 0;
        lastHead = 0;
        lastCueAt = 0;
        cueSetAt = 0;
    }

    static synchronized boolean speakingNow() {
        return lastCueAt > 0 && SystemClock.elapsedRealtime() - lastCueAt < 150L;
    }

    static float syllable() {
        long t = SystemClock.elapsedRealtime();
        return (float) Math.max(0, Math.sin(t / 85.0) * 0.5 + Math.sin(t / 53.0) * 0.35);
    }

    static synchronized float liveLevel(boolean speaking) {
        long now = SystemClock.elapsedRealtime();
        while (!CUES.isEmpty() && CUES.peek()[0] <= now) {
            cueLevel = CUES.poll()[1] / 1000f;
            cueSetAt = now;
        }
        if (lastCueAt > 0 && now - lastCueAt < 800L) return now - cueSetAt < 120L ? cueLevel : 0f;
        if (AbuzarBus.voiceLevelTs > 0 && now - AbuzarBus.voiceLevelTs < 220L) return AbuzarBus.voiceMid;
        return speaking ? syllable() : 0f;
    }

    /** state: 0 idle, 1 listening, 2 thinking, 3 speaking */
    static void draw(Canvas c, int w, int h, float level, int state, boolean silent) {
        long t = SystemClock.elapsedRealtime();
        float target = (state == 3 && !silent) ? Math.max(0f, Math.min(1f, level)) : 0f;
        shownLevel += (target - shownLevel) * (target > shownLevel ? 0.6f : 0.35f);
        mouth = shownLevel < 0.04f ? 0f : shownLevel;
        int accent = silent ? 0xFF64748B : state == 1 ? 0xFF34D399 : state == 2 ? 0xFFFBBF24 : state == 3 ? 0xFFC084FC : 0xFF38BDF8;

        c.save();
        c.translate(w / 2f, h * 0.415f); // body button ke upar dikhe
        float s = Math.min(w, h) / 375f;
        c.scale(s, s);
        P.setShader(null);
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeWidth(2.5f);
        P.setColor(accent);
        R.set(-140f, -155f, 140f, 125f);
        float spin = (t / (state == 2 ? 8 : 40)) % 360;
        c.drawArc(R, spin, 150f, false, P);
        c.drawArc(R, spin + 190f, 100f, false, P);

        P.setStyle(Paint.Style.FILL);
        P.setShader(HEAD);
        PATH.reset();
        PATH.moveTo(-132f, 160f);
        PATH.cubicTo(-118f, 85f, 118f, 85f, 132f, 160f);
        PATH.close();
        c.drawPath(PATH, P);
        P.setShader(null);
        P.setColor(0xFF1B2A44);
        R.set(-22f, 66f, 22f, 108f);
        c.drawRoundRect(R, 10f, 10f, P);
        P.setColor(accent);
        c.drawCircle(0f, 132f, 8f + mouth * 7f, P);

        c.translate(0f, (float) Math.sin(t / 900.0) * 3f - mouth * 3f);
        if (state == 1) c.rotate(3f, 0f, 40f);
        P.setColor(0xFF8EA3C2);
        R.set(-112f, -55f, -82f, 7f);
        c.drawRoundRect(R, 15f, 15f, P);
        R.set(82f, -55f, 112f, 7f);
        c.drawRoundRect(R, 15f, 15f, P);
        P.setShader(HEAD);
        R.set(-94f, -130f, 94f, 78f);
        c.drawRoundRect(R, 88f, 92f, P);
        P.setShader(null);
        P.setColor(0xFF0A1224);
        R.set(-72f, -80f, 72f, 48f);
        c.drawRoundRect(R, 54f, 54f, P);

        float blink = (silent || t % 3600 < 130) ? 0.12f : 1f;
        float wide = state == 1 ? 1.12f : 1f;
        float lookX = state == 2 ? (float) Math.sin(t / 450.0) * 6f : 0f;
        float lookY = state == 2 ? -6f : 0f;
        for (int side = -1; side <= 1; side += 2) {
            float x = side * 33f;
            P.setStyle(Paint.Style.FILL);
            P.setColor(0xFF67E8F9);
            R.set(x - 17f * wide, -25f - 20f * blink * wide, x + 17f * wide, -25f + 20f * blink * wide);
            c.drawOval(R, P);
            if (blink > 0.5f) {
                P.setColor(0xFF062033);
                c.drawCircle(x + lookX, -25f + lookY, 8f, P);
            }
            P.setStyle(Paint.Style.STROKE);
            P.setStrokeWidth(4f);
            P.setStrokeCap(Paint.Cap.ROUND);
            P.setColor(0xFF67E8F9);
            float by = -53f - mouth * 7f - (state == 1 ? 4f : 0f) - (state == 2 && side > 0 ? 6f : 0f);
            PATH.reset();
            PATH.moveTo(x - 16f, by);
            PATH.quadTo(x, by - 9f, x + 16f, by);
            c.drawPath(PATH, P);
        }

        float o = mouth * 32f;
        PATH.reset();
        if (state == 2) {
            PATH.moveTo(-20f, 20f);
            PATH.quadTo(0f, 16f, 20f, 20f);
        } else if (o < 2f) {
            PATH.moveTo(-28f, 13f);
            PATH.quadTo(0f, 33f, 28f, 13f);
        } else {
            float half = 28f - o * 0.3f;
            PATH.moveTo(-half, 16f);
            PATH.quadTo(0f, 16f - o * 0.25f, half, 16f);
            PATH.quadTo(0f, 23f + o, -half, 16f);
            PATH.close();
            P.setStyle(Paint.Style.FILL);
            P.setColor(0xFF0E7490);
            c.drawPath(PATH, P);
            P.setStyle(Paint.Style.STROKE);
            P.setColor(0xFF67E8F9);
        }
        c.drawPath(PATH, P);
        c.restore();
    }
}
