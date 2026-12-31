package com.neuropilot.assistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.View;
import java.util.Locale;

final class ZoyaQiblaCompassView extends View implements SensorEventListener {
    private final SensorManager sm;
    private final Sensor rotSensor;
    private final Sensor accelSensor;
    private final Sensor magSensor;
    private final float[] gravity = new float[3];
    private final float[] geomag = new float[3];
    private boolean hasGrav = false;
    private boolean hasMag = false;
    private float azimuthDeg = 0f;
    private final float qiblaDeg;

    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint needlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    ZoyaQiblaCompassView(Context ctx, double qiblaBearingDeg) {
        super(ctx);
        this.qiblaDeg = (float) ((qiblaBearingDeg + 360.0) % 360.0);
        this.sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
        this.rotSensor = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        this.accelSensor = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        this.magSensor = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(5f);
        needlePaint.setStyle(Paint.Style.FILL);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        subPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setColor(0xFF93E5F7);
    }

    void start() {
        if (sm == null) return;
        if (rotSensor != null) {
            sm.registerListener(this, rotSensor, SensorManager.SENSOR_DELAY_UI);
        } else {
            if (accelSensor != null) sm.registerListener(this, accelSensor, SensorManager.SENSOR_DELAY_UI);
            if (magSensor != null) sm.registerListener(this, magSensor, SensorManager.SENSOR_DELAY_UI);
        }
    }

    void stop() {
        if (sm != null) sm.unregisterListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        if (e.sensor.getType() == Sensor.TYPE_ROTATION_VECTOR) {
            float[] rMat = new float[9];
            float[] orient = new float[3];
            SensorManager.getRotationMatrixFromVector(rMat, e.values);
            SensorManager.getOrientation(rMat, orient);
            float deg = (float) Math.toDegrees(orient[0]);
            azimuthDeg = (deg + 360f) % 360f;
            invalidate();
        } else if (e.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            System.arraycopy(e.values, 0, gravity, 0, 3);
            hasGrav = true;
            updateFallbackOrientation();
        } else if (e.sensor.getType() == Sensor.TYPE_MAGNETIC_FIELD) {
            System.arraycopy(e.values, 0, geomag, 0, 3);
            hasMag = true;
            updateFallbackOrientation();
        }
    }

    private void updateFallbackOrientation() {
        if (!hasGrav || !hasMag) return;
        float[] rMat = new float[9];
        float[] iMat = new float[9];
        if (SensorManager.getRotationMatrix(rMat, iMat, gravity, geomag)) {
            float[] orient = new float[3];
            SensorManager.getOrientation(rMat, orient);
            azimuthDeg = ((float) Math.toDegrees(orient[0]) + 360f) % 360f;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        float cx = w / 2f;
        float cy = h * 0.44f;
        float r = Math.min(w, h) * 0.34f;
        if (r <= 10f) return;

        float diff = ((qiblaDeg - azimuthDeg + 540f) % 360f) - 180f;
        boolean aligned = Math.abs(diff) <= 7f;

        ringPaint.setColor(aligned ? 0xFF22E5A8 : 0xFF22D3EE);
        canvas.drawCircle(cx, cy, r, ringPaint);
        ringPaint.setColor(0xFF1A4054);
        canvas.drawCircle(cx, cy, r * 0.84f, ringPaint);

        canvas.save();
        canvas.rotate(-azimuthDeg, cx, cy);
        textPaint.setTextSize(r * 0.19f);
        textPaint.setColor(0xFFFF5E73);
        canvas.drawText("N", cx, cy - r * 0.65f, textPaint);
        textPaint.setColor(0xFF8AB4C8);
        canvas.drawText("S", cx, cy + r * 0.78f, textPaint);
        canvas.drawText("E", cx + r * 0.72f, cy + r * 0.07f, textPaint);
        canvas.drawText("W", cx - r * 0.72f, cy + r * 0.07f, textPaint);
        canvas.restore();

        canvas.save();
        canvas.rotate(qiblaDeg - azimuthDeg, cx, cy);
        Path arrow = new Path();
        arrow.moveTo(cx, cy - r * 0.76f);
        arrow.lineTo(cx - r * 0.14f, cy - r * 0.18f);
        arrow.lineTo(cx + r * 0.14f, cy - r * 0.18f);
        arrow.close();
        needlePaint.setColor(aligned ? 0xFF22E5A8 : 0xFFFACC15);
        canvas.drawPath(arrow, needlePaint);
        needlePaint.setColor(Color.WHITE);
        canvas.drawCircle(cx, cy, r * 0.09f, needlePaint);
        canvas.restore();

        textPaint.setTextSize(r * 0.21f);
        textPaint.setColor(aligned ? 0xFF22E5A8 : 0xFFFACC15);
        canvas.drawText(aligned ? "🕋 QIBLA ALIGNED ✓" : "🕋 Turn Phone Toward Arrow", cx, h * 0.87f, textPaint);

        subPaint.setTextSize(r * 0.15f);
        canvas.drawText(String.format(Locale.US, "Qibla: %.1f°  |  Heading: %.0f°", qiblaDeg, azimuthDeg), cx, h * 0.95f, subPaint);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
