package com.neuropilot.assistant;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Base64;
import java.io.File;
import java.io.FileOutputStream;
import java.util.function.Consumer;

final class ZoyaTouchGuardEngine implements SensorEventListener {
    private final Context ctx;
    private final AbuzarVault vault;
    private final SensorManager sm;
    private final Sensor accel;
    private final Sensor gyro;
    private final Consumer<String> onIntruderAlert;
    private final Runnable onVerifyAndCaptureIntruder;
    private final Runnable onShowRedAlertHud;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean armed = false;
    private volatile boolean baselineReady = false;
    private volatile boolean alarmRinging = false;
    private float baseX = 0f;
    private float baseY = 0f;
    private float baseZ = 9.8f;
    private long armedAtMs = 0L;
    private long lastTriggerMs = 0L;
    private PowerManager.WakeLock sleepSensorLock;
    private int alertCount = 0;

    ZoyaTouchGuardEngine(
        Context ctx,
        AbuzarVault vault,
        Consumer<String> onIntruderAlert,
        Runnable onVerifyAndCaptureIntruder,
        Runnable onShowRedAlertHud
    ) {
        this.ctx = ctx.getApplicationContext();
        this.vault = vault;
        this.sm = (SensorManager) this.ctx.getSystemService(Context.SENSOR_SERVICE);
        this.accel = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        this.gyro = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        this.onIntruderAlert = onIntruderAlert;
        this.onVerifyAndCaptureIntruder = onVerifyAndCaptureIntruder;
        this.onShowRedAlertHud = onShowRedAlertHud;
    }

    static File intruderPhotoFile(Context ctx) {
        return new File(ctx.getApplicationContext().getFilesDir(), "zoya_intruder_latest.jpg");
    }

    static File saveIntruderTimestampedPhoto(Context ctx, String b64) {
        if (b64 == null || b64.isBlank()) return null;
        try {
            byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
            if (bytes.length < 1000) return null;
            File latest = intruderPhotoFile(ctx);
            try (FileOutputStream fos = new FileOutputStream(latest)) {
                fos.write(bytes);
                fos.flush();
            }
            File dir = new File(ctx.getApplicationContext().getFilesDir(), "intruder_captures");
            if (!dir.exists()) dir.mkdirs();
            File stamped = new File(dir, "intruder_" + System.currentTimeMillis() + ".jpg");
            try (FileOutputStream fos2 = new FileOutputStream(stamped)) {
                fos2.write(bytes);
                fos2.flush();
            }
            return stamped;
        } catch (Exception e) {
            return null;
        }
    }

    static boolean saveIntruderJpegBase64(Context ctx, String b64) {
        return saveIntruderTimestampedPhoto(ctx, b64) != null;
    }

    boolean isArmed() {
        return armed;
    }

    String arm() {
        if (sm == null || accel == null) {
            return "Is phone mein accelerometer sensor nahi mila.";
        }
        armed = true;
        baselineReady = false;
        alarmRinging = false;
        alertCount = 0;
        armedAtMs = System.currentTimeMillis() + 4000L;
        acquireSleepSensorWakeLock();
        sm.unregisterListener(this);
        sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_UI);
        if (gyro != null) sm.registerListener(this, gyro, SensorManager.SENSOR_DELAY_UI);
        AbuzarBus.touchGuardActive = true;
        AbuzarBus.notifyListeners();

        boolean stealth = vault.touchGuardStealthMode();
        String camLbl = "both".equals(vault.touchGuardCameraMode())
            ? "Front + Back dono camera"
            : ("back".equals(vault.touchGuardCameraMode()) ? "Back camera" : "Front camera");
        String ownerHint = vault.hasFacePrint()
            ? "Aapka chehra pehchaan kar auto-disarm ho jayega; kisi aur ne chhua toh "
            : "Agar kisi ne phone chhua toh ";
        String modeDesc = stealth
            ? ("chupke se " + camLbl + " se photo save hokar aapko inform kar diya jayega (Stealth Mode).")
            : ("siren, red alert aur " + camLbl + " se photo capture ho jayegi (Siren Mode).");

