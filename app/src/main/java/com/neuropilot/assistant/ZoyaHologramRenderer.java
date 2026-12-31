package com.neuropilot.assistant;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import java.io.InputStream;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

final class ZoyaHologramRenderer {
    static final int THEME_ZOYA = 0;
    static final int THEME_FRIDAY = 1;
    static final int THEME_MONDAY = 2;
    static final int THEME_JARVIS = 3;
    static final int THEME_ULTRON = 4;

    private static final String[] ASSET_FILES = {
        "zoya_hq_front.jpg",
        "holo_friday.jpg",
        "holo_monday.jpg",
        "holo_jarvis.jpg",
        "holo_ultron.jpg"
    };
    private static final String[] WALL_FILES = {
        "zoya_hq_front.jpg",
        "holo_friday_wall.jpg",
        "holo_monday.jpg",
        "holo_jarvis.jpg",
        "holo_ultron.jpg"
    };
    private static final int[] ACCENT = {
        0xFF2DD4BF,
        0xFF38E8FF,
        0xFFC084FC,
        0xFF00F5FF,
        0xFFFF4D4D
    };
    private static final int[] ACCENT_ALT = {
        0xFFA78BFA,
        0xFF60A5FA,
        0xFFF472B6,
        0xFFFACC15,
        0xFFFFA500
    };
    private static final int[] BG_CORE = {
        0xFF07232E,
        0xFF051A34,
        0xFF1C0E3A,
        0xFF041C2E,
        0xFF2B0A0E
    };
    private static final String[] NAMES = {"ZOYA", "FRIDAY", "MONDAY", "JARVIS", "ULTRON"};

    private static volatile Bitmap[] sharedBitmaps;
    private static volatile Bitmap[] sharedWallBitmaps;
    private static volatile Bitmap zoyaBlinkBmp;
    private static volatile Bitmap zoyaTalk1Bmp;
    private static volatile Bitmap zoyaTalk2Bmp;
    private static volatile Bitmap fridayHairWave1Bmp;
    private static volatile Bitmap fridayHairWave2Bmp;
    private static final AtomicBoolean loadingStarted = new AtomicBoolean(false);
    private static final ExecutorService loaderExec = Executors.newSingleThreadExecutor();

    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint blendPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint beamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint screenGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Camera cam3d = new Camera();
    private final Matrix mat3d = new Matrix();
    private final Matrix shaderMat = new Matrix();
    private final RectF ringRect = new RectF();
    private final ColorMatrix voiceCm = new ColorMatrix();

    private RadialGradient cachedBg;
    private RadialGradient cachedVignette;
    private RadialGradient cachedAccentGlow;
    private LinearGradient cachedScanBeam;
    private RadialGradient cachedJarvisHalo;
    private RadialGradient cachedJarvisCore;
    private ColorMatrixColorFilter cachedColorFilter;
    private float cachedBright = -1f;
    private int cachedFilterTheme = -1;
    private float cachedW = -1f;
    private float cachedH = -1f;
    private int cachedTheme = -1;
    private float voiceSmoothed = 0f;
    private float mouthSmoothed = 0f;
    private float commandActivitySmoothed = 0f;

    ZoyaHologramRenderer(Context ctx) {
        screenGlowPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        ensureLoadedAsync(ctx, null);
    }

