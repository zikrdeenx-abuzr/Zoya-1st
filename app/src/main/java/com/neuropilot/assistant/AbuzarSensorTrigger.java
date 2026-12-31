package com.neuropilot.assistant;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

final class AbuzarSensorTrigger implements SensorEventListener {
    private final Context ctx;
    private final SensorManager sm;
    private final PowerManager pm;
    private final Sensor accel;
    private final Sensor linAccel;
    private final Runnable onBackTap;
    private final BooleanSupplier isBackTapEnabled;
    private long lastTapPeakMs = 0L;
    private long lastSamplePeakMs = 0L;
    private long lastBackTapTriggerMs = 0L;
    private float gravX = 0f;
    private float gravY = 0f;
    private float gravZ = 9.8f;
    private boolean gravInit = false;
    private boolean active = false;

    AbuzarSensorTrigger(Context ctx, Consumer<String> onTrigger, Runnable onBackTap, BooleanSupplier isBackTapEnabled) {
        this.ctx = ctx.getApplicationContext();
        this.sm = (SensorManager) this.ctx.getSystemService(Context.SENSOR_SERVICE);
        this.pm = (PowerManager) this.ctx.getSystemService(Context.POWER_SERVICE);
        this.accel = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        this.linAccel = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
        this.onBackTap = onBackTap;
        this.isBackTapEnabled = isBackTapEnabled;
    }

    void start() {
        if (active || sm == null) return;
        active = true;
        gravInit = false;
        lastTapPeakMs = 0L;
        lastSamplePeakMs = 0L;
        if (linAccel != null) {
            sm.registerListener(this, linAccel, SensorManager.SENSOR_DELAY_GAME);
        } else if (accel != null) {
            sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    void stop() {
        if (!active || sm == null) return;
        active = false;
        sm.unregisterListener(this);
    }

    private boolean backTapOn() {
        return false;
    }

    private boolean isScreenOn() {
        try {
            return pm != null && pm.isInteractive();
        } catch (Exception e) {
            return true;
        }
    }

    private void vibrateDoublePulse() {
        try {
            Vibrator vib = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            if (vib != null && vib.hasVibrator() && Build.VERSION.SDK_INT >= 26) {
                vib.vibrate(VibrationEffect.createWaveform(new long[]{0, 40, 55, 65}, -1));
            }
        } catch (Exception ignored) {}
    }

    private void processTapImpulse(long now, float ax, float ay, float az) {
        if (!backTapOn() || !AbuzarBus.canBackgroundWake()) {
            lastTapPeakMs = 0L;
            return;
        }
        if (now - lastBackTapTriggerMs < 6000L) return;

        boolean screenOn = isScreenOn();
        float minAz = screenOn ? 10.5f : 6.8f;
        float axisRatio = screenOn ? 1.85f : 1.50f;
        float maxMag = screenOn ? 30.0f : 28.0f;
        float mag = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        boolean deliberateBackTap = az >= minAz && az >= (ax + ay) * axisRatio && mag < maxMag;
        if (!deliberateBackTap) {
            if (lastTapPeakMs > 0L && (now - lastTapPeakMs) > 520L) {
                lastTapPeakMs = 0L;
            }
            return;
        }
        if (now - lastSamplePeakMs < 140L) return;
        lastSamplePeakMs = now;

        if (lastTapPeakMs > 0L && (now - lastTapPeakMs) >= 150L && (now - lastTapPeakMs) <= 480L) {
            lastTapPeakMs = 0L;
            lastBackTapTriggerMs = now;
            vibrateDoublePulse();
            if (onBackTap != null) onBackTap.run();
        } else {
            lastTapPeakMs = now;
        }
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        long now = System.currentTimeMillis();
        int type = e.sensor.getType();
        if (type == Sensor.TYPE_LINEAR_ACCELERATION) {
            processTapImpulse(now, Math.abs(e.values[0]), Math.abs(e.values[1]), Math.abs(e.values[2]));
        } else if (type == Sensor.TYPE_ACCELEROMETER && linAccel == null) {
            if (!gravInit) {
                gravX = e.values[0];
                gravY = e.values[1];
                gravZ = e.values[2];
                gravInit = true;
                return;
            }
            gravX = 0.84f * gravX + 0.16f * e.values[0];
            gravY = 0.84f * gravY + 0.16f * e.values[1];
            gravZ = 0.84f * gravZ + 0.16f * e.values[2];
            float lx = Math.abs(e.values[0] - gravX);
            float ly = Math.abs(e.values[1] - gravY);
            float lz = Math.abs(e.values[2] - gravZ);
            processTapImpulse(now, lx, ly, lz);
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