        String msg = "🛡️ Owner-Aware Intruder Guard ON (" + vault.activeSpeakerName() + ")! 4 second mein phone rakh dijiye — " + ownerHint + modeDesc;
        AbuzarBus.log("sys", msg);
        return msg;
    }

    String disarm() {
        return disarmInternal(true);
    }

    String disarmSilentlyForOwner(int confPct) {
        String msg = "✅ Owner Face Verified (" + confPct + "% match) — Intruder Guard silently disarmed, welcome back " + vault.activeSpeakerName() + "!";
        disarmInternal(false);
        AbuzarBus.log("sys", msg);
        return msg;
    }

    private String disarmInternal(boolean logReport) {
        armed = false;
        baselineReady = false;
        alarmRinging = false;
        alertCount = 0;
        releaseSleepSensorWakeLock();
        if (sm != null) sm.unregisterListener(this);
        AbuzarBus.touchGuardActive = false;
        AbuzarBus.notifyListeners();
        if (!logReport) return "";
        int unread = ZoyaIntruderVault.unreportedCount(ctx);
        String msg = unread == 0
            ? ("🛡️ Intruder Guard OFF kar diya hai. Aapke phone ko kisi anjaan ne nahi chhua, " + vault.activeSpeakerName() + ".")
            : ("🚨 Intruder Guard OFF — Alert: " + unread + " unauthorized touch capture hua tha! Intruder Security Vault mein Front/Back photo dekhein.");
        AbuzarBus.log("sys", msg);
        return msg;
    }

    void triggerLoudSirenAndWarningIfNonStealth() {
        if (vault.touchGuardStealthMode()) return;
        alertCount++;
        alarmRinging = true;
        if (onShowRedAlertHud != null) main.post(onShowRedAlertHud);
        new Thread(this::playLoudSirenBurst, "zoya-siren").start();
        if (onIntruderAlert != null) {
            String spoken = alertCount <= 1
                ? "Yeh phone tumhare liye nahi hai, wapas rakh do! Maine front aur back camera se tumhari photo owner ke liye save kar li hai."
                : "Boss, phone abhi bhi kisi anjaan ke haath mein hai! Photo Security Vault mein save ho gayi hai.";
            main.postDelayed(() -> onIntruderAlert.accept(spoken), 1400L);
        }
    }

    void shutdown() {
        armed = false;
        alarmRinging = false;
        releaseSleepSensorWakeLock();
        if (sm != null) sm.unregisterListener(this);
        main.removeCallbacksAndMessages(null);
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        if (!armed || e == null || e.sensor == null) return;
        long now = System.currentTimeMillis();
        if (e.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            if (now < armedAtMs || !baselineReady) {
                baseX = e.values[0];
                baseY = e.values[1];
                baseZ = e.values[2];
                baselineReady = true;
                return;
            }
            float dx = Math.abs(e.values[0] - baseX);
            float dy = Math.abs(e.values[1] - baseY);
            float dz = Math.abs(e.values[2] - baseZ);
            if ((dx + dy + dz) > 2.9f && (now - lastTriggerMs) > 10_000L) {
                lastTriggerMs = now;
                fireVerificationPipeline();
            }
        } else if (e.sensor.getType() == Sensor.TYPE_GYROSCOPE && now >= armedAtMs) {
            float rotMag = Math.abs(e.values[0]) + Math.abs(e.values[1]) + Math.abs(e.values[2]);
            if (rotMag > 1.85f && (now - lastTriggerMs) > 10_000L) {
                lastTriggerMs = now;
                fireVerificationPipeline();
            }
        }
    }

    private synchronized void acquireSleepSensorWakeLock() {
        try {
            releaseSleepSensorWakeLock();
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                sleepSensorLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "neuropilot:touch_guard_sleep");
                sleepSensorLock.setReferenceCounted(false);
                // Keep touch sensors alive in Sleep Mode for up to 4 hours safely
                sleepSensorLock.acquire(4L * 3600L * 1000L);
            }
        } catch (Throwable ignored) {}
    }

    private synchronized void releaseSleepSensorWakeLock() {
        try {
            if (sleepSensorLock != null && sleepSensorLock.isHeld()) {
                sleepSensorLock.release();
            }
        } catch (Throwable ignored) {
        } finally {
            sleepSensorLock = null;
        }
    }

    private void fireVerificationPipeline() {
        if (onVerifyAndCaptureIntruder != null) {
            main.post(onVerifyAndCaptureIntruder);
        }
    }

    private void playLoudSirenBurst() {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                int max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
                am.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(1, (int) (max * 0.90)), 0);
            }
            Vibrator vib = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            if (vib != null && vib.hasVibrator() && Build.VERSION.SDK_INT >= 26) {
                vib.vibrate(VibrationEffect.createOneShot(900L, VibrationEffect.DEFAULT_AMPLITUDE));
            }
            ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_ALARM, 100);
            for (int i = 0; i < 4 && alarmRinging; i++) {
                tg.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 360);
                try { Thread.sleep(430L); } catch (Exception ignored) {}
            }
            tg.release();
        } catch (Throwable ignored) {}
        alarmRinging = false;
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
