package com.neuropilot.assistant;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import java.util.Locale;

final class AbuzarOrbView extends View {
    private static final int[] RGB_RING = {
        0xFF00F5FF, 0xFF22E5A8, 0xFFFACC15, 0xFFFF6B35, 0xFFFF2E63, 0xFFA855F7, 0xFF00F5FF
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rgbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ovalRect = new RectF();
    private final Matrix rgbMat = new Matrix();
    private SweepGradient rgbShader;
    private RadialGradient cachedGlowShader;
    private RadialGradient cachedCoreShader;
    private int cachedShaderColor = 0;
    private int cachedW = 0, cachedH = 0;
    private int coreColor = 0xFF00F5FF;
    private float pulseScale = 1f;
    private float spinAngle = 0f;
    private boolean rgbHalo = false;
    private boolean silentMode = false;
    private String theme = "cyan";
    private AbuzarBus.OrbState currentState = AbuzarBus.OrbState.IDLE;
    private ValueAnimator colorAnim;
    private final ValueAnimator pulseAnim;

    AbuzarOrbView(Context ctx) {
        super(ctx);
        ringPaint.setStyle(Paint.Style.STROKE);
        rgbPaint.setStyle(Paint.Style.STROKE);
        pulseAnim = ValueAnimator.ofFloat(0.94f, 1.09f);
        pulseAnim.setDuration(1200L);
        pulseAnim.setRepeatMode(ValueAnimator.REVERSE);
        pulseAnim.setRepeatCount(ValueAnimator.INFINITE);
        pulseAnim.setInterpolator(new AccelerateDecelerateInterpolator());
        pulseAnim.addUpdateListener(a -> {
            pulseScale = (float) a.getAnimatedValue();
            spinAngle = (spinAngle + 4.5f) % 360f;
            if (getVisibility() == VISIBLE) invalidate();
        });
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (ValueAnimator.areAnimatorsEnabled() && !pulseAnim.isStarted()) pulseAnim.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        pulseAnim.cancel();
        if (colorAnim != null) colorAnim.cancel();
        super.onDetachedFromWindow();
    }

    void setRgbHalo(boolean en) {
        rgbHalo = en;
        invalidate();
    }

    void setSilentMode(boolean silent) {
        if (silentMode != silent) {
            silentMode = silent;
            setOrbState(currentState);
        }
    }

    void setTheme(String t) {
        String clean = (t == null || t.isBlank()) ? "cyan" : t.trim().toLowerCase(Locale.ROOT);
        if (!clean.equals(theme)) {
            theme = clean;
            setOrbState(currentState);
        }
    }

    private int idleColorForTheme() {
        return switch (theme) {
            case "emerald" -> 0xFF10E09C;
            case "purple" -> 0xFFA855F7;
            case "solar" -> 0xFFFF9F1C;
            case "crimson" -> 0xFFFF2E4C;
            default -> 0xFF00F5FF;
        };
    }

    void setOrbState(AbuzarBus.OrbState state) {
        currentState = state;
        int target = silentMode ? 0xFFFF1E42 : switch (state) {
            case IDLE -> idleColorForTheme();
            case LISTEN -> 0xFF38BDF8;
            case THINK -> 0xFFFACC15;
            case SPEAK -> "crimson".equals(theme) ? 0xFFFF4D6D : 0xFF22E5A8;
            case WATCH -> 0xFFFF6B6B;
            case GESTURE -> 0xFFFACC15;
        };
        pulseAnim.setDuration(switch (state) {
            case THINK -> 560L;
            case LISTEN -> 900L;
            case SPEAK -> 700L;
            default -> 1450L;
        });
        if (target == coreColor) return;
        if (colorAnim != null) colorAnim.cancel();
        colorAnim = ValueAnimator.ofObject(new ArgbEvaluator(), coreColor, target);
        colorAnim.setDuration(320L);
        colorAnim.addUpdateListener(a -> {
            coreColor = (int) a.getAnimatedValue();
            invalidate();
        });
        colorAnim.start();
    }

    private void ensureShaders(int w, int h) {
        if (w <= 0 || h <= 0) return;
        if (w == cachedW && h == cachedH && coreColor == cachedShaderColor && cachedCoreShader != null) return;
        cachedW = w;
        cachedH = h;
        cachedShaderColor = coreColor;
        float cx = w / 2f;
        float cy = h / 2f;
        float baseR = Math.min(w, h) * 0.28f;
        if (baseR <= 0f) return;
        int glowCol = Color.argb(165, Color.red(coreColor), Color.green(coreColor), Color.blue(coreColor));
        cachedGlowShader = new RadialGradient(cx, cy, baseR * 1.8f, new int[]{glowCol, Color.TRANSPARENT}, new float[]{0.35f, 1f}, Shader.TileMode.CLAMP);
        cachedCoreShader = new RadialGradient(cx - baseR * 0.24f, cy - baseR * 0.24f, baseR * 1.18f,
            new int[]{0xFFFFFFFF, coreColor, Color.argb(235, Color.red(coreColor) / 3, Color.green(coreColor) / 3, Color.blue(coreColor) / 2)},
            new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) {
            rgbShader = new SweepGradient(w / 2f, h / 2f, RGB_RING, null);
            ensureShaders(w, h);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float r = Math.min(w, h) * 0.28f * pulseScale;
        if (r <= 0f) return;
        ensureShaders(w, h);

        if (cachedGlowShader != null) {
            glowPaint.setShader(cachedGlowShader);
            canvas.drawCircle(cx, cy, r * 1.72f, glowPaint);
        }

        if (rgbHalo && rgbShader != null) {
            rgbMat.setRotate(spinAngle, cx, cy);
            rgbShader.setLocalMatrix(rgbMat);
            rgbPaint.setShader(rgbShader);
            rgbPaint.setStrokeWidth(Math.max(2.5f, r * 0.14f));
            canvas.drawCircle(cx, cy, r * 1.38f, rgbPaint);
        }

        ringPaint.setStrokeWidth(Math.max(1.5f, r * 0.10f));
        for (int i = 0; i < 3; i++) {
            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate(spinAngle * (i % 2 == 0 ? 1f : -1f) + i * 55f);
            ringPaint.setColor(silentMode ? (i == 0 ? 0xFFFF1E42 : (i == 1 ? 0xFFFF4D6D : 0xFF991B1B)) : (i == 0 ? 0xFF00F5FF : (i == 1 ? 0xFF22E5A8 : 0xFF38BDF8)));
            ringPaint.setAlpha(205);
            ovalRect.set(-r * 1.32f, -r * 0.56f, r * 1.32f, r * 0.56f);
            canvas.drawOval(ovalRect, ringPaint);
            canvas.restore();
        }

        if (cachedCoreShader != null) {
            paint.setShader(cachedCoreShader);
            canvas.drawCircle(cx, cy, r, paint);
        }
    }
}
