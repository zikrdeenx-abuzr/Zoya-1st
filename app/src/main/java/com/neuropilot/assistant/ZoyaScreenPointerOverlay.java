package com.neuropilot.assistant;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;

/**
 * v16.8 On-Screen JARVIS Target Ring & Visual Pointer Overlay (inspired by EricTechPro/jarvis).
 * Draws a non-touch-blocking animated cyan/gold reticle directly over tapped/highlighted UI elements
 * and auto-removes cleanly after ~900ms (zero persistent memory or touch interference).
 */
final class ZoyaScreenPointerOverlay {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile View activeOverlay;
    private static volatile WindowManager activeWm;

    private ZoyaScreenPointerOverlay() {}

    static void showTapRing(Context ctx, float screenX, float screenY, String label) {
        if (ctx == null || !Float.isFinite(screenX) || !Float.isFinite(screenY)) return;
        final Context app = ctx.getApplicationContext();
        if (!Settings.canDrawOverlays(app)) return;
        MAIN.post(() -> showInternal(app, screenX, screenY, label));
    }

    static void showNodeHighlight(Context ctx, Rect bounds, String label) {
        if (ctx == null || bounds == null || bounds.isEmpty()) return;
        showTapRing(ctx, bounds.exactCenterX(), bounds.exactCenterY(), label);
    }

    private static void dismissActive() {
        View old = activeOverlay;
        WindowManager wm = activeWm;
        activeOverlay = null;
        activeWm = null;
        if (old != null && wm != null) {
            try { wm.removeViewImmediate(old); } catch (Throwable ignored) {}
        }
    }

    private static void showInternal(Context app, float x, float y, String label) {
        try {
            dismissActive();
            WindowManager wm = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
            if (wm == null) return;

            float d = app.getResources().getDisplayMetrics().density;
            int boxW = Math.round(180 * d);
            int boxH = Math.round(120 * d);
            int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                boxW,
                boxH,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            );
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.x = Math.round(x - boxW * 0.5f);
            lp.y = Math.round(y - boxH * 0.5f);

            TargetRingView v = new TargetRingView(app, label);
            wm.addView(v, lp);
            activeOverlay = v;
            activeWm = wm;
            v.playAndAutoRemove(() -> {
                if (activeOverlay == v) dismissActive();
            });
        } catch (Throwable ignored) {}
    }

    private static final class TargetRingView extends View {
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String callout;
        private float progress = 0f;

        TargetRingView(Context ctx, String label) {
            super(ctx);
            this.callout = (label == null || label.isBlank()) ? "" : (label.length() > 22 ? label.substring(0, 22) + "…" : label.trim());
            float d = ctx.getResources().getDisplayMetrics().density;
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(2.6f * d);
            ringPaint.setColor(0xFF00F5FF);

            accentPaint.setStyle(Paint.Style.STROKE);
            accentPaint.setStrokeWidth(1.8f * d);
            accentPaint.setColor(0xFFFFD166);

            textPaint.setColor(0xFFEFFBFF);
            textPaint.setTextSize(10.5f * d);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setFakeBoldText(true);

            pillPaint.setColor(0xCC061322);
            pillPaint.setStyle(Paint.Style.FILL);
        }

        void playAndAutoRemove(Runnable onDone) {
            ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(920L);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.addUpdateListener(a -> {
                progress = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator animation) { onDone.run(); }
                @Override public void onAnimationCancel(Animator animation) { onDone.run(); }
            });
            anim.start();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0f || h <= 0f) return;
            float d = getResources().getDisplayMetrics().density;
            float cx = w * 0.5f, cy = h * 0.5f;
            float fade = progress < 0.72f ? 1f : Math.max(0f, (1f - progress) / 0.28f);
            int alpha = Math.round(235 * fade);

            // Outer contracting lock-on ring
            float outerR = (38f - 14f * Math.min(1f, progress * 1.4f)) * d;
            ringPaint.setAlpha(alpha);
            c.drawCircle(cx, cy, outerR, ringPaint);

            // Expanding pulse wave
            float rippleR = (10f + 36f * progress) * d;
            accentPaint.setAlpha(Math.round(170 * (1f - progress)));
            c.drawCircle(cx, cy, rippleR, accentPaint);

            // 4 precision tactical crosshair ticks
            float tickIn = outerR + 3f * d;
            float tickOut = outerR + 10f * d;
            accentPaint.setAlpha(alpha);
            c.drawLine(cx - tickOut, cy, cx - tickIn, cy, accentPaint);
            c.drawLine(cx + tickIn, cy, cx + tickOut, cy, accentPaint);
            c.drawLine(cx, cy - tickOut, cx, cy - tickIn, accentPaint);
            c.drawLine(cx, cy + tickIn, cx, cy + tickOut, accentPaint);

            // Center dot
            pillPaint.setColor(0xFF00F5FF);
            pillPaint.setAlpha(alpha);
            c.drawCircle(cx, cy, 3.2f * d, pillPaint);

            // Optional floating callout tag
            if (!callout.isEmpty()) {
                float tw = textPaint.measureText(callout) + 14f * d;
                float py = cy + outerR + 18f * d;
                pillPaint.setColor(0xCC061322);
                pillPaint.setAlpha(Math.round(215 * fade));
                c.drawRoundRect(cx - tw * 0.5f, py - 11f * d, cx + tw * 0.5f, py + 5f * d, 8f * d, 8f * d, pillPaint);
                textPaint.setAlpha(alpha);
                c.drawText(callout, cx, py, textPaint);
            }
        }
    }
}
