package com.neuropilot.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

final class ZoyaNativeWaveView extends View {
    private static final int BAR_COUNT = 26;
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ValueAnimator anim;
    private float phase = 0f;
    private String mode = "IDLE";
    private boolean silent = false;

    ZoyaNativeWaveView(Context ctx) {
        super(ctx);
        barPaint.setStyle(Paint.Style.FILL);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(1.5f);
        linePaint.setColor(0x2838BDF8);

        anim = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2.0));
        anim.setDuration(1400L);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            phase = (float) a.getAnimatedValue();
            if (getVisibility() == VISIBLE && !AbuzarBus.coolModeActive) {
                invalidate();
            }
        });
    }

    void setWaveMode(String newMode, boolean isSilent) {
        String m = (newMode == null || newMode.isBlank()) ? "IDLE" : newMode.trim().toUpperCase(java.util.Locale.ROOT);
        if (!m.equals(mode) || silent != isSilent) {
            mode = m;
            silent = isSilent;
            rebuildShader(getWidth());
            invalidate();
        }
    }

    private void rebuildShader(int w) {
        if (w <= 0) return;
        int c0, c1, c2;
        if (silent) {
            c0 = 0x55F43F5E; c1 = 0xFFF43F5E; c2 = 0x55F43F5E;
        } else if ("SPEAK".equals(mode)) {
            c0 = 0x660EA5E9; c1 = 0xFF34D399; c2 = 0x660EA5E9;
        } else if ("THINK".equals(mode)) {
            c0 = 0x66A855F7; c1 = 0xFFFACC15; c2 = 0x66A855F7;
        } else if ("LISTEN".equals(mode)) {
            c0 = 0x550EA5E9; c1 = 0xFF38BDF8; c2 = 0x550EA5E9;
        } else {
            c0 = 0x330EA5E9; c1 = 0xAA38BDF8; c2 = 0x330EA5E9;
        }
        barPaint.setShader(new LinearGradient(0f, 0f, w, 0f, new int[]{c0, c1, c2}, null, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildShader(w);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (ValueAnimator.areAnimatorsEnabled() && !anim.isStarted()) anim.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        anim.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;
        float cy = h * 0.5f;
        canvas.drawLine(0f, cy, w, cy, linePaint);

        float lvl = silent ? 0.08f : ("SPEAK".equals(mode) ? Math.max(0.52f, AbuzarBus.voiceLevel)
            : ("LISTEN".equals(mode) ? Math.max(0.28f, AbuzarBus.userVoiceLevel)
            : ("THINK".equals(mode) ? 0.36f : 0.16f)));
        float step = w / (BAR_COUNT + 1f);
        float bw = Math.max(3f, step * 0.34f);
        float r = bw * 0.5f;
        for (int i = 0; i < BAR_COUNT; i++) {
            float x = step * (i + 1f);
            float centerWeight = 1f - Math.abs((i - (BAR_COUNT - 1) * 0.5f) / (BAR_COUNT * 0.55f));
            float wave = 0.35f + 0.65f * (float) Math.abs(Math.sin(phase * 2.0f + i * 0.55f));
            float halfH = Math.max(2f, (h * 0.44f) * lvl * Math.max(0.18f, centerWeight) * wave);
            canvas.drawRoundRect(x - r, cy - halfH, x + r, cy + halfH, r, r, barPaint);
        }
    }
}
