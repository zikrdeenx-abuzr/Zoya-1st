package com.neuropilot.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.wallpaper.WallpaperService;
import android.speech.tts.TextToSpeech;
import android.view.SurfaceHolder;
import java.util.Calendar;
import java.util.Locale;

/** v16.7 Hardware-Accelerated Live Wallpaper (Zoya AGSL · JARVIS Friendly Video · ULTRON Plasma). */
public final class ZoyaWallpaperService extends WallpaperService {
    private static final String PREFS = "zoya_wallpaper_v13";

    static void showSetup(Activity a) {
        SharedPreferences p = a.getSharedPreferences(PREFS, MODE_PRIVATE);
        String[] names = {
            "Zoya — Native GPU Living Hair Hologram ★",
            "Friday — Glowing Blue 3D Hologram",
            "Monday — Cosmic Violet Circuit Hologram",
            "JARVIS — Friendly Hologram Video Loop ★",
            "ULTRON — Crimson Plasma GPU Overdrive Core"
        };
        int current = Math.max(0, Math.min(4, p.getInt("theme", 0)));
        final int[] theme = {current};
        new AlertDialog.Builder(a)
            .setTitle("🌌 Cinematic 3D Hologram Wallpaper")
            .setSingleChoiceItems(names, current, (d, i) -> theme[0] = i)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Next", (d, w) -> {
                final boolean[] greeting = {p.getBoolean("greeting", false)};
                new AlertDialog.Builder(a)
                    .setTitle("Optional Home-Screen Greeting")
                    .setMultiChoiceItems(
                        new String[]{"Speak a warm greeting after unlock when wallpaper is visible"},
                        greeting, (x, i, b) -> greeting[i] = b)
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Preview & Set", (x, y) -> {
                        p.edit().putInt("theme", theme[0]).putBoolean("greeting", greeting[0]).apply();
                        Intent intent = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
                        intent.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, new ComponentName(a, ZoyaWallpaperService.class));
                        try { a.startActivity(intent); }
                        catch (Exception e) { android.widget.Toast.makeText(a, "Open system wallpaper settings to select Zoya.", android.widget.Toast.LENGTH_LONG).show(); }
                    }).show();
            }).show();
    }

    @Override public Engine onCreateEngine() { return new LivingEngine(); }

    private final class LivingEngine extends Engine implements SensorEventListener {
        private final Handler main = new Handler(Looper.getMainLooper());
        private final SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        private final SharedPreferences holoPrefs = getSharedPreferences(ZoyaHoloAvatarView.PREFS_HOLO, MODE_PRIVATE);
        private final Runnable frameTask = this::draw;
        private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private ZoyaHologramRenderer fallbackRenderer;
        private ZoyaAgslCoreRenderer agslRenderer;
        private ZoyaJarvisHolo3DEngine jarvisHolo3d;
        private SensorManager sensorManager;
        private Sensor tiltSensor;
        private boolean sensorActive = false;

        private MediaPlayer jarvisMp;
        private boolean jarvisMpPrepared = false;
        private boolean jarvisMpFailed = false;

        private long animationStartMs, lastFrameMs, greetingStartMs;
        private float timeAccSec = 0f, hairAmp = 1.0f, hairSpeed = 1.0f;
        private float lowSmoothed = 0f, midSmoothed = 0f, highSmoothed = 0f;
        private float tiltX = 0f, tiltY = 0f, targetTiltX = 0f, targetTiltY = 0f, xOffsetNorm = 0.5f;
        private boolean hardwareCanvasFailed = false;

        private TextToSpeech tts;
        private boolean ttsReady, visible, destroyed, surfaceReady, pendingGreeting;
        private long lastGreetingMs = -60000L;

        @Override
        public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            fallbackRenderer = new ZoyaHologramRenderer(ZoyaWallpaperService.this);
            jarvisHolo3d = new ZoyaJarvisHolo3DEngine();
            agslRenderer = ZoyaAgslCoreRenderer.isSupported()
                ? new ZoyaAgslCoreRenderer(ZoyaWallpaperService.this, () -> main.post(frameTask))
                : null;
            ZoyaHologramRenderer.ensureLoadedAsync(ZoyaWallpaperService.this, () -> main.post(frameTask));

            sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
            Sensor grav = sensorManager == null ? null : sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY);
            tiltSensor = grav != null ? grav : (sensorManager == null ? null : sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER));

            labelPaint.setTextAlign(Paint.Align.CENTER);
            animationStartMs = SystemClock.elapsedRealtime();
            lastFrameMs = animationStartMs;
            refreshHairPrefs();
        }

        private void refreshHairPrefs() {
            hairAmp = Math.max(0.2f, Math.min(2.0f, holoPrefs.getFloat(ZoyaHoloAvatarView.KEY_HAIR_AMP, 1.0f)));
            hairSpeed = Math.max(0.2f, Math.min(3.0f, holoPrefs.getFloat(ZoyaHoloAvatarView.KEY_HAIR_SPD, 1.0f)));
        }

        private void setTiltSensorEnabled(boolean enable) {
            if (enable && !sensorActive && sensorManager != null && tiltSensor != null) {
                try { sensorManager.registerListener(this, tiltSensor, SensorManager.SENSOR_DELAY_UI); sensorActive = true; } catch (Throwable ignored) {}
            } else if (!enable && sensorActive && sensorManager != null) {
                try { sensorManager.unregisterListener(this); } catch (Throwable ignored) {}
                sensorActive = false; targetTiltX = 0f; targetTiltY = 0f;
            }
        }

        private void startOrResumeJarvisVideo() {
            if (destroyed || !surfaceReady || jarvisMpFailed) return;
            SurfaceHolder holder = getSurfaceHolder();
            if (holder == null || holder.getSurface() == null || !holder.getSurface().isValid()) return;
            if (jarvisMp != null) {
                try {
                    if (jarvisMpPrepared && !jarvisMp.isPlaying()) jarvisMp.start();
                } catch (Throwable ignored) {}
                return;
            }
            try {
                MediaPlayer mp = new MediaPlayer();
                AssetFileDescriptor afd = getAssets().openFd(ZoyaHoloAvatarView.JARVIS_VIDEO_ASSET);
                try {
                    mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
                } finally {
                    try { afd.close(); } catch (Throwable ignored) {}
                }
                mp.setSurface(holder.getSurface());
                mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
                mp.setLooping(true);
                mp.setVolume(0f, 0f);
                mp.setOnErrorListener((player, what, extra) -> {
                    jarvisMpFailed = true;
                    releaseJarvisVideo();
                    if (visible && surfaceReady && !destroyed) main.post(frameTask);
                    return true;
                });
                mp.setOnPreparedListener(player -> {
                    if (player != jarvisMp) return;
                    jarvisMpPrepared = true;
                    if (visible && surfaceReady && !destroyed) {
                        try { player.start(); } catch (Throwable ignored) {}
                    }
                });
                jarvisMp = mp;
                mp.prepareAsync();
            } catch (Throwable t) {
                jarvisMpFailed = true;
                releaseJarvisVideo();
                if (visible && surfaceReady && !destroyed) main.post(frameTask);
            }
        }

        private void pauseJarvisVideo() {
            try {
                if (jarvisMp != null && jarvisMpPrepared && jarvisMp.isPlaying()) jarvisMp.pause();
            } catch (Throwable ignored) {}
        }

        private void releaseJarvisVideo() {
            jarvisMpPrepared = false;
            MediaPlayer mp = jarvisMp;
            jarvisMp = null;
            if (mp != null) {
                try { mp.setOnPreparedListener(null); } catch (Throwable ignored) {}
                try { mp.setOnErrorListener(null); } catch (Throwable ignored) {}
                try { mp.setSurface(null); } catch (Throwable ignored) {}
                try { mp.stop(); } catch (Throwable ignored) {}
                try { mp.release(); } catch (Throwable ignored) {}
            }
        }

        @Override public void onOffsetsChanged(float xOffset, float yOffset, float xOffsetStep, float yOffsetStep, int xPixelOffset, int yPixelOffset) { xOffsetNorm = xOffset; }
        @Override public void onSensorChanged(SensorEvent event) {
            if (event == null || event.values == null || event.values.length < 2) return;
            float nx = Math.max(-1f, Math.min(1f, event.values[0] / 9.81f));
            float ny = Math.max(-1f, Math.min(1f, (event.values[1] - 4.5f) / 9.81f));
            targetTiltX = -nx * 0.95f; targetTiltY = ny * 0.50f;
        }
        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

        private void initVoice() {
            if (tts != null || destroyed) return;
            tts = new TextToSpeech(ZoyaWallpaperService.this, status -> main.post(() -> {
                if (destroyed || tts == null) return;
                ttsReady = status == TextToSpeech.SUCCESS;
                if (ttsReady) {
                    int r = tts.setLanguage(new Locale("en", "IN"));
                    ttsReady = (r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED);
                    if (ttsReady) tts.setSpeechRate(0.94f);
                    else pendingGreeting = false;
                } else pendingGreeting = false;
            }));
        }

        private boolean unlocked() {
            KeyguardManager k = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            return k != null && !k.isDeviceLocked() && !k.isKeyguardLocked();
        }

        private String greeting() {
            int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            return h < 12 ? "Good morning" : (h < 17 ? "Good afternoon" : "Good evening");
        }

        private void maybeGreet() {
            if (isPreview() || !visible || !pendingGreeting || !unlocked() || !prefs.getBoolean("greeting", false)) return;
            if (SystemClock.elapsedRealtime() - lastGreetingMs < 60000L) { pendingGreeting = false; return; }
            if (AbuzarBus.liveActive || AbuzarBus.isTtsBusy()) return;
            initVoice();
            if (!ttsReady || tts == null) return;
            pendingGreeting = false;
            lastGreetingMs = SystemClock.elapsedRealtime();
            greetingStartMs = SystemClock.elapsedRealtime();
            tts.speak(greeting() + ", Boss. How are you feeling today?", TextToSpeech.QUEUE_FLUSH, null, "zoya_greeting");
        }

        @Override
        public void onVisibilityChanged(boolean v) {
            visible = v;
            main.removeCallbacks(frameTask);
            if (v) {
                refreshHairPrefs();
                lastFrameMs = SystemClock.elapsedRealtime();
                pendingGreeting = true;
                int th = ZoyaHologramRenderer.theme(ZoyaWallpaperService.this);
                if (th == ZoyaHologramRenderer.THEME_JARVIS && !jarvisMpFailed) {
                    setTiltSensorEnabled(false);
                    startOrResumeJarvisVideo();
                    maybeGreet();
                } else {
                    releaseJarvisVideo();
                    setTiltSensorEnabled(th == ZoyaHologramRenderer.THEME_ZOYA || th == ZoyaHologramRenderer.THEME_JARVIS || th == ZoyaHologramRenderer.THEME_ULTRON);
                    draw();
                }
            } else {
                pendingGreeting = false;
                setTiltSensorEnabled(false);
                pauseJarvisVideo();
                if (tts != null) tts.stop();
            }
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder h, int f, int w, int height) {
            super.onSurfaceChanged(h, f, w, height);
            surfaceReady = true;
            if (visible) {
                int th = ZoyaHologramRenderer.theme(ZoyaWallpaperService.this);
                if (th == ZoyaHologramRenderer.THEME_JARVIS && !jarvisMpFailed) {
                    startOrResumeJarvisVideo();
                } else {
                    draw();
                }
            }
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder h) {
            surfaceReady = false;
            main.removeCallbacks(frameTask);
            setTiltSensorEnabled(false);
            releaseJarvisVideo();
            super.onSurfaceDestroyed(h);
        }

        @Override
        public void onDestroy() {
            destroyed = true; visible = false;
            main.removeCallbacks(frameTask);
            setTiltSensorEnabled(false);
            releaseJarvisVideo();
            if (tts != null) { tts.stop(); tts.shutdown(); tts = null; }
            fallbackRenderer = null; agslRenderer = null; jarvisHolo3d = null;
            super.onDestroy();
        }

        private void draw() {
            main.removeCallbacks(frameTask);
            if (!visible || destroyed || !surfaceReady) return;

            int activeTheme = ZoyaHologramRenderer.theme(ZoyaWallpaperService.this);
            if (activeTheme == ZoyaHologramRenderer.THEME_JARVIS && !jarvisMpFailed) {
                startOrResumeJarvisVideo();
                maybeGreet();
                return;
            }
            if (jarvisMp != null) releaseJarvisVideo();

            boolean canAgsl = !hardwareCanvasFailed && agslRenderer != null && (
                (activeTheme == ZoyaHologramRenderer.THEME_ZOYA && agslRenderer.isHairReady()) ||
                (activeTheme == ZoyaHologramRenderer.THEME_ULTRON && agslRenderer.isCoreReady())
            );

            SurfaceHolder holder = getSurfaceHolder();
            Canvas c = null;
            try {
                if (canAgsl) {
                    try { c = holder.lockHardwareCanvas(); }
                    catch (Throwable hwErr) { hardwareCanvasFailed = true; canAgsl = false; }
                }
                if (c == null) { c = holder.lockCanvas(); canAgsl = false; }
                if (c == null) return;

                long now = SystemClock.elapsedRealtime();
                float dt = Math.min(0.06f, Math.max(0f, (now - lastFrameMs) / 1000f));
                lastFrameMs = now;
                timeAccSec += dt * hairSpeed;

                boolean localSpeaking = tts != null && tts.isSpeaking();
                if (localSpeaking && (AbuzarBus.liveActive || AbuzarBus.isTtsBusy() || !unlocked())) { tts.stop(); localSpeaking = false; }
                boolean speaking = !AbuzarBus.silentModeActive && (AbuzarBus.state == AbuzarBus.OrbState.SPEAK || AbuzarBus.ttsSpeaking || localSpeaking);
                boolean fresh = AbuzarBus.voiceLevelTs > 0L && (now - AbuzarBus.voiceLevelTs) < 350L;
                float rawMid = localSpeaking ? (0.28f + 0.42f * Math.abs((float) Math.sin((now - greetingStartMs) * 0.017)))
                    : (fresh ? AbuzarBus.voiceMid : (speaking ? 0.25f + 0.32f * Math.abs((float) Math.sin(timeAccSec * 11f)) : 0f));
                float rawLow = fresh ? AbuzarBus.voiceLow : rawMid * 0.85f;
                float rawHigh = fresh ? AbuzarBus.voiceHigh : rawMid * 0.65f;

                lowSmoothed += ((speaking ? rawLow : 0f) - lowSmoothed) * 0.24f;
                midSmoothed += ((speaking ? rawMid : 0f) - midSmoothed) * 0.24f;
                highSmoothed += ((speaking ? rawHigh : 0f) - highSmoothed) * 0.28f;

                float pageWindX = (xOffsetNorm - 0.5f) * 0.55f;
                tiltX += ((targetTiltX + pageWindX) - tiltX) * 0.10f;
                tiltY += (targetTiltY - tiltY) * 0.10f;

                boolean drewAgsl = false;
                float w = c.getWidth(), h = c.getHeight();
                if (activeTheme == ZoyaHologramRenderer.THEME_JARVIS && jarvisHolo3d != null) {
                    int stOrd = speaking ? 3 : (AbuzarBus.state == AbuzarBus.OrbState.THINK ? 2 : (AbuzarBus.liveActive ? 1 : 0));
                    jarvisHolo3d.render(c, w, h, timeAccSec, lowSmoothed, midSmoothed, highSmoothed, stOrd, AbuzarBus.silentModeActive, tiltX, tiltY, false, true);
                    drewAgsl = true;
                    drawMinimalWallpaperBrand(c, w, h, activeTheme, speaking);
                } else if (canAgsl && agslRenderer != null) {
                    if (activeTheme == ZoyaHologramRenderer.THEME_ZOYA) {
                        drewAgsl = agslRenderer.drawZoyaHair(c, w, h, timeAccSec, hairAmp, lowSmoothed, midSmoothed, highSmoothed, AbuzarBus.silentModeActive, tiltX, tiltY, 0.94f, 0.45f);
                    } else if (activeTheme == ZoyaHologramRenderer.THEME_ULTRON) {
                        int stOrd = speaking ? 3 : (AbuzarBus.state == AbuzarBus.OrbState.THINK ? 2 : (AbuzarBus.liveActive ? 1 : 0));
                        drewAgsl = agslRenderer.drawNeuralCore(c, w, h, timeAccSec, true, lowSmoothed, midSmoothed, highSmoothed, stOrd, AbuzarBus.silentModeActive, tiltX, tiltY);
                    }
                    if (drewAgsl) drawMinimalWallpaperBrand(c, w, h, activeTheme, speaking);
                }
                if (!drewAgsl && fallbackRenderer != null) {
                    fallbackRenderer.render(c, activeTheme, (now - animationStartMs) / 1000f, speaking, rawMid, true);
                }
            } catch (RuntimeException ignored) {
            } finally {
                if (c != null) try { holder.unlockCanvasAndPost(c); } catch (RuntimeException ignored) {}
                maybeGreet();
                if (visible && surfaceReady && !destroyed && !(activeTheme == ZoyaHologramRenderer.THEME_JARVIS && !jarvisMpFailed)) {
                    boolean active = AbuzarBus.state == AbuzarBus.OrbState.SPEAK || AbuzarBus.ttsSpeaking || (tts != null && tts.isSpeaking());
                    main.postDelayed(frameTask, active ? 16L : 24L);
                }
            }
        }

        private void drawMinimalWallpaperBrand(Canvas c, float w, float h, int themeIdx, boolean speaking) {
            float minDim = Math.min(w, h);
            String title = themeIdx == ZoyaHologramRenderer.THEME_ULTRON ? "U.L.T.R.O.N."
                : (themeIdx == ZoyaHologramRenderer.THEME_JARVIS ? "J.A.R.V.I.S." : "ZOYA");
            labelPaint.setColor(themeIdx == ZoyaHologramRenderer.THEME_ULTRON ? 0xFFFF6B8A : 0xDDF8FAFC);
            labelPaint.setTextSize(minDim * 0.056f);
            labelPaint.setLetterSpacing(0.28f);
            c.drawText(title, w * 0.5f, h * 0.78f, labelPaint);
            labelPaint.setLetterSpacing(0.14f);
            labelPaint.setTextSize(minDim * 0.025f);
            labelPaint.setColor(AbuzarBus.silentModeActive ? 0xFFFDA4AF : (speaking ? 0xFF34D399 : (themeIdx == ZoyaHologramRenderer.THEME_ULTRON ? 0xFFFDBA74 : 0xFF7DD3FC)));
            String st = AbuzarBus.silentModeActive ? "SILENT MODE" : (speaking ? "SPEAKING LIVE" : (AbuzarBus.liveActive ? "LISTENING" : "NEURAL GPU CORE ONLINE"));
            c.drawText(st, w * 0.5f, h * 0.815f, labelPaint);
        }
    }
}
