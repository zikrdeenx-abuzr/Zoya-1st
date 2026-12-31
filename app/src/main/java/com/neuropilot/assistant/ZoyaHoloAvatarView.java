package com.neuropilot.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SurfaceTexture;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Build;
import android.os.SystemClock;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.util.Locale;

/**
 * v16.7 Native GPU & Hardware Video Hologram Stage.
 * - Zoya: 120Hz Native AGSL GPU Living Hair Shader
 * - JARVIS: Seamless Hardware-Decoded Friendly Hologram Video (jarvis_friendly.mp4)
 *           with soft obsidian vignette, gyro parallax, voice-reactive equalizer & 3D fallback/modes
 * - ULTRON: 120Hz Native AGSL GPU Crimson Plasma Core
 */
final class ZoyaHoloAvatarView extends FrameLayout implements SensorEventListener, TextureView.SurfaceTextureListener {
    static final String PREFS_HOLO = "zoya_holo_prefs";
    static final String KEY_HAIR_AMP = "hair_strength_v2";
    static final String KEY_HAIR_SPD = "hair_spd_v2";
    static final String KEY_SHOW_EARTH = "show_earth";
    static final String JARVIS_VIDEO_ASSET = "jarvis_friendly.mp4";

    static final int JARVIS_STAGE_VIDEO = 0;
    static final int JARVIS_STAGE_BUST = 1;
    static final int JARVIS_STAGE_BRAIN = 2;
    static final int JARVIS_STAGE_ORB = 3;

    private final ZoyaHologramRenderer fallbackRenderer;
    private final ZoyaAgslCoreRenderer agslRenderer;
    private final ZoyaJarvisHolo3DEngine jarvisHolo3d;
    private final TextureView jarvisVideoView;
    private final NativeStageView stageView;
    private final SharedPreferences holoPrefs;
    private final SensorManager sensorManager;
    private final Sensor tiltSensor;
    private final Matrix videoMatrix = new Matrix();

    private MediaPlayer jarvisPlayer;
    private Surface jarvisSurface;
    private boolean videoSurfaceReady = false;
    private boolean videoPrepared = false;
    private boolean videoFirstFrameRendered = false;
    private boolean videoFailed = false;
    private int videoW = 540;
    private int videoH = 960;
    private int jarvisStageMode = JARVIS_STAGE_VIDEO;
    private float lastPlaybackSpeed = 1.0f;
    private long lastSpeedAdjustMs = 0L;

    private final long startedMs = SystemClock.elapsedRealtime();
    private long lastFrameMs = SystemClock.elapsedRealtime();
    private float timeAccSec = 0f;

    private AbuzarBus.OrbState state = AbuzarBus.OrbState.IDLE;
    private int avatarTheme = -1;
    private long pulseUntil = 0L;
    private int previewIndex = 0;

    private float hairAmp = 1.0f;
    private float hairSpeed = 1.0f;
    private boolean showEarth = false;
    private boolean silentMode = false;
    private boolean hostActive = true;
    private boolean sensorRegistered = false;

    private float lowSmoothed = 0f;
    private float midSmoothed = 0f;
    private float highSmoothed = 0f;
    private float tiltX = 0f;
    private float tiltY = 0f;
    private float targetTiltX = 0f;
    private float targetTiltY = 0f;

