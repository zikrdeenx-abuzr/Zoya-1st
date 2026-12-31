package com.neuropilot.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** v16.4 Zero-GC Voice Capsule Pill with live whisper-reactive audio bars. */
final class ZoyaVoiceCapsuleView extends View {
    private static final int[] BG_LIVE = {0xFF3E1025, 0xFF6B1530, 0xFF91202D};
    private static final int[] BG_IDLE = {0xFF0A2A3B, 0xFF103E54, 0xFF1C2B54};
    private static final int[] BORDER_LIVE = {0xFFFF4D6D, 0xFFFF9F1C, 0xFFFF4D6D};
    private static final int[] BORDER_IDLE = {0xFF22D3EE, 0xFF34D399, 0xFFA855F7, 0xFFEC4899};
    private static final int[] BARS_LIVE = {0xFFFFB74A, 0xFFFF6B8A, 0xFFFFFFFF, 0xFFFF6B8A, 0xFFFFB74A};
    private static final int[] BARS_IDLE = {0xFF22D3EE, 0xFF34D399, 0xFFFFFFFF, 0xFFA855F7, 0xFFEC4899};
    private static final float[] BAR_WEIGHTS = {0.58f, 0.86f, 1.0f, 0.86f, 0.58f};

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();
    private final RectF barRect = new RectF();
    private final Matrix bgMat = new Matrix();
    private final Matrix borderMat = new Matrix();
    private final boolean compact;

    private LinearGradient bgIdleShader, bgLiveShader, borderIdleShader, borderLiveShader;
    private final ValueAnimator ticker;
    private long startMs = SystemClock.elapsedRealtime();
    private long lastFrameMs = 0L;
    private boolean liveActive = false;
    private AbuzarBus.OrbState currentState = AbuzarBus.OrbState.IDLE;
    private String labelText = "Voice";
    private String personaName = "Zoya";

    ZoyaVoiceCapsuleView(Context ctx, boolean compact) {
        super(ctx);
        this.compact = compact;
        setClickable(true);
        setFocusable(true);
        borderPaint.setStyle(Paint.Style.STROKE);
        textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        textPaint.setTextAlign(Paint.Align.LEFT);

        ticker = ValueAnimator.ofFloat(0f, 1f);
        ticker.setDuration(1000L);
        ticker.setRepeatCount(ValueAnimator.INFINITE);
        ticker.setInterpolator(new LinearInterpolator());
        ticker.addUpdateListener(a -> {
            if (AbuzarBus.coolModeActive || getVisibility() != VISIBLE) return;
            long now = SystemClock.elapsedRealtime();
            if ((now - lastFrameMs) >= (liveActive ? 16L : 33L)) {
                lastFrameMs = now;
                invalidate();
            }
        });
    }

    void setPersonaName(String name) {
        this.personaName = (name == null || name.isBlank()) ? "Zoya" : name.trim();
        if (!liveActive) this.labelText = "Talk to " + this.personaName;
        invalidate();
    }

    void setVoiceState(boolean active, AbuzarBus.OrbState state) {
        this.liveActive = active;
        this.currentState = state == null ? AbuzarBus.OrbState.IDLE : state;
        this.labelText = active ? switch (this.currentState) {
            case LISTEN -> "Listening";
            case THINK -> "Thinking…";
            case SPEAK -> "Speaking";
            default -> "Live · Stop";
        } : ("Talk to " + personaName);
        syncTicker();
        invalidate();
    }