    private static Bitmap decodeAsset(Context app, String name, BitmapFactory.Options opts) {
        try (InputStream in = app.getAssets().open(name)) {
            return BitmapFactory.decodeStream(in, null, opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static void ensureLoadedAsync(Context ctx, Runnable onReady) {
        if (sharedBitmaps != null && sharedWallBitmaps != null) {
            if (onReady != null) onReady.run();
            return;
        }
        final Context app = ctx.getApplicationContext();
        if (loadingStarted.compareAndSet(false, true)) {
            loaderExec.execute(() -> {
                try {
                    Bitmap[] loaded = new Bitmap[ASSET_FILES.length];
                    Bitmap[] walls = new Bitmap[WALL_FILES.length];
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
                    for (int i = 0; i < ASSET_FILES.length; i++) {
                        loaded[i] = decodeAsset(app, ASSET_FILES[i], opts);
                        if (WALL_FILES[i].equals(ASSET_FILES[i])) {
                            walls[i] = loaded[i];
                        } else {
                            Bitmap wb = decodeAsset(app, WALL_FILES[i], opts);
                            walls[i] = wb != null ? wb : loaded[i];
                        }
                    }
                    // v16.4: removed duplicate 164KB portrait decodes (saves ~12MB bitmap RAM)
                    zoyaBlinkBmp = loaded[THEME_ZOYA];
                    zoyaTalk1Bmp = loaded[THEME_ZOYA];
                    zoyaTalk2Bmp = loaded[THEME_ZOYA];
                    fridayHairWave1Bmp = decodeAsset(app, "friday_hair_wave1.jpg", opts);
                    fridayHairWave2Bmp = decodeAsset(app, "friday_hair_wave2.jpg", opts);
                    sharedBitmaps = loaded;
                    sharedWallBitmaps = walls;
                } catch (Throwable t) {
                    loadingStarted.set(false);
                }
                if (onReady != null) onReady.run();
            });
        } else if (onReady != null) {
            loaderExec.execute(onReady);
        }
    }

    static int theme(Context c) {
        return Math.max(0, Math.min(4, c.getSharedPreferences("zoya_wallpaper_v13", Context.MODE_PRIVATE).getInt("theme", 0)));
    }

    static int themeForPersona(String personaId, Context c) {
        if (personaId == null || personaId.isBlank()) return theme(c);
        String p = personaId.trim().toLowerCase(Locale.ROOT);
        if (p.contains("ultron")) return THEME_ULTRON;
        if (p.contains("jarvis")) return THEME_JARVIS;
        if (p.contains("friday")) return THEME_FRIDAY;
        if (p.contains("monday")) return THEME_MONDAY;
        return THEME_ZOYA;
    }

    static float safeLevel(float level) {
        return Float.isFinite(level) ? Math.max(0f, Math.min(1f, level)) : 0f;
    }

    void render(Canvas c, int themeIdx, float t, boolean speaking, float level, boolean labels) {
        render(c, themeIdx, t, speaking, level, labels, c.getWidth(), c.getHeight(), AbuzarBus.zoyaMoodLabel, AbuzarBus.state, 0f);
    }

    void render(Canvas c, int themeIdx, float t, boolean speaking, float level, boolean labels, float w, float h) {
        render(c, themeIdx, t, speaking, level, labels, w, h, AbuzarBus.zoyaMoodLabel, AbuzarBus.state, 0f);
    }

    void render(Canvas c, int themeIdx, float t, boolean speaking, float level, boolean labels, float w, float h, String moodLabel, AbuzarBus.OrbState orbState) {
        render(c, themeIdx, t, speaking, level, labels, w, h, moodLabel, orbState, 0f);
    }

    void render(Canvas c, int themeIdx, float t, boolean speaking, float level, boolean labels, float w, float h, String moodLabel, AbuzarBus.OrbState orbState, float userVoiceLevel) {
        if (w <= 0f || h <= 0f) return;
        int idx = Math.max(0, Math.min(4, themeIdx));
        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float minDim = Math.min(w, h);
        int accent = ACCENT[idx];
        int accentAlt = ACCENT_ALT[idx];

        boolean isListen = orbState == AbuzarBus.OrbState.LISTEN;
        boolean isThink = orbState == AbuzarBus.OrbState.THINK;
        float uVoice = isListen ? safeLevel(userVoiceLevel) : 0f;

        float rawAudio = speaking ? safeLevel(level) : 0f;
        float attack = rawAudio > voiceSmoothed ? 0.55f : 0.34f;
        voiceSmoothed += (rawAudio - voiceSmoothed) * attack;
        if (voiceSmoothed < 0.015f) voiceSmoothed = 0f;

        float targetCmdActive = speaking
            ? Math.max(0.45f, voiceSmoothed)
            : (isThink ? 0.65f : (uVoice > 0.05f ? Math.min(1f, 0.35f + uVoice * 0.85f) : 0f));
        commandActivitySmoothed += (targetCmdActive - commandActivitySmoothed) * (targetCmdActive > commandActivitySmoothed ? 0.35f : 0.16f);
        if (commandActivitySmoothed < 0.01f) commandActivitySmoothed = 0f;

        float targetMouth = (speaking && rawAudio > 0.045f)
            ? Math.min(1f, (rawAudio - 0.04f) * 1.45f)
            : 0f;
        float mRate = targetMouth > mouthSmoothed ? 0.62f : 0.42f;
        mouthSmoothed += (targetMouth - mouthSmoothed) * mRate;
        if (mouthSmoothed < 0.02f) mouthSmoothed = 0f;

        if (cachedBg == null || cachedW != w || cachedH != h || cachedTheme != idx) {
            cachedW = w;
            cachedH = h;
            cachedTheme = idx;
            cachedBg = new RadialGradient(cx, cy, Math.max(w, h) * 0.72f, BG_CORE[idx], 0xFF02060F, Shader.TileMode.CLAMP);
            cachedVignette = new RadialGradient(
                cx, cy * 0.94f, Math.max(w, h) * 0.60f,
                new int[]{0x00000000, 0x00000000, 0xC402060F},
                new float[]{0f, 0.72f, 1f},
                Shader.TileMode.CLAMP
            );
            cachedAccentGlow = new RadialGradient(
                cx, cy, Math.max(1f, minDim * 0.52f),
                Color.argb(120, Color.red(accent), Color.green(accent), Color.blue(accent)),
                0x00000000, Shader.TileMode.CLAMP
            );
            float scanBand = Math.max(7f, h * 0.055f);
            cachedScanBeam = new LinearGradient(
                0f, -scanBand, 0f, scanBand,
                new int[]{0x00000000, Color.argb(72, Color.red(accentAlt), Color.green(accentAlt), Color.blue(accentAlt)), 0x00000000},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP
            );
            float baseSphereR = Math.max(10f, minDim * 0.31f);
            cachedJarvisHalo = new RadialGradient(
                0f, 0f, baseSphereR * 1.65f,
                new int[]{0xD8FF5E8A, 0x926A1845, 0x44200B2A, 0x00000000},
                new float[]{0f, 0.34f, 0.68f, 1f}, Shader.TileMode.CLAMP
            );
            cachedJarvisCore = new RadialGradient(
                0f, 0f, baseSphereR * 0.36f,
                new int[]{0xFFFFFBEB, 0xD8FDE68A, 0x55FB7185, 0x00000000},
                new float[]{0f, 0.35f, 0.72f, 1f}, Shader.TileMode.CLAMP
            );
        }
        bgPaint.setShader(cachedBg);
        c.drawRect(0f, 0f, w, h, bgPaint);

        if (idx == THEME_JARVIS) {
            renderNeonSphericalJarvis(c, w, h, cx, cy, minDim, t, speaking, voiceSmoothed, uVoice, isListen, isThink, labels);
            return;
        }

        fxPaint.setStyle(Paint.Style.STROKE);
        float ringBaseR = minDim * (labels ? 0.44f : 0.48f);
        for (int i = 0; i < 2; i++) {
            fxPaint.setColor(i == 0 ? accent : accentAlt);
            fxPaint.setAlpha(commandActivitySmoothed > 0.05f ? (int) (80 + commandActivitySmoothed * 140) : 45);
            fxPaint.setStrokeWidth(Math.max(1.2f, minDim * (0.007f - i * 0.002f)));
            float rr = ringBaseR * (0.94f + i * 0.06f) + commandActivitySmoothed * minDim * 0.018f;
            float spin = (commandActivitySmoothed > 0.03f ? t * (16f + commandActivitySmoothed * 28f) : 0f) * (i == 0 ? 1f : -1f) + i * 95f;
            ringRect.set(cx - rr, cy - rr, cx + rr, cy + rr);
            c.drawArc(ringRect, spin, 230f, false, fxPaint);
        }

        boolean useLiveFace = (idx == THEME_ZOYA);
        Bitmap[] srcPool = (labels && !useLiveFace) ? sharedWallBitmaps : sharedBitmaps;
        if (srcPool == null) srcPool = sharedBitmaps;
        Bitmap bmp = (srcPool != null && idx < srcPool.length) ? srcPool[idx] : null;

        if (bmp != null && !bmp.isRecycled()) {
            float yawDeg = 0f;
            float pitchDeg = 0f;
            float rollDeg = 0f;
            if (idx == THEME_ZOYA) {
                yawDeg = 0f;
                pitchDeg = 0f;
                rollDeg = 0f;
            } else if (idx == THEME_FRIDAY) {
                yawDeg = 0f;
                pitchDeg = 0f;
                rollDeg = 0f;
            } else {
                yawDeg = (float) Math.sin(t * 0.65f) * (3.0f + commandActivitySmoothed * 4.5f);
                pitchDeg = (float) Math.sin(t * 1.1f) * (1.5f + commandActivitySmoothed * 2.5f);
            }

            float breathe = (idx == THEME_ZOYA)
                ? 1.0f
                : (1.0f + 0.010f * (float) Math.sin(t * 1.6f) + commandActivitySmoothed * 0.018f);

            float sx = w / Math.max(1f, (float) bmp.getWidth());
            float sy = h / Math.max(1f, (float) bmp.getHeight());
            float baseScale;
            if (labels) {
                baseScale = Math.min(w * 0.94f / Math.max(1, bmp.getWidth()), h * 0.78f / Math.max(1, bmp.getHeight())) * breathe;
            } else {
                baseScale = Math.max(sx, sy) * 1.03f * breathe;
            }
            float floatY = (idx == THEME_ZOYA) ? 0f : (float) Math.sin(t * 1.3f) * (minDim * 0.006f);

            cam3d.save();
            cam3d.setLocation(0f, 0f, -16f);
            cam3d.rotateX(pitchDeg);
            cam3d.rotateY(yawDeg);
            cam3d.rotateZ(rollDeg);
            cam3d.getMatrix(mat3d);
            cam3d.restore();

            mat3d.preTranslate(-bmp.getWidth() * (idx == THEME_ZOYA ? 0.57f : 0.5f), -bmp.getHeight() * (idx == THEME_ZOYA ? 0.28f : 0.46f));
            mat3d.postScale(baseScale, baseScale);
            mat3d.postTranslate(cx, cy * 0.94f + floatY);

            float bright = 1.0f + commandActivitySmoothed * 0.14f;
            if (cachedColorFilter == null || cachedFilterTheme != idx || Math.abs(bright - cachedBright) >= 0.01f) {
                cachedBright = bright;
                cachedFilterTheme = idx;
                voiceCm.setScale(
                    bright * (idx == THEME_ULTRON ? 1.06f : 1.0f),
                    bright,
                    bright * (idx == THEME_FRIDAY ? 1.03f : 1.0f),
                    1.0f
                );
                cachedColorFilter = new ColorMatrixColorFilter(voiceCm);
            }
            ColorMatrixColorFilter cf = cachedColorFilter;
            bmpPaint.setColorFilter(cf);
            if (idx == THEME_ZOYA && !AbuzarBus.coolModeActive) {
                drawZoyaHairOnlyMesh(c, bmp, mat3d, t, commandActivitySmoothed);
            } else {
                c.drawBitmap(bmp, mat3d, bmpPaint);
            }

            if (idx == THEME_FRIDAY && fridayHairWave1Bmp != null && fridayHairWave2Bmp != null) {
                float hairWave = (float) Math.sin(t * 1.85f);
                blendPaint.setColorFilter(cf);
                if (hairWave >= 0f) {
                    blendPaint.setAlpha(Math.min(255, (int) (hairWave * 240f)));
                    c.drawBitmap(fridayHairWave1Bmp, mat3d, blendPaint);
                } else {
                    blendPaint.setAlpha(Math.min(255, (int) (-hairWave * 240f)));
                    c.drawBitmap(fridayHairWave2Bmp, mat3d, blendPaint);
                }
                blendPaint.setAlpha(255);
                blendPaint.setColorFilter(null);
            }

            if (false && useLiveFace) {
                if (mouthSmoothed > 0.04f && zoyaTalk1Bmp != null && !zoyaTalk1Bmp.isRecycled()) {
                    blendPaint.setColorFilter(cf);
                    if (mouthSmoothed <= 0.48f || zoyaTalk2Bmp == null || zoyaTalk2Bmp.isRecycled()) {
                        blendPaint.setAlpha(Math.min(255, (int) ((mouthSmoothed / 0.48f) * 255f)));
                        c.drawBitmap(zoyaTalk1Bmp, mat3d, blendPaint);
                    } else {
                        blendPaint.setAlpha(255);
                        c.drawBitmap(zoyaTalk1Bmp, mat3d, blendPaint);
                        float t2 = Math.min(1f, (mouthSmoothed - 0.48f) / 0.52f);
                        blendPaint.setAlpha(Math.min(255, (int) (t2 * 255f)));
                        c.drawBitmap(zoyaTalk2Bmp, mat3d, blendPaint);
                    }
                    blendPaint.setAlpha(255);
                    blendPaint.setColorFilter(null);
                } else if (zoyaBlinkBmp != null && !zoyaBlinkBmp.isRecycled()) {
                    float blinkCycle = t % 4.4f;
                    if (blinkCycle > 4.14f && blinkCycle < 4.32f) {
                        float bProg = 1f - Math.abs(blinkCycle - 4.23f) / 0.09f;
                        blendPaint.setColorFilter(cf);
                        blendPaint.setAlpha(Math.max(0, Math.min(255, (int) (bProg * 255f))));
                        c.drawBitmap(zoyaBlinkBmp, mat3d, blendPaint);
                        blendPaint.setAlpha(255);
                        blendPaint.setColorFilter(null);
                    }
                }
            }
            bmpPaint.setColorFilter(null);
        }

        bgPaint.setShader(cachedVignette);
        c.drawRect(0f, 0f, w, h, bgPaint);

        // Rotating Earth graphic removed per user preference

        if (commandActivitySmoothed > 0.04f && cachedAccentGlow != null) {
            float glowR = minDim * (0.44f + commandActivitySmoothed * 0.14f);
            screenGlowPaint.setShader(cachedAccentGlow);
            screenGlowPaint.setAlpha(Math.min(220, (int) (45 + commandActivitySmoothed * 170)));
            c.drawCircle(cx, cy, glowR, screenGlowPaint);
            screenGlowPaint.setAlpha(255);
            screenGlowPaint.setShader(null);
        }

        float scanProg = (t * 0.28f) % 1.5f;
        if (scanProg < 1.0f && cachedScanBeam != null) {
            float sy = scanProg * h;
            float band = Math.max(7f, h * 0.055f);
            shaderMat.setTranslate(0f, sy);
            cachedScanBeam.setLocalMatrix(shaderMat);
            beamPaint.setShader(cachedScanBeam);
            beamPaint.setAlpha(commandActivitySmoothed > 0.2f ? 225 : 120);
            c.drawRect(0f, sy - band, w, sy + band, beamPaint);
            beamPaint.setAlpha(255);
            beamPaint.setShader(null);
        }

        fxPaint.setStyle(Paint.Style.STROKE);
        fxPaint.setColor(accentAlt);
        fxPaint.setAlpha(13);
        fxPaint.setStrokeWidth(1f);
        float stepY = Math.max(5f, h / 46f);
        for (float y = 0f; y < h; y += stepY) {
            c.drawLine(0f, y, w, y, fxPaint);
        }



        if (commandActivitySmoothed > 0.05f || labels) {
            fxPaint.setStyle(Paint.Style.STROKE);
            fxPaint.setStrokeCap(Paint.Cap.ROUND);
            int bars = labels ? 27 : 19;
            float barStep = (w * (labels ? 0.58f : 0.62f)) / Math.max(1, bars - 1);
            float startX = cx - barStep * (bars - 1) * 0.5f;
            float baseY = h * (labels ? 0.945f : 0.92f);
            fxPaint.setStrokeWidth(Math.max(2f, minDim * (labels ? 0.008f : 0.013f)));
            for (int i = 0; i < bars; i++) {
                float dist = 1f - Math.abs(i - (bars - 1) * 0.5f) / ((bars - 1) * 0.55f);
                float amp = minDim * (0.005f + commandActivitySmoothed * (labels ? 0.045f : 0.056f) * dist * Math.abs((float) Math.sin(t * 12f + i * 0.72f)));
                fxPaint.setColor(i % 2 == 0 ? accent : accentAlt);
                fxPaint.setAlpha(commandActivitySmoothed > 0.1f ? 235 : 120);
                float bx = startX + i * barStep;
                c.drawLine(bx, baseY - amp, bx, baseY + amp, fxPaint);
            }
        }

        if (labels) {
            fxPaint.setStyle(Paint.Style.FILL);
            fxPaint.setAlpha(240);
            fxPaint.setColor(accent);
            fxPaint.setTextAlign(Paint.Align.CENTER);
            fxPaint.setTextSize(minDim * 0.068f);
            c.drawText(NAMES[idx], cx, h * 0.095f, fxPaint);
            fxPaint.setTextSize(minDim * 0.032f);
            fxPaint.setColor(accentAlt);
            String stTxt = speaking ? "SPEAKING LIVE" : (isListen ? "LISTENING..." : (isThink ? "PROCESSING..." : "3D HOLOGRAM ONLINE"));
            c.drawText(stTxt, cx, h * 0.895f, fxPaint);
        }
    }

    private void renderNeonSphericalJarvis(
        Canvas c, float w, float h, float cx, float cy, float minDim,
        float t, boolean speaking, float voiceSmoothed, float uVoice,
        boolean isListen, boolean isThink, boolean labels
    ) {
        float act = Math.max(voiceSmoothed, isListen ? Math.max(0.22f, uVoice) : (isThink ? 0.45f : 0f));
        float floatY = (float) Math.sin(t * 1.25f) * (minDim * 0.012f);
        float scy = cy + floatY;
        float sphereR = minDim * (0.31f + act * 0.035f);

        screenGlowPaint.setShader(new RadialGradient(
            cx, scy, sphereR * 1.65f,
            new int[]{0xD8FF5E8A, 0x926A1845, 0x44200B2A, 0x00000000},
            new float[]{0f, 0.34f, 0.68f, 1f},
            Shader.TileMode.CLAMP
        ));
        c.drawCircle(cx, scy, sphereR * 1.65f, screenGlowPaint);
        screenGlowPaint.setShader(null);

        fxPaint.setStyle(Paint.Style.STROKE);
        float outerR = sphereR * 1.18f;
        fxPaint.setColor(0xFF22D3EE);
        fxPaint.setAlpha(155);
        fxPaint.setStrokeWidth(Math.max(1.2f, minDim * 0.0055f));
        ringRect.set(cx - outerR, scy - outerR, cx + outerR, scy + outerR);
        c.drawArc(ringRect, t * 14f, 130f, false, fxPaint);

        fxPaint.setColor(0xFFF59E0B);
        fxPaint.setAlpha(140);
        c.drawArc(ringRect, t * 14f + 165f, 115f, false, fxPaint);

        float outerR2 = sphereR * 1.32f;
        fxPaint.setColor(0xFFFB7185);
        fxPaint.setAlpha(110);
        fxPaint.setStrokeWidth(Math.max(1.0f, minDim * 0.0042f));
        ringRect.set(cx - outerR2, scy - outerR2, cx + outerR2, scy + outerR2);
        c.drawArc(ringRect, -t * 10f + 40f, 160f, false, fxPaint);

        fxPaint.setColor(0xFF34D399);
        fxPaint.setAlpha(115);
        c.drawArc(ringRect, -t * 10f + 220f, 110f, false, fxPaint);

        int[] orbitCols = {0xFFFF4D94, 0xFF38BDF8, 0xFFFACC15, 0xFF34D399, 0xFFC084FC};
        float[] orbitAngles = {24f, -32f, 68f, -72f, 118f};
        for (int r = 0; r < orbitCols.length; r++) {
            float rx = sphereR * (1.02f + (r % 2) * 0.09f);
            float ry = rx * (0.36f + (r % 3) * 0.08f);
            float spin = orbitAngles[r] + t * (8f + r * 3.5f + act * 18f) * (r % 2 == 0 ? 1f : -1f);
            c.save();
            c.translate(cx, scy);
            c.rotate(spin);
            fxPaint.setColor(orbitCols[r]);
            fxPaint.setAlpha((int) (135 + act * 95));
            fxPaint.setStrokeWidth(Math.max(1.2f, minDim * 0.0055f));
            ringRect.set(-rx, -ry, rx, ry);
            c.drawOval(ringRect, fxPaint);
            c.restore();
        }

        int[] palette = {
            0xFFFF4D94, 0xFF22D3EE, 0xFF4ADE80, 0xFFFACC15,
            0xFFC084FC, 0xFFFB7185, 0xFF38BDF8, 0xFFFDE047, 0xFFFFFFFF
        };
        int particleCount = 115;
        float rotY = t * (0.48f + act * 1.15f);
        float rotX = 0.28f + (float) Math.sin(t * 0.55f) * 0.14f;
        float cosX = (float) Math.cos(rotX);
        float sinX = (float) Math.sin(rotX);

        fxPaint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < particleCount; i++) {
            float golden = i * 2.3999632f;
            float yUnit = 1f - (2f * (i + 0.5f) / particleCount);
            float radSlice = (float) Math.sqrt(Math.max(0f, 1f - yUnit * yUnit));
            float radialShell = 0.52f + 0.54f * ((i * 37 % 100) / 100f);
            float theta = golden + rotY * (0.7f + (i % 3) * 0.22f);

            float x0 = radSlice * (float) Math.cos(theta) * radialShell;
            float y0 = yUnit * radialShell;
            float z0 = radSlice * (float) Math.sin(theta) * radialShell;

            float y1 = y0 * cosX - z0 * sinX;
            float z1 = y0 * sinX + z0 * cosX;

            float pulse = 1.0f + act * 0.14f * (float) Math.sin(t * 7f + i * 0.6f);
            float px = cx + x0 * sphereR * pulse;
            float py = scy + y1 * sphereR * pulse;
            float depth = Math.max(0f, Math.min(1f, (z1 + 1.1f) / 2.2f));

            int col = palette[i % palette.length];
            float dotR = Math.max(1.4f, minDim * (0.007f + depth * 0.012f + (i % 5 == 0 ? 0.005f : 0f)));
            fxPaint.setColor(col);
            fxPaint.setAlpha((int) Math.max(55, Math.min(255, (80 + depth * 175))));
            c.drawCircle(px, py, dotR, fxPaint);
        }

        screenGlowPaint.setShader(new RadialGradient(
            cx, scy, sphereR * 0.36f,
            new int[]{0xFFFFFBEB, 0xD8FDE68A, 0x55FB7185, 0x00000000},
            new float[]{0f, 0.35f, 0.72f, 1f},
            Shader.TileMode.CLAMP
        ));
        c.drawCircle(cx, scy, sphereR * 0.36f, screenGlowPaint);
        screenGlowPaint.setShader(null);

        fxPaint.setStyle(Paint.Style.STROKE);
        fxPaint.setColor(0xFF22D3EE);
        fxPaint.setAlpha(act > 0.1f ? 225 : 150);
        fxPaint.setStrokeWidth(Math.max(1.6f, minDim * 0.009f));
        float pad = minDim * 0.036f;
        float corner = minDim * 0.11f;
        c.drawLine(pad, pad, pad + corner, pad, fxPaint);
        c.drawLine(pad, pad, pad, pad + corner, fxPaint);
        c.drawLine(w - pad, pad, w - pad - corner, pad, fxPaint);
        c.drawLine(w - pad, pad, w - pad, pad + corner, fxPaint);
        c.drawLine(pad, h - pad, pad + corner, h - pad, fxPaint);
        c.drawLine(pad, h - pad, pad, h - pad - corner, fxPaint);
        c.drawLine(w - pad, h - pad, w - pad - corner, h - pad, fxPaint);
        c.drawLine(w - pad, h - pad, w - pad, h - pad - corner, fxPaint);

        if (labels) {
            fxPaint.setStyle(Paint.Style.FILL);
            fxPaint.setAlpha(245);
            fxPaint.setColor(0xFF38BDF8);
            fxPaint.setTextAlign(Paint.Align.CENTER);
            fxPaint.setTextSize(minDim * 0.068f);
            c.drawText("J.A.R.V.I.S.", cx, h * 0.095f, fxPaint);
            fxPaint.setTextSize(minDim * 0.032f);
            fxPaint.setColor(0xFFFACC15);
            String stTxt = speaking ? "NEURAL CORE SPEAKING" : (isListen ? "LISTENING TO SIR..." : "DYNAMIC 3D CORE STANDBY");
            c.drawText(stTxt, cx, h * 0.895f, fxPaint);
        }
    }

    private static final int HAIR_MESH_W = 20;
    private static final int HAIR_MESH_H = 24;
    private final float[] hairVerts = new float[(HAIR_MESH_W + 1) * (HAIR_MESH_H + 1) * 2];

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static float sm(float a, float b, float x) {
        float t = clamp01((x - a) / (b - a));
        return t * t * (3f - 2f * t);
    }

    private static float hairWindWeight(float nx, float ny) {
        // Exact Flowing Hair Hologram mask: face, neck, shoulder locked; only left/upper hair waves
        float d = (float) Math.hypot(nx - 0.66f, (ny - 0.22f) * 0.9f);
        float w = sm(0.10f, 0.50f, d);
        w *= sm(0.70f, 0.46f, nx) * sm(0.64f, 0.50f, ny);
        float sh = 1f - sm(0f, 1f, (float) Math.hypot((nx - 0.46f) / 0.17f, (ny - 0.53f) / 0.075f));
        w *= (1f - sh);
        w *= 1f - sm(0.62f, 0.80f, nx) * sm(0.22f, 0.30f, ny);
        w *= sm(0.10f, 0.14f, ny);
        return clamp01(w);
    }

    private void drawZoyaHairOnlyMesh(Canvas c, Bitmap bmp, Matrix mat, float t, float act) {
        float bw = bmp.getWidth();
        float bh = bmp.getHeight();
        float amp = (0.026f + act * 0.012f);

        int idx = 0;
        for (int y = 0; y <= HAIR_MESH_H; y++) {
            float ny = y / (float) HAIR_MESH_H;
            float py = ny * bh;
            for (int x = 0; x <= HAIR_MESH_W; x++) {
                float nx = x / (float) HAIR_MESH_W;
                float px = nx * bw;
                float w = hairWindWeight(nx, ny);
                if (w > 0.002f) {
                    float dx = (float) (Math.sin(ny * 9f + t * 1.6f + nx * 4f)
                        + 0.5 * Math.sin(ny * 17f - t * 2.3f + nx * 6f)
                        + 0.3 * Math.sin(ny * 31f + t * 3.1f));
                    float dy = (float) (Math.sin(nx * 8f + t * 1.3f + ny * 3f)
                        + 0.4 * Math.sin(nx * 19f - t * 2.1f));
                    px += dx * 0.8f * amp * w * bw;
                    py += dy * 0.6f * amp * w * bh;
                }
                hairVerts[idx++] = px;
                hairVerts[idx++] = py;
            }
        }
        c.save();
        c.concat(mat);
        c.drawBitmapMesh(bmp, HAIR_MESH_W, HAIR_MESH_H, hairVerts, 0, null, 0, bmpPaint);
        c.restore();
    }

    private void renderRotatingHoloEarthAndSatellite(Canvas c, float cx, float cy, float R, float t, int accent, float act) {
        c.save();
        Paint p = fxPaint;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        RadialGradient halo = new RadialGradient(cx, cy, R * 1.85f,
            new int[]{Color.argb(68, 0, 240, 255), Color.argb(18, 14, 165, 233), 0x00000000},
            new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        p.setShader(halo);
        c.drawCircle(cx, cy, R * 1.85f, p);
        p.setShader(null);

        RadialGradient body = new RadialGradient(cx - R * 0.28f, cy - R * 0.28f, R * 1.15f,
            new int[]{0x8838BDF8, 0x66064E63, 0x9902131F},
            new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        p.setShader(body);
        c.drawCircle(cx, cy, R, p);
        p.setShader(null);

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, R * 0.045f));
        p.setColor(0x6656E8FF);
        for (int lat = -2; lat <= 2; lat++) {
            float frac = lat / 3.1f;
            float ry = cy + frac * R;
            float rx = R * (float) Math.sqrt(Math.max(0.05f, 1f - frac * frac));
            ringRect.set(cx - rx, ry - rx * 0.22f, cx + rx, ry + rx * 0.22f);
            c.drawOval(ringRect, p);
        }

        float spin = t * (0.75f + act * 0.65f);
        for (int m = 0; m < 4; m++) {
            float ang = spin + (float) (m * Math.PI / 4.0);
            float cosA = (float) Math.cos(ang);
            float rx = Math.max(1.2f, Math.abs(cosA) * R);
            p.setColor(Color.argb((int) (60 + Math.abs(cosA) * 90), 56, 232, 255));
            ringRect.set(cx - rx, cy - R, cx + rx, cy + R);
            c.drawOval(ringRect, p);
        }

        p.setStyle(Paint.Style.FILL);
        float tilt = 0.28f;
        float cT = (float) Math.cos(tilt);
        float sT = (float) Math.sin(tilt);
        for (int li = 1; li <= 5; li++) {
            float phi = (float) (Math.PI * li / 6.0);
            float y0 = (float) Math.cos(phi);
            float rr = (float) Math.sin(phi);
            for (int lj = 0; lj < 14; lj++) {
                if (((li * 7 + lj * 3) % 5) < 2) continue;
                float th = (float) (2.0 * Math.PI * lj / 14.0) + spin;
                float x0 = rr * (float) Math.cos(th);
                float z0 = rr * (float) Math.sin(th);
                float y1 = y0 * cT - z0 * sT;
                float z1 = y0 * sT + z0 * cT;
                if (z1 < -0.15f) continue;
                float depth = clamp01((z1 + 0.15f) / 1.15f);
                p.setColor(Color.argb((int) (75 + depth * 175), 72, 255, 220));
                c.drawCircle(cx + x0 * R * 0.92f, cy + y1 * R * 0.92f, Math.max(1.2f, R * (0.045f + depth * 0.035f)), p);
            }
        }

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.4f, R * 0.065f));
        p.setColor(accent);
        p.setAlpha(210);
        c.drawCircle(cx, cy, R, p);

        float orbRx = R * 1.56f;
        float orbRy = R * 0.56f;
        c.save();
        c.translate(cx, cy);
        c.rotate(-24f);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.1f, R * 0.048f));
        p.setColor(0x9938BDF8);
        ringRect.set(-orbRx, -orbRy, orbRx, orbRy);
        c.drawOval(ringRect, p);

        float satAng = t * (1.85f + act * 1.1f);
        p.setStyle(Paint.Style.FILL);
        for (int tr = 5; tr >= 1; tr--) {
            float ta = satAng - tr * 0.16f;
            p.setColor(Color.argb(35 * (6 - tr), 103, 232, 249));
            c.drawCircle((float) Math.cos(ta) * orbRx, (float) Math.sin(ta) * orbRy, Math.max(1.3f, R * 0.055f * (1f - tr * 0.12f)), p);
        }
        float sx = (float) Math.cos(satAng) * orbRx;
        float sy = (float) Math.sin(satAng) * orbRy;
        p.setColor(0x9900F5FF);
        c.drawCircle(sx, sy, Math.max(3.6f, R * 0.17f), p);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(sx, sy, Math.max(2.0f, R * 0.095f), p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.2f, R * 0.05f));
        p.setColor(0xFFFACC15);
        float wing = Math.max(3.5f, R * 0.18f);
        c.drawLine(sx - wing, sy, sx + wing, sy, p);
        c.restore();

        c.save();
        c.translate(cx, cy);
        c.rotate(52f);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(0.9f, R * 0.036f));
        p.setColor(0x66A855F7);
        ringRect.set(-R * 1.38f, -R * 0.44f, R * 1.38f, R * 0.44f);
        c.drawOval(ringRect, p);
        float sat2 = -t * 1.25f + 1.4f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFE879F9);
        c.drawCircle((float) Math.cos(sat2) * R * 1.38f, (float) Math.sin(sat2) * R * 0.44f, Math.max(1.8f, R * 0.075f), p);
        c.restore();

        c.restore();
    }
}