    ZoyaHoloAvatarView(Context c) {
        super(c);
        setBackgroundColor(0xFF04070D);
        holoPrefs = c.getSharedPreferences(PREFS_HOLO, Context.MODE_PRIVATE);
        readSavedParams();

        sensorManager = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        Sensor grav = sensorManager == null ? null : sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY);
        tiltSensor = grav != null ? grav : (sensorManager == null ? null : sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER));

        setContentDescription("NeuroPilot Zoya / JARVIS / ULTRON Hologram Stage");

        final float radius = 18f * getResources().getDisplayMetrics().density;
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        setClipToOutline(true);

        jarvisVideoView = new TextureView(c);
        jarvisVideoView.setOpaque(false);
        jarvisVideoView.setSurfaceTextureListener(this);
        jarvisVideoView.setVisibility(GONE);
        addView(jarvisVideoView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        stageView = new NativeStageView(c);
        stageView.setLayerType(LAYER_TYPE_HARDWARE, null);
        addView(stageView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        fallbackRenderer = new ZoyaHologramRenderer(c);
        jarvisHolo3d = new ZoyaJarvisHolo3DEngine();
        agslRenderer = ZoyaAgslCoreRenderer.isSupported()
            ? new ZoyaAgslCoreRenderer(c, () -> {
                updateTiltSensorState();
                invalidateStage();
            })
            : null;
        ZoyaHologramRenderer.ensureLoadedAsync(c, this::invalidateStage);
        syncJarvisVideoState();
    }

    private void readSavedParams() {
        if (holoPrefs == null) return;
        hairAmp = Math.max(0.0f, Math.min(2.0f, holoPrefs.getFloat(KEY_HAIR_AMP, 1.0f)));
        hairSpeed = Math.max(0.0f, Math.min(3.0f, holoPrefs.getFloat(KEY_HAIR_SPD, 1.0f)));
        showEarth = false;
    }

    float getHairAmp() { return hairAmp; }
    float getHairSpeed() { return hairSpeed; }
    boolean isShowEarth() { return showEarth; }

    void applyHairParams(float amp, float spd, boolean earth) {
        hairAmp = Math.max(0.0f, Math.min(2.0f, amp));
        hairSpeed = Math.max(0.0f, Math.min(3.0f, spd));
        showEarth = false;
        if (holoPrefs != null) {
            holoPrefs.edit()
                .putFloat(KEY_HAIR_AMP, hairAmp)
                .putFloat(KEY_HAIR_SPD, hairSpeed)
                .putBoolean(KEY_SHOW_EARTH, false)
                .apply();
        }
        invalidateStage();
    }

    void reloadSavedHairParams() {
        readSavedParams();
        invalidateStage();
    }

    private int activeTheme() {
        return avatarTheme >= 0 ? avatarTheme : ZoyaHologramRenderer.theme(getContext());
    }

    private boolean wantsJarvisVideo() {
        return false; // recorded video lip-sync nahin kar sakti; ZoyaRoboFace live draw karta hai
    }

    private boolean isGpuAcceleratedTheme() {
        int th = activeTheme();
        if (AbuzarBus.coolModeActive) return false;
        if (th == ZoyaHologramRenderer.THEME_JARVIS) return true;
        if (agslRenderer == null) return false;
        if (th == ZoyaHologramRenderer.THEME_ZOYA) return agslRenderer.isHairReady();
        if (th == ZoyaHologramRenderer.THEME_ULTRON) return agslRenderer.isCoreReady();
        return false;
    }

    void setJarvisHoloMode(int mode) {
        jarvisStageMode = Math.max(JARVIS_STAGE_VIDEO, Math.min(JARVIS_STAGE_ORB, mode));
        if (jarvisHolo3d != null && jarvisStageMode > JARVIS_STAGE_VIDEO) {
            jarvisHolo3d.setOverrideMode(jarvisStageMode);
        }
        syncJarvisVideoState();
        if (stageView != null) stageView.invalidate();
    }

    void cycleJarvisHoloMode() {
        jarvisStageMode = (jarvisStageMode + 1) % 4;
        if (jarvisHolo3d != null && jarvisStageMode > JARVIS_STAGE_VIDEO) {
            jarvisHolo3d.setOverrideMode(jarvisStageMode);
        }
        syncJarvisVideoState();
        triggerPulse();
        String label = switch (jarvisStageMode) {
            case JARVIS_STAGE_VIDEO -> "Friendly Video Hologram ★";
            case JARVIS_STAGE_BUST -> "3D Cyber-Sentinel Bust";
            case JARVIS_STAGE_BRAIN -> "3D Quantum Synaptic Brain";
            default -> "3D Geodesic Lattice Orb";
        };
        Toast.makeText(getContext(), "JARVIS: " + label, Toast.LENGTH_SHORT).show();
        if (stageView != null) stageView.invalidate();
    }

    private void syncJarvisVideoState() {
        if (jarvisVideoView == null) return;
        boolean want = wantsJarvisVideo();
        int targetVis = want ? VISIBLE : GONE;
        if (jarvisVideoView.getVisibility() != targetVis) {
            jarvisVideoView.setVisibility(targetVis);
        }
        if (!want) {
            pauseJarvisVideo();
            return;
        }
        boolean shouldPlay = hostActive && isShown() && hasWindowFocus() && !AbuzarBus.coolModeActive;
        if (videoSurfaceReady) {
            if (jarvisPlayer == null) {
                prepareJarvisPlayer(jarvisVideoView.getSurfaceTexture());
            } else if (videoPrepared) {
                try {
                    if (shouldPlay && !jarvisPlayer.isPlaying()) {
                        jarvisPlayer.start();
                    } else if (!shouldPlay && jarvisPlayer.isPlaying()) {
                        jarvisPlayer.pause();
                    }
                } catch (Throwable ignored) {}
            }
        }
    }

    private void prepareJarvisPlayer(SurfaceTexture st) {
        if (st == null || videoFailed || jarvisPlayer != null) return;
        try {
            releaseJarvisPlayer();
            Surface s = new Surface(st);
            MediaPlayer mp = new MediaPlayer();
            AssetFileDescriptor afd = getContext().getAssets().openFd(JARVIS_VIDEO_ASSET);
            try {
                mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            } finally {
                try { afd.close(); } catch (Throwable ignored) {}
            }
            mp.setSurface(s);
            mp.setLooping(true);
            mp.setVolume(0f, 0f);
            mp.setOnVideoSizeChangedListener((player, vw, vh) -> {
                if (vw > 0 && vh > 0) {
                    videoW = vw;
                    videoH = vh;
                    applyVideoTransform(0f, 0f, 1.0f);
                }
            });
            mp.setOnInfoListener((player, what, extra) -> {
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                    videoFirstFrameRendered = true;
                    invalidateStage();
                }
                return false;
            });
            mp.setOnErrorListener((player, what, extra) -> {
                videoFailed = true;
                videoPrepared = false;
                videoFirstFrameRendered = false;
                releaseJarvisPlayer();
                post(() -> {
                    if (jarvisVideoView != null) jarvisVideoView.setVisibility(GONE);
                    invalidateStage();
                });
                return true;
            });
            mp.setOnPreparedListener(player -> {
                if (player != jarvisPlayer) return;
                videoPrepared = true;
                int vw = player.getVideoWidth();
                int vh = player.getVideoHeight();
                if (vw > 0 && vh > 0) {
                    videoW = vw;
                    videoH = vh;
                }
                applyVideoTransform(0f, 0f, 1.0f);
                if (wantsJarvisVideo() && hostActive && isShown() && hasWindowFocus() && !AbuzarBus.coolModeActive) {
                    try { player.start(); } catch (Throwable ignored) {}
                }
                invalidateStage();
            });
            jarvisSurface = s;
            jarvisPlayer = mp;
            mp.prepareAsync();
        } catch (Throwable t) {
            videoFailed = true;
            releaseJarvisPlayer();
            if (jarvisVideoView != null) jarvisVideoView.setVisibility(GONE);
        }
    }

    private void pauseJarvisVideo() {
        try {
            if (jarvisPlayer != null && videoPrepared && jarvisPlayer.isPlaying()) {
                jarvisPlayer.pause();
            }
        } catch (Throwable ignored) {}
    }

    private void releaseJarvisPlayer() {
        videoPrepared = false;
        videoFirstFrameRendered = false;
        MediaPlayer mp = jarvisPlayer;
        jarvisPlayer = null;
        if (mp != null) {
            try { mp.setOnPreparedListener(null); } catch (Throwable ignored) {}
            try { mp.setOnErrorListener(null); } catch (Throwable ignored) {}
            try { mp.setOnInfoListener(null); } catch (Throwable ignored) {}
            try { mp.setSurface(null); } catch (Throwable ignored) {}
            try { mp.stop(); } catch (Throwable ignored) {}
            try { mp.release(); } catch (Throwable ignored) {}
        }
        Surface s = jarvisSurface;
        jarvisSurface = null;
        if (s != null) {
            try { s.release(); } catch (Throwable ignored) {}
        }
    }

    private void applyVideoTransform(float tx, float ty, float zoomBoost) {
        if (jarvisVideoView == null) return;
        float viewW = jarvisVideoView.getWidth();
        float viewH = jarvisVideoView.getHeight();
        if (viewW <= 0f || viewH <= 0f || videoW <= 0 || videoH <= 0) return;

        // Center-crop scaling so 540x960 portrait video fills the hero stage cleanly without distortion
        float scaleX = viewW / (float) videoW;
        float scaleY = viewH / (float) videoH;
        float baseScale = Math.max(scaleX, scaleY) * 1.04f * zoomBoost;
        float sx = (videoW * baseScale) / viewW;
        float sy = (videoH * baseScale) / viewH;

        videoMatrix.reset();
        videoMatrix.setScale(sx, sy, viewW * 0.5f, viewH * 0.44f);
        // Subtle gyro parallax translation
        videoMatrix.postTranslate(tx * viewW * 0.025f, ty * viewH * 0.020f);
        jarvisVideoView.setTransform(videoMatrix);
    }

    private void updateVideoPlaybackSpeed(boolean speaking, boolean thinking) {
        if (Build.VERSION.SDK_INT < 23 || jarvisPlayer == null || !videoPrepared) return;
        long now = SystemClock.elapsedRealtime();
        if (now - lastSpeedAdjustMs < 350L) return;
        float targetSpeed = silentMode ? 0.65f : (speaking ? 1.16f : (thinking ? 1.12f : 1.0f));
        if (Math.abs(targetSpeed - lastPlaybackSpeed) < 0.05f) return;
        lastSpeedAdjustMs = now;
        try {
            if (jarvisPlayer.isPlaying()) {
                PlaybackParams params = jarvisPlayer.getPlaybackParams();
                params.setSpeed(targetSpeed);
                jarvisPlayer.setPlaybackParams(params);
                lastPlaybackSpeed = targetSpeed;
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
        videoSurfaceReady = true;
        applyVideoTransform(0f, 0f, 1.0f);
        if (wantsJarvisVideo()) {
            prepareJarvisPlayer(surface);
        }
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
        applyVideoTransform(tiltX, tiltY, 1.0f);
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
        videoSurfaceReady = false;
        releaseJarvisPlayer();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture surface) {
        if (!videoFirstFrameRendered) {
            videoFirstFrameRendered = true;
            invalidateStage();
        }
    }

    private boolean isCurrentlySpeaking() {
        return !silentMode && (state == AbuzarBus.OrbState.SPEAK || AbuzarBus.ttsSpeaking);
    }

    private void invalidateStage() {
        if (stageView != null) {
            post(() -> {
                if (stageView != null) stageView.invalidate();
            });
        }
    }

    private void updateTiltSensorState() {
        boolean wantSensor = hostActive && isShown() && hasWindowFocus() && isGpuAcceleratedTheme();
        if (wantSensor && !sensorRegistered && sensorManager != null && tiltSensor != null) {
            try {
                sensorManager.registerListener(this, tiltSensor, SensorManager.SENSOR_DELAY_UI);
                sensorRegistered = true;
            } catch (Throwable ignored) {}
        } else if (!wantSensor && sensorRegistered && sensorManager != null) {
            try { sensorManager.unregisterListener(this); } catch (Throwable ignored) {}
            sensorRegistered = false;
            targetTiltX = 0f;
            targetTiltY = 0f;
        }
    }

    void onHostResume() {
        hostActive = true;
        readSavedParams();
        lastFrameMs = SystemClock.elapsedRealtime();
        updateTiltSensorState();
        syncJarvisVideoState();
        if (stageView != null) stageView.invalidate();
    }

    void onHostPause() {
        hostActive = false;
        updateTiltSensorState();
        pauseJarvisVideo();
    }

    void triggerEmotionPreview(String actionKey, String toastLabel) {
        if (activeTheme() != ZoyaHologramRenderer.THEME_ZOYA) setPersona("zoya");
        AbuzarBus.triggerEmotionClip(actionKey, AbuzarBus.durationForAction(actionKey));
        triggerPulse();
        if (toastLabel != null && !toastLabel.isEmpty()) {
            Toast.makeText(getContext(), toastLabel, Toast.LENGTH_SHORT).show();
        }
        if (stageView != null) stageView.invalidate();
    }

    void previewNextEmotion() {
        if (activeTheme() == ZoyaHologramRenderer.THEME_JARVIS) {
            cycleJarvisHoloMode();
            return;
        }
        String[][] demos = {
            {"chin_smile", "Cyan-Silver Flowing Hair Aura"},
            {"wave_hello", "Neural Pulse Surge"},
            {"thinking", "Quantum Core Glow"}
        };
        String[] pick = demos[previewIndex % demos.length];
        previewIndex++;
        triggerEmotionPreview(pick[0], pick[1]);
    }

    void setTheme(String themeOrPersona) {
        if (themeOrPersona != null && !themeOrPersona.isBlank()) {
            String low = themeOrPersona.trim().toLowerCase(Locale.ROOT);
            if (low.contains("ultron") || low.contains("crimson")) {
                avatarTheme = ZoyaHologramRenderer.THEME_ULTRON;
            } else if (low.contains("jarvis") || low.contains("cyan")) {
                avatarTheme = ZoyaHologramRenderer.THEME_JARVIS;
            } else {
                avatarTheme = ZoyaHologramRenderer.THEME_ZOYA;
            }
        }
        updateTiltSensorState();
        syncJarvisVideoState();
        if (stageView != null) stageView.invalidate();
    }

    void setPersona(String personaId) {
        avatarTheme = ZoyaHologramRenderer.themeForPersona(personaId, getContext());
        updateTiltSensorState();
        syncJarvisVideoState();
        if (stageView != null) stageView.invalidate();
    }

    void setSilentMode(boolean silent) {
        if (silentMode != silent) {
            silentMode = silent;
            if (stageView != null) stageView.invalidate();
        }
    }

    void setOrbState(AbuzarBus.OrbState s) {
        state = s == null ? AbuzarBus.OrbState.IDLE : s;
        updateTiltSensorState();
        if (stageView != null) stageView.invalidate();
    }

    void triggerPulse() {
        pulseUntil = SystemClock.elapsedRealtime() + 550L;
        if (stageView != null) stageView.invalidate();
    }

    void destroyWebView() {
        onHostPause();
        releaseJarvisPlayer();
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) onHostResume();
        else onHostPause();
    }

    @Override
    protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (visibility == VISIBLE) onHostResume();
        else onHostPause();
    }

    @Override
    protected void onDetachedFromWindow() {
        onHostPause();
        releaseJarvisPlayer();
        super.onDetachedFromWindow();
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event == null || event.values == null || event.values.length < 2) return;
        float nx = Math.max(-1f, Math.min(1f, event.values[0] / 9.81f));
        float ny = Math.max(-1f, Math.min(1f, (event.values[1] - 4.5f) / 9.81f));
        targetTiltX = -nx * 0.85f;
        targetTiltY = ny * 0.45f;
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    private final class NativeStageView extends View {
        private final Paint vigPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private RadialGradient cachedVig;
        private RadialGradient cachedVideoVig;
        private int vigW = -1;
        private int vigH = -1;

        NativeStageView(Context c) {
            super(c);
        }

        private void ensureVignettes(int w, int h) {
            if (cachedVig != null && vigW == w && vigH == h) return;
            vigW = w;
            vigH = h;
            cachedVig = new RadialGradient(
                w * 0.5f, h * 0.46f, Math.max(w, h) * 0.62f,
                new int[]{0x0004070D, 0x0004070D, 0xD804070D},
                new float[]{0f, 0.72f, 1f},
                Shader.TileMode.CLAMP
            );
            cachedVideoVig = new RadialGradient(
                w * 0.5f, h * 0.45f, Math.max(w, h) * 0.60f,
                new int[]{0x0004070D, 0x1804070D, 0xF204070D},
                new float[]{0f, 0.62f, 1f},
                Shader.TileMode.CLAMP
            );
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            long now = SystemClock.elapsedRealtime();
            float dt = Math.min(0.06f, Math.max(0f, (now - lastFrameMs) / 1000f));
            lastFrameMs = now;
            timeAccSec += dt * hairSpeed;

            boolean speak = isCurrentlySpeaking();
            boolean freshAi = AbuzarBus.voiceLevelTs > 0L && (now - AbuzarBus.voiceLevelTs) < 220L;
            boolean freshUser = AbuzarBus.userVoiceLevelTs > 0L && (now - AbuzarBus.userVoiceLevelTs) < 260L;
            boolean pulseGlow = now < pulseUntil;

            float rawMid = speak
                ? (freshAi ? Math.max(0.32f, AbuzarBus.voiceMid) : (0.45f + 0.35f * Math.abs((float) Math.sin((now - startedMs) * 0.015))))
                : (freshUser ? AbuzarBus.userVoiceLevel : (pulseGlow ? 0.42f : 0f));
            float rawLow = (freshAi || freshUser) ? AbuzarBus.voiceLow : (rawMid * 0.85f);
            float rawHigh = (freshAi || freshUser) ? AbuzarBus.voiceHigh : (rawMid * 0.65f);

            lowSmoothed += (rawLow - lowSmoothed) * (rawLow > lowSmoothed ? 0.42f : 0.16f);
            midSmoothed += (rawMid - midSmoothed) * (rawMid > midSmoothed ? 0.45f : 0.18f);
            highSmoothed += (rawHigh - highSmoothed) * (rawHigh > highSmoothed ? 0.48f : 0.20f);
            if (lowSmoothed < 0.004f) lowSmoothed = 0f;
            if (midSmoothed < 0.004f) midSmoothed = 0f;
            if (highSmoothed < 0.004f) highSmoothed = 0f;

            tiltX += (targetTiltX - tiltX) * 0.12f;
            tiltY += (targetTiltY - tiltY) * 0.12f;

            int th = activeTheme();
            boolean drewCustom = false;

            if (th == ZoyaHologramRenderer.THEME_JARVIS) {
                int stateOrd = speak ? 3 : (state == AbuzarBus.OrbState.THINK ? 2 : (state == AbuzarBus.OrbState.LISTEN ? 1 : 0));
                if (wantsJarvisVideo() && videoFirstFrameRendered) {
                    // Seamless transparent HUD overlay on top of hardware-decoded Jarvis_Friendly_preview.mp4
                    applyVideoTransform(tiltX, tiltY, 1.0f + midSmoothed * 0.032f + (pulseGlow ? 0.025f : 0f));
                    updateVideoPlaybackSpeed(speak, stateOrd == 2);
                    ensureVignettes(w, h);
                    vigPaint.setShader(cachedVideoVig);
                    c.drawRect(0f, 0f, w, h, vigPaint);
                    if (silentMode) {
                        haloPaint.setColor(0x36F43F5E);
                        c.drawRect(0f, 0f, w, h, haloPaint);
                    }
                    if (jarvisHolo3d != null) {
                        int cPrim = silentMode ? 0xFFFF3355 : 0xFF00F5FF;
                        int cAcc = silentMode ? 0xFFFF8FA3 : 0xFFFFD166;
                        float minDim = Math.min(w, h);
                        jarvisHolo3d.drawLiveEqualizerStrip(
                            c, w * 0.5f, h * 0.89f,
                            Math.min(w * 0.72f, minDim * 0.78f), minDim * 0.075f,
                            timeAccSec, lowSmoothed, midSmoothed, highSmoothed,
                            stateOrd, silentMode, cPrim, cAcc
                        );
                    }
                    drewCustom = true;
                } else if (jarvisStageMode == JARVIS_STAGE_VIDEO) {
                    ZoyaRoboFace.draw(c, w, h, ZoyaRoboFace.liveLevel(speak), ZoyaRoboFace.speakingNow() ? 3 : stateOrd, silentMode);
                    drewCustom = true;
                } else if (jarvisHolo3d != null) {
                    try {
                        jarvisHolo3d.render(
                            c, w, h, timeAccSec,
                            lowSmoothed, midSmoothed, highSmoothed,
                            stateOrd, silentMode, tiltX, tiltY, pulseGlow, false
                        );
                        drewCustom = true;
                    } catch (Throwable ignored) {}
                }
            } else if (!AbuzarBus.coolModeActive && agslRenderer != null && c.isHardwareAccelerated()) {
                if (th == ZoyaHologramRenderer.THEME_ZOYA && agslRenderer.isHairReady()) {
                    drewCustom = agslRenderer.drawZoyaHair(
                        c, w, h, timeAccSec, Math.max(1.20f, hairAmp),
                        lowSmoothed, midSmoothed, highSmoothed, silentMode,
                        tiltX, tiltY, 1.22f, 0.39f
                    );
                    if (drewCustom) {
                        ensureVignettes(w, h);
                        vigPaint.setShader(cachedVig);
                        c.drawRect(0f, 0f, w, h, vigPaint);
                    }
                } else if (th == ZoyaHologramRenderer.THEME_ULTRON && agslRenderer.isCoreReady()) {
                    int stateOrd = speak ? 3 : (state == AbuzarBus.OrbState.THINK ? 2 : (state == AbuzarBus.OrbState.LISTEN ? 1 : 0));
                    drewCustom = agslRenderer.drawNeuralCore(
                        c, w, h, timeAccSec,
                        true,
                        lowSmoothed, midSmoothed, highSmoothed,
                        stateOrd, silentMode, tiltX, tiltY
                    );
                }
            }

            if (!drewCustom && fallbackRenderer != null) {
                try {
                    float uLvl = freshUser ? AbuzarBus.userVoiceLevel : 0f;
                    fallbackRenderer.render(
                        c, th, (now - startedMs) / 1000f, speak, rawMid, false, w, h,
                        AbuzarBus.zoyaMoodLabel, pulseGlow && !speak ? AbuzarBus.OrbState.LISTEN : state, uLvl
                    );
                } catch (Throwable ignored) {}
            }

            // Subtle transparent square HUD frame connecting the 4 neon electric traces
            {
                float d = getResources().getDisplayMetrics().density;
                float pad = 1.5f * d;
                float rad = 10f * d;
                android.graphics.Paint sqGlow = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                sqGlow.setStyle(android.graphics.Paint.Style.STROKE);
                sqGlow.setStrokeWidth(3.0f * d);
                sqGlow.setColor(0x2E38BDF8);
                c.drawRoundRect(pad, pad, w - pad, h - pad, rad, rad, sqGlow);

                android.graphics.Paint sqLine = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                sqLine.setStyle(android.graphics.Paint.Style.STROKE);
                sqLine.setStrokeWidth(1.15f * d);
                sqLine.setColor(0x7000E5FF);
                c.drawRoundRect(pad, pad, w - pad, h - pad, rad, rad, sqLine);
            }

            if (hostActive && isShown() && hasWindowFocus()) {
                if (AbuzarBus.coolModeActive) {
                    postInvalidateDelayed(90L);
                } else if (drewCustom) {
                    postInvalidateOnAnimation();
                } else if (speak || pulseGlow || state == AbuzarBus.OrbState.LISTEN || state == AbuzarBus.OrbState.THINK) {
                    postInvalidateDelayed(20L);
                } else {
                    postInvalidateDelayed(33L);
                }
            }
        }
    }
}
