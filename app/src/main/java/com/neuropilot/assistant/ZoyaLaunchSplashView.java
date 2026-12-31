package com.neuropilot.assistant;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import java.util.Locale;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Full-Screen Animated Levitating Zoya Launch Intro Splash with Superhero Flowing Clothes Physics.
 * Displays ONLY once when the app opens (cold start), animating Zoya's glowing gown, cape/sleeves,
 * energy ribbons, and hair with a hardware-accelerated 28x28 vertex cloth mesh at 60fps before
 * cross-fading cleanly into the Obsidian Bento Home Page.
 */
final class ZoyaLaunchSplashView extends FrameLayout {
    private static final AtomicBoolean SHOWN_THIS_PROCESS = new AtomicBoolean(false);
    private static final long HOLD_DURATION_MS = 4600L;
    private static final long FADE_DURATION_MS = 440L;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean dismissed = new AtomicBoolean(false);
    private Bitmap splashBitmap;
    private ValueAnimator clothTicker;
    private TextToSpeech splashTts;
    private volatile boolean splashSpoken = false;
    private ValueAnimator progressAnimator;
    private Runnable autoDismissTask;

    static boolean hasShownThisProcess() {
        return SHOWN_THIS_PROCESS.get();
    }

    static boolean attachIfColdStart(Activity activity, ViewGroup host) {
        if (activity == null || host == null) return false;
        for (int i = 0; i < host.getChildCount(); i++) {
            if (host.getChildAt(i) instanceof ZoyaLaunchSplashView) return false;
        }
        SHOWN_THIS_PROCESS.set(true);
        try {
            ZoyaLaunchSplashView overlay = new ZoyaLaunchSplashView(activity);
            overlay.setElevation(64f * activity.getResources().getDisplayMetrics().density);
            host.addView(overlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ));
            overlay.startEntranceAndScheduleDismiss();
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private ZoyaLaunchSplashView(Context ctx) {
        super(ctx);
        setBackgroundColor(0xFF04070D);
        setClickable(true);
        setFocusable(true);
        setOnClickListener(v -> dismissSmoothly());

        float d = getResources().getDisplayMetrics().density;
        int screenW = getResources().getDisplayMetrics().widthPixels;

        AuraBackdropView auraView = new AuraBackdropView(ctx);
        addView(auraView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        LinearLayout centerCol = new LinearLayout(ctx);
        centerCol.setOrientation(LinearLayout.VERTICAL);
        centerCol.setGravity(Gravity.CENTER_HORIZONTAL);
        LayoutParams colLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        centerCol.setLayoutParams(colLp);

        View face = new View(ctx) {
            private final long t0 = SystemClock.elapsedRealtime();
            @Override protected void onDraw(Canvas c) {
                long t = SystemClock.elapsedRealtime() - t0;
                boolean talk = t > 300 && t < 3800;
                ZoyaRoboFace.draw(c, getWidth(), getHeight(), talk ? ZoyaRoboFace.syllable() : 0f, talk ? 3 : 0, false);
                postInvalidateOnAnimation();
            }
        };
        int faceSize = Math.min(Math.round(screenW * 0.80f), Math.round(320f * d));
        centerCol.addView(face, new LinearLayout.LayoutParams(faceSize, faceSize));

                String persona = new AbuzarVault(ctx).activePersonaName();
        final String greetLine = "Assalamu Alaikum! Hey Boss, I am " + persona + ", your personal AI assistant.";
        try {
            splashTts = new TextToSpeech(ctx.getApplicationContext(), status -> {
                if (status == TextToSpeech.SUCCESS && splashTts != null && !splashSpoken) {
                    splashSpoken = true;
                    splashTts.setLanguage(new Locale("hi", "IN"));
                    splashTts.setSpeechRate(1.02f);
                    splashTts.speak(greetLine, TextToSpeech.QUEUE_FLUSH, null, "zoya_launch_greet");
                }
            });
        } catch (Throwable t) {
            ZoyaRealtimeEngine.recordFault("splash_tts", t);
        }
        String[] lines = {"Assalamualaikum", "Hey, Boss", "I am " + persona, "Your Personal AI Assistant"};
        float[] sizes = {27f, 19f, 25f, 14f};
        int[] colors = {0xFFFBBF24, 0xFFEAF9FF, 0xFF38BDF8, 0xFF94A3B8};
        for (int i = 0; i < lines.length; i++) {
            TextView tv = new TextView(ctx);
            tv.setText(lines[i]);
            tv.setTextSize(sizes[i]);
            tv.setTextColor(colors[i]);
            tv.setGravity(Gravity.CENTER);
            tv.setTypeface(Typeface.create(Typeface.SANS_SERIF, i == 2 ? Typeface.BOLD : Typeface.NORMAL));
            tv.setPadding(0, Math.round(8f * d), 0, 0);
            tv.setAlpha(0f);
            tv.setTranslationY(18f * d);
            centerCol.addView(tv);
            tv.animate().alpha(1f).translationY(0f).setStartDelay(300L + i * 800L).setDuration(600L).start();
        }
        
        ProgressBarLineView barLine = new ProgressBarLineView(ctx);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(Math.round(176f * d), Math.round(4f * d));
        barLp.topMargin = Math.round(16f * d);
        barLine.setLayoutParams(barLp);
        centerCol.addView(barLine);

        addView(centerCol);

        TextView skipHint = new TextView(ctx);
        skipHint.setText("Tap anywhere to enter");
        skipHint.setTextColor(0x8894A3B8);
        skipHint.setTextSize(10.5f);
        LayoutParams skLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        skLp.bottomMargin = Math.round(28f * d);
        skipHint.setLayoutParams(skLp);
        addView(skipHint);

                final long startMs = SystemClock.elapsedRealtime();
        clothTicker = ValueAnimator.ofFloat(0f, 1f);
        clothTicker.setDuration(1000L);
        clothTicker.setRepeatCount(ValueAnimator.INFINITE);
        clothTicker.setInterpolator(new LinearInterpolator());
        clothTicker.addUpdateListener(a -> {
            float tSec = (SystemClock.elapsedRealtime() - startMs) / 1000f;
                        auraView.setPulse(0.5f + 0.5f * (float) Math.sin(tSec * 2.3f));
        });

        progressAnimator = ValueAnimator.ofFloat(0f, 1f);
        progressAnimator.setDuration(HOLD_DURATION_MS);
        progressAnimator.setInterpolator(new LinearInterpolator());
        progressAnimator.addUpdateListener(a -> barLine.setProgress((float) a.getAnimatedValue()));
    }

    private void startEntranceAndScheduleDismiss() {
        if (ValueAnimator.areAnimatorsEnabled()) {
            if (clothTicker != null) clothTicker.start();
            if (progressAnimator != null) progressAnimator.start();
        }
        autoDismissTask = this::dismissSmoothly;
        mainHandler.postDelayed(autoDismissTask, HOLD_DURATION_MS);
    }

    private void dismissSmoothly() {
        if (!dismissed.compareAndSet(false, true)) return;
        if (autoDismissTask != null) mainHandler.removeCallbacks(autoDismissTask);
        animate()
            .alpha(0f)
            .scaleX(1.04f)
            .scaleY(1.04f)
            .setDuration(FADE_DURATION_MS)
            .setInterpolator(new DecelerateInterpolator())
            .setListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    cleanupAndDetach();
                }
            })
            .start();
    }

    private void cleanupAndDetach() {
        if (clothTicker != null) clothTicker.cancel();
        if (progressAnimator != null) progressAnimator.cancel();
        if (getParent() instanceof ViewGroup parent) {
            parent.removeView(this);
        }
        if (splashBitmap != null && !splashBitmap.isRecycled()) {
            splashBitmap.recycle();
            splashBitmap = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (autoDismissTask != null) mainHandler.removeCallbacks(autoDismissTask);
        if (clothTicker != null) clothTicker.cancel();
        if (progressAnimator != null) progressAnimator.cancel();
        if (splashTts != null) { try { splashTts.stop(); splashTts.shutdown(); } catch (Throwable ignored) {} splashTts = null; }
        super.onDetachedFromWindow();
    }

    private static Bitmap loadSplashBitmap(Context ctx) {
        try (InputStream is = ctx.getAssets().open("zoya_launch_splash.jpg")) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeStream(is, null, opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Hardware-accelerated 28x28 Vertex Cloth Simulation View.
     * Animates Zoya's cape, sleeves, gown skirt, trailing energy ribbons, and hair with
     * superhero-style multi-wave billowing wind while keeping her head, upper chest, and
     * holographic pedestal 100% locked and distortion-free.
     */
    private static final class SuperheroClothHoloView extends View {
        private static final int MESH_W = 28;
        private static final int MESH_H = 28;
        private static final int VERTS = (MESH_W + 1) * (MESH_H + 1);
        private static final int SPARK_COUNT = 22;

        private final Bitmap bmp;
        private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint sparkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] verts = new float[VERTS * 2];
        private final float[] clothWeight = new float[VERTS];
        private final float[] hairWeight = new float[VERTS];
        private final float[] bodyFloatWeight = new float[VERTS];
        private final float[] sparkX = new float[SPARK_COUNT];
        private final float[] sparkPhase = new float[SPARK_COUNT];
        private final float[] sparkSpeed = new float[SPARK_COUNT];
        private final float[] sparkRadius = new float[SPARK_COUNT];

        private float timeSec = 0f;

        SuperheroClothHoloView(Context ctx, Bitmap bitmap) {
            super(ctx);
            this.bmp = bitmap;
            precomputeWeights();
            for (int i = 0; i < SPARK_COUNT; i++) {
                float h1 = frac((float) Math.sin(i * 12.9898f + 1.3f) * 43758.5453f);
                float h2 = frac((float) Math.sin(i * 78.233f + 4.7f) * 19341.231f);
                float h3 = frac((float) Math.sin(i * 39.425f + 9.1f) * 27183.713f);
                sparkX[i] = 0.24f + h1 * 0.56f;
                sparkPhase[i] = h2;
                sparkSpeed[i] = 0.28f + h3 * 0.32f;
                sparkRadius[i] = 1.4f + h3 * 2.2f;
            }
        }

        private static float frac(float v) {
            return v - (float) Math.floor(v);
        }

        private static float smoothstep(float a, float b, float x) {
            float t = Math.max(0f, Math.min(1f, (x - a) / (b - a)));
            return t * t * (3f - 2f * t);
        }

        private void precomputeWeights() {
            int idx = 0;
            for (int y = 0; y <= MESH_H; y++) {
                float v = y / (float) MESH_H;
                for (int x = 0; x <= MESH_W; x++) {
                    float u = x / (float) MESH_W;

                    // Keep outer frame edges & holo-platform pedestal (v > 0.86) 100% locked
                    float edgeLock = smoothstep(0.03f, 0.11f, u) * smoothstep(0.03f, 0.11f, 1f - u)
                        * smoothstep(0.03f, 0.10f, v) * smoothstep(0.04f, 0.14f, 0.90f - v);

                    // Lock head/face/neck (center top) completely stable
                    float dxHead = (u - 0.50f) / 0.085f;
                    float dyHead = (v - 0.155f) / 0.075f;
                    float headShield = smoothstep(0.85f, 1.45f, (float) Math.hypot(dxHead, dyHead));

                    // Subtle heroic floating hover for the whole levitating figure above the pedestal
                    float dxFig = (u - 0.50f) / 0.34f;
                    float dyFig = (v - 0.48f) / 0.38f;
                    float inFigure = (1f - smoothstep(0.75f, 1.15f, (float) Math.hypot(dxFig, dyFig))) * edgeLock;
                    bodyFloatWeight[idx] = inFigure * (1f - smoothstep(0.80f, 0.87f, v));

                    // Superhero flowing gown skirt, wide sleeves & trailing cloak ribbons
                    float belowCollar = smoothstep(0.24f, 0.38f, v);
                    float abovePedestal = 1f - smoothstep(0.81f, 0.875f, v);
                    // Stronger billow as cloth moves outward from spine and downward toward flowing skirt hem
                    float radialFromSpine = smoothstep(0.05f, 0.24f, Math.abs(u - 0.50f));
                    float lowerSkirtFlow = smoothstep(0.45f, 0.78f, v);
                    // Right-side trailing energy ribbons (u > 0.54, v in 0.40..0.78) get peak superhero cape flutter!
                    float capeTailBoost = smoothstep(0.52f, 0.76f, u) * smoothstep(0.28f, 0.50f, v) * (1f - smoothstep(0.74f, 0.86f, v));
                    // Left-side flowing sleeve & energy ribbon (u < 0.45, v in 0.28..0.76)
                    float leftDrapeBoost = smoothstep(0.46f, 0.26f, u) * smoothstep(0.26f, 0.48f, v) * (1f - smoothstep(0.74f, 0.86f, v));

                    float cw = belowCollar * abovePedestal * edgeLock * headShield
                        * Math.min(1.0f, 0.22f * lowerSkirtFlow + 0.58f * radialFromSpine + 0.65f * capeTailBoost + 0.52f * leftDrapeBoost);
                    clothWeight[idx] = Math.max(0f, Math.min(1f, cw));

                    // Flowing silver-cyan hair trailing right behind shoulder
                    float hw = smoothstep(0.51f, 0.68f, u) * smoothstep(0.11f, 0.20f, v) * (1f - smoothstep(0.32f, 0.42f, v))
                        * headShield * edgeLock;
                    hairWeight[idx] = Math.max(0f, Math.min(1f, hw));

                    idx++;
                }
            }
        }

        void setTimeSec(float t) {
            this.timeSec = t;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (bmp == null || bmp.isRecycled()) return;
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) return;

            float t = timeSec;
            // Heroic wind gust envelope (sweeping cinematic superhero surge)
            float gust = 0.82f + 0.34f * (float) Math.sin(t * 2.1f) + 0.16f * (float) Math.sin(t * 4.7f);
            float levitateY = (float) Math.sin(t * 2.4f) * (h * 0.011f);

            int idx = 0;
            int vPtr = 0;
            for (int y = 0; y <= MESH_H; y++) {
                float v = y / (float) MESH_H;
                float baseY = v * h;
                for (int x = 0; x <= MESH_W; x++) {
                    float u = x / (float) MESH_W;
                    float baseX = u * w;

                    float cw = clothWeight[idx];
                    float hw = hairWeight[idx];
                    float fw = bodyFloatWeight[idx];

                    float dx = 0f;
                    float dy = levitateY * fw;

                    if (cw > 0.001f) {
                        // Travelling superhero cape & gown wave moving outward + upward from levitation updraft
                        float distOut = (float) Math.hypot(u - 0.50f, (v - 0.30f) * 0.85f);
                        float primaryWave = (float) Math.sin(distOut * 14.5f - t * 5.6f + v * 4.2f);
                        float rippleWave = (float) Math.sin(u * 19.0f - v * 11.0f - t * 7.8f);
                        float billowLift = (float) Math.cos(distOut * 10.5f - t * 4.4f);

                        // Sweeping rightward + upward heroic wind energy
                        float windBiasX = (u >= 0.48f ? 0.55f : -0.35f) * (0.45f + 0.55f * (float) Math.sin(t * 2.8f + v * 3.0f));
                        dx += cw * gust * w * (0.0175f * primaryWave + 0.0075f * rippleWave + 0.0085f * windBiasX);
                        dy += cw * gust * h * (0.0110f * billowLift - 0.0065f * Math.abs(primaryWave));
                    }

                    if (hw > 0.001f) {
                        float hairWave = (float) Math.sin(u * 18.0f - t * 6.4f + v * 6.0f);
                        dx += hw * gust * w * (0.014f * hairWave + 0.006f);
                        dy += hw * gust * h * (0.008f * (float) Math.cos(u * 14.0f - t * 5.2f));
                    }

                    verts[vPtr++] = baseX + dx;
                    verts[vPtr++] = baseY + dy;
                    idx++;
                }
            }

            canvas.drawBitmapMesh(bmp, MESH_W, MESH_H, verts, 0, null, 0, bmpPaint);

            // Rising superhero updraft energy particles streaming up past her flowing gown
            float d = getResources().getDisplayMetrics().density;
            for (int i = 0; i < SPARK_COUNT; i++) {
                float p = frac(sparkPhase[i] + t * sparkSpeed[i]);
                float py = h * (0.88f - p * 0.72f);
                float sway = (float) Math.sin(t * 3.5f + i * 1.7f) * (w * 0.022f);
                float px = w * sparkX[i] + sway + p * (w * 0.055f);
                float alphaF = (float) Math.sin(p * Math.PI);
                int alpha = Math.max(0, Math.min(255, Math.round(alphaF * 195f)));
                sparkPaint.setColor((i % 3 == 0 ? 0x00C084FC : 0x0038BDF8) | (alpha << 24));
                canvas.drawCircle(px, py, sparkRadius[i] * d * 0.7f, sparkPaint);
            }
        }
    }

    private static final class AuraBackdropView extends View {
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Matrix shaderMat = new android.graphics.Matrix();
        private RadialGradient baseShader;
        private float baseRad = 100f;
        private float pulse = 0.4f;

        AuraBackdropView(Context ctx) { super(ctx); }
        void setPulse(float p) { this.pulse = p; invalidate(); }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            baseRad = Math.max(10f, Math.min(w, h) * 0.52f);
            baseShader = new RadialGradient(
                0f, 0f, baseRad,
                new int[]{0x5822D3EE, 0x2CA855F7, 0x0004070D},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP
            );
            glowPaint.setShader(baseShader);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (baseShader == null) return;
            float cx = getWidth() * 0.5f, cy = getHeight() * 0.45f;
            float scale = 0.92f + 0.16f * pulse;
            shaderMat.setScale(scale, scale);
            shaderMat.postTranslate(cx, cy);
            baseShader.setLocalMatrix(shaderMat);
            glowPaint.setAlpha(Math.round(145 + 110 * pulse));
            canvas.drawCircle(cx, cy, baseRad * scale, glowPaint);
        }
    }

    private static final class ProgressBarLineView extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float progress = 0f;

        ProgressBarLineView(Context ctx) {
            super(ctx);
            trackPaint.setColor(0xFF132234);
        }

        void setProgress(float p) {
            this.progress = Math.max(0f, Math.min(1f, p));
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w > 0) fillPaint.setShader(new LinearGradient(0f, 0f, w, 0f, 0xFF22D3EE, 0xFFA855F7, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            if (w <= 0f || h <= 0f) return;
            float rad = h * 0.5f;
            r.set(0f, 0f, w, h);
            canvas.drawRoundRect(r, rad, rad, trackPaint);
            r.set(0f, 0f, Math.max(h, w * progress), h);
            canvas.drawRoundRect(r, rad, rad, fillPaint);
        }
    }
}
