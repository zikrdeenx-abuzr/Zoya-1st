package com.neuropilot.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** v16.4 Lifecycle-Safe RGB Edge View (zero background CPU waste). */
final class ZoyaRgbEdgeView extends View {
    private static final int[] RAINBOW = {0xFF00F5FF, 0xFF22E5A8, 0xFFFACC15, 0xFFFF6B35, 0xFFFF2E63, 0xFFA855F7, 0xFF38BDF8, 0xFF00F5FF};
    private static final int[] ALERT_RED = {0xFFFF1E3C, 0xFFFF6B35, 0xFF990018, 0xFFFF1E3C, 0xFFFF5577, 0xFFFF1E3C};

    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final RectF rect = new RectF();
    private final ValueAnimator anim;
    private SweepGradient rainbowShader, redShader;
    private float angle = 0f;
    private long lastDrawMs = 0L;
    private boolean alertMode = false, enabledGlow = true;

    ZoyaRgbEdgeView(Context ctx) {
        super(ctx);
        setClickable(false); setFocusable(false);
        borderPaint.setStyle(Paint.Style.STROKE); glowPaint.setStyle(Paint.Style.STROKE);
        float d = ctx.getResources().getDisplayMetrics().density;
        borderPaint.setStrokeWidth(3.2f * d); glowPaint.setStrokeWidth(10f * d); glowPaint.setAlpha(90);

        anim = ValueAnimator.ofFloat(0f, 360f);
        anim.setDuration(4200L); anim.setRepeatCount(ValueAnimator.INFINITE); anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            angle = (float) a.getAnimatedValue();
            long now = SystemClock.elapsedRealtime();
            if (enabledGlow && !AbuzarBus.coolModeActive && getVisibility() == VISIBLE && (now - lastDrawMs) >= 55L) { lastDrawMs = now; invalidate(); }
        });
    }

    private void syncAnim() {
        if (anim == null) return;
        boolean shouldRun = enabledGlow && isAttachedToWindow() && getVisibility() == VISIBLE && hasWindowFocus() && !AbuzarBus.coolModeActive && ValueAnimator.areAnimatorsEnabled();
        if (shouldRun) { if (!anim.isStarted()) anim.start(); else if (anim.isPaused()) anim.resume(); }
        else if (anim.isRunning()) anim.pause();
    }

    void setGlowEnabled(boolean en) { enabledGlow = en; setVisibility(en ? VISIBLE : GONE); syncAnim(); }
    void setAlertMode(boolean alert) { if (alertMode != alert) { alertMode = alert; if (anim != null) anim.setDuration(alert ? 1400L : 4200L); invalidate(); } }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) { rainbowShader = new SweepGradient(w / 2f, h / 2f, RAINBOW, null); redShader = new SweepGradient(w / 2f, h / 2f, ALERT_RED, null); }
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); syncAnim(); }
    @Override protected void onVisibilityChanged(View changedView, int visibility) { super.onVisibilityChanged(changedView, visibility); syncAnim(); }
    @Override public void onWindowFocusChanged(boolean hasWindowFocus) { super.onWindowFocusChanged(hasWindowFocus); syncAnim(); }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!enabledGlow) return;
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        SweepGradient sh = alertMode ? redShader : rainbowShader;
        if (sh == null) return;
        matrix.setRotate(angle, w / 2f, h / 2f); sh.setLocalMatrix(matrix);
        float d = getResources().getDisplayMetrics().density, inset = 2.5f * d, rad = 22f * d;
        rect.set(inset, inset, w - inset, h - inset);
        glowPaint.setShader(sh); canvas.drawRoundRect(rect, rad, rad, glowPaint);
        borderPaint.setShader(sh); canvas.drawRoundRect(rect, rad, rad, borderPaint);
    }
    @Override protected void onDetachedFromWindow() { if (anim != null) anim.cancel(); super.onDetachedFromWindow(); }
}