    private void syncTicker() {
        if (ticker == null) return;
        boolean shouldRun = isAttachedToWindow() && getVisibility() == VISIBLE && hasWindowFocus()
            && ValueAnimator.areAnimatorsEnabled() && !AbuzarBus.coolModeActive;
        if (shouldRun) {
            if (!ticker.isStarted()) { startMs = SystemClock.elapsedRealtime(); ticker.start(); }
            else if (ticker.isPaused()) ticker.resume();
        } else if (ticker.isRunning()) {
            ticker.pause();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;
        bgIdleShader = new LinearGradient(0f, 0f, w, h, BG_IDLE, null, Shader.TileMode.CLAMP);
        bgLiveShader = new LinearGradient(0f, 0f, w, h, BG_LIVE, null, Shader.TileMode.CLAMP);
        borderIdleShader = new LinearGradient(0f, 0f, w, h, BORDER_IDLE, null, Shader.TileMode.MIRROR);
        borderLiveShader = new LinearGradient(0f, 0f, w, h, BORDER_LIVE, null, Shader.TileMode.MIRROR);
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); syncTicker(); }
    @Override protected void onVisibilityChanged(View changedView, int visibility) { super.onVisibilityChanged(changedView, visibility); syncTicker(); }
    @Override public void onWindowFocusChanged(boolean hasWindowFocus) { super.onWindowFocusChanged(hasWindowFocus); syncTicker(); }
    @Override protected void onDetachedFromWindow() { if (ticker != null) ticker.cancel(); super.onDetachedFromWindow(); }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (w <= 0f || h <= 0f) return;
        float d = getResources().getDisplayMetrics().density;
        float pad = 1.6f * d, r = (h - pad * 2f) * 0.5f;
        pillRect.set(pad, pad, w - pad, h - pad);

        long now = SystemClock.elapsedRealtime();
        float t = AbuzarBus.coolModeActive ? 0f : ((now - startMs) / 1000f);
        float audioBoost = (AbuzarBus.voiceLevelTs > 0L && (now - AbuzarBus.voiceLevelTs) < 250L)
            ? AbuzarBus.voiceLevel
            : ((AbuzarBus.userVoiceLevelTs > 0L && (now - AbuzarBus.userVoiceLevelTs) < 250L) ? AbuzarBus.userVoiceLevel : 0f);
        float energy = Math.min(1.0f, (liveActive ? 0.65f : (currentState == AbuzarBus.OrbState.IDLE ? 0.30f : 0.65f)) + audioBoost * 0.65f);
        float shift = (float) Math.sin(t * 1.4f) * (w * 0.25f);

        LinearGradient bgSh = liveActive ? bgLiveShader : bgIdleShader;
        if (bgSh != null) { bgMat.setTranslate(-shift, 0f); bgSh.setLocalMatrix(bgMat); bgPaint.setShader(bgSh); canvas.drawRoundRect(pillRect, r, r, bgPaint); }
        LinearGradient bdSh = liveActive ? borderLiveShader : borderIdleShader;
        if (bdSh != null) { borderPaint.setStrokeWidth((liveActive ? 2.1f : 1.7f) * d); borderMat.setTranslate(shift, 0f); bdSh.setLocalMatrix(borderMat); borderPaint.setShader(bdSh); canvas.drawRoundRect(pillRect, r, r, borderPaint); }

        int barCount = 5;
        float barW = (compact ? 2.7f : 3.0f) * d, barGap = (compact ? 3.2f : 3.6f) * d;
        float groupW = barCount * barW + (barCount - 1) * barGap, maxBarH = h * (compact ? 0.50f : 0.52f), minBarH = 4.2f * d;
        float groupStartX;
        if (compact) groupStartX = (w - groupW) * 0.5f;
        else { textPaint.setTextSize(12.2f * d); groupStartX = Math.max(14f * d, (w - (groupW + 10f * d + textPaint.measureText(labelText))) * 0.5f); }

        int[] barPalette = liveActive ? BARS_LIVE : BARS_IDLE;
        for (int i = 0; i < barCount; i++) {
            float wave = 0.5f + 0.5f * (float) Math.sin(t * (liveActive ? 8.2f : 3.4f) + i * 1.15f);
            float bh = minBarH + (maxBarH - minBarH) * BAR_WEIGHTS[i] * (0.26f + 0.74f * wave * energy);
            float bx = groupStartX + i * (barW + barGap), by = (h - bh) * 0.5f;
            barRect.set(bx, by, bx + barW, by + bh);
            barPaint.setColor(barPalette[i]);
            canvas.drawRoundRect(barRect, barW * 0.5f, barW * 0.5f, barPaint);
        }
        if (!compact) {
            textPaint.setColor(liveActive ? 0xFFFFF1F5 : 0xFFEFFBFF);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            canvas.drawText(labelText, groupStartX + groupW + 10f * d, h * 0.5f - (fm.ascent + fm.descent) * 0.5f, textPaint);
        }
    }
}
