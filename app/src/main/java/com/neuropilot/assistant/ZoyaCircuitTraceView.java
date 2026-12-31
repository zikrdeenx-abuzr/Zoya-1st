package com.neuropilot.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.view.View;
import android.view.animation.LinearInterpolator;

final class ZoyaCircuitTraceView extends View {
    private static final int[] TRACE_COLORS = {
        0xFFF43F5E, // CHARACTER (Neon Rose-Red)
        0xFF00E5FF, // SETTING (Electric Blue-Cyan)
        0xFF22C55E, // MEMORIES (Neon Emerald Green)
        0xFFA855F7  // SKILLS (Neon Violet)
    };

    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pulseHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path segPath = new Path();
    private final PathMeasure pm = new PathMeasure();
    private final float[] pos = new float[2];
    private final ValueAnimator pulseAnim;
    private float phase = 0f;
    private int activeIndex = 1;

    ZoyaCircuitTraceView(Context context) {
        super(context);
        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStrokeJoin(Paint.Join.ROUND);

        corePaint.setStyle(Paint.Style.STROKE);
        corePaint.setStrokeCap(Paint.Cap.ROUND);
        corePaint.setStrokeJoin(Paint.Join.ROUND);

        trailPaint.setStyle(Paint.Style.STROKE);
        trailPaint.setStrokeCap(Paint.Cap.ROUND);
        trailPaint.setStrokeJoin(Paint.Join.ROUND);

        dotPaint.setStyle(Paint.Style.FILL);
        pulseHaloPaint.setStyle(Paint.Style.FILL);

        pulseAnim = ValueAnimator.ofFloat(0f, 1f);
        pulseAnim.setDuration(1350L);
        pulseAnim.setRepeatCount(ValueAnimator.INFINITE);
        pulseAnim.setInterpolator(new LinearInterpolator());
        pulseAnim.addUpdateListener(a -> {
            phase = (float) a.getAnimatedValue();
            if (getVisibility() == VISIBLE) {
                invalidate();
            }
        });
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (ValueAnimator.areAnimatorsEnabled() && !pulseAnim.isStarted()) {
            pulseAnim.start();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        pulseAnim.cancel();
        super.onDetachedFromWindow();
    }

    void setActiveIndex(int index) {
        this.activeIndex = Math.max(0, Math.min(TRACE_COLORS.length - 1, index));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;

        float d = getResources().getDisplayMetrics().density;
        float[] startYs = { h * 0.13f, h * 0.38f, h * 0.63f, h * 0.87f };
        float[] endYs = { h * 0.24f, h * 0.42f, h * 0.60f, h * 0.78f };
        float midX1 = w * 0.34f;
        float midX2 = w * 0.70f;

        for (int i = 0; i < TRACE_COLORS.length; i++) {
            int color = TRACE_COLORS[i];
            boolean active = (i == activeIndex);

            path.reset();
            path.moveTo(0f, startYs[i]);
            path.lineTo(midX1, startYs[i]);
            path.lineTo(midX2, endYs[i]);
            path.lineTo(w, endYs[i]);

            // Soft outer neon glow
            glowPaint.setColor((color & 0x00FFFFFF) | (active ? 0x72000000 : 0x36000000));
            glowPaint.setStrokeWidth((active ? 6.4f : 4.0f) * d);
            canvas.drawPath(path, glowPaint);

            // Base conductor wire
            corePaint.setColor(color);
            corePaint.setAlpha(active ? 255 : 195);
            corePaint.setStrokeWidth((active ? 2.2f : 1.5f) * d);
            canvas.drawPath(path, corePaint);

            // Start & square-frame junction terminals
            dotPaint.setColor(color);
            dotPaint.setAlpha(255);
            canvas.drawCircle(2.2f * d, startYs[i], 2.6f * d, dotPaint);
            canvas.drawCircle(w - 1.8f * d, endYs[i], 2.6f * d, dotPaint);

            // Dual high-voltage electric current surges flowing along each wire into Zoya's square border
            pm.setPath(path, false);
            float len = pm.getLength();
            if (len > 0f) {
                for (int k = 0; k < 2; k++) {
                    float p = (phase + i * 0.23f + k * 0.50f) % 1.0f;
                    float head = len * p;
                    float tail = Math.max(0f, head - len * 0.26f);

                    segPath.reset();
                    pm.getSegment(tail, head, segPath, true);
                    trailPaint.setColor((color & 0x00FFFFFF) | (active ? 0xCC000000 : 0x99000000));
                    trailPaint.setStrokeWidth((active ? 4.2f : 3.0f) * d);
                    canvas.drawPath(segPath, trailPaint);

                    trailPaint.setColor(0xFFFFFFFF);
                    trailPaint.setAlpha(active ? 235 : 175);
                    trailPaint.setStrokeWidth((active ? 1.8f : 1.2f) * d);
                    canvas.drawPath(segPath, trailPaint);

                    pm.getPosTan(head, pos, null);
                    pulseHaloPaint.setColor((color & 0x00FFFFFF) | 0x88000000);
                    canvas.drawCircle(pos[0], pos[1], (active ? 5.6f : 4.2f) * d, pulseHaloPaint);
                    dotPaint.setColor(0xFFFFFFFF);
                    dotPaint.setAlpha(255);
                    canvas.drawCircle(pos[0], pos[1], (active ? 2.3f : 1.7f) * d, dotPaint);
                }
            }
        }
    }
}
