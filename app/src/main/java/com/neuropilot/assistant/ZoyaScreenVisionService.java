package com.neuropilot.assistant;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.util.DisplayMetrics;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ZoyaScreenVisionService extends Service {
    static final String ACTION_START = "np.v105.SCREEN_VISION_START";
    static final String ACTION_STOP = "np.v105.SCREEN_VISION_STOP";
    static final String EXTRA_GRANT = "grant_intent";

    private static volatile boolean active = false;
    private static volatile String latestJpegB64 = "";
    private static volatile long latestFrameMs = 0L;
    private static volatile boolean protectedScreenDetected = false;
    private static volatile String protectedScreenReason = "";

    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile boolean encoding = false;
    private volatile long lastCaptureMs = 0L;

    static boolean isActive() {
        return active;
    }

    static boolean isProtectedScreenDetected() {
        return protectedScreenDetected;
    }

    static String protectedScreenReason() {
        return protectedScreenReason;
    }

    static void markProtectedScreen(String reason) {
        protectedScreenDetected = true;
        protectedScreenReason = reason == null ? "Protected banking/UPI screen active" : reason;
        latestJpegB64 = "";
    }

    static Bitmap latestScreenBitmapCopy() {
        String b64 = latestScreenBase64();
        if (b64 == null || b64.isEmpty()) return null;
        try {
            byte[] raw = Base64.decode(b64, Base64.DEFAULT);
            return android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.length);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static String latestScreenBase64() {
        if (!active || protectedScreenDetected) return "";
        if (SystemClock.elapsedRealtime() - latestFrameMs > 15000L) return latestJpegB64;
        return latestJpegB64;
    }

    private static boolean isUniformBlackFrame(Bitmap bmp) {
        if (bmp == null || bmp.getWidth() < 16 || bmp.getHeight() < 16) return true;
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        int samples = 0;
        long lumaSum = 0L;
        int maxLuma = 0;
        for (int gy = 1; gy <= 9; gy++) {
            int py = (h * gy) / 10;
            for (int gx = 1; gx <= 9; gx++) {
                int px = (w * gx) / 10;
                int c = bmp.getPixel(px, py);
                int r = (c >> 16) & 0xFF;
                int g = (c >> 8) & 0xFF;
                int b = c & 0xFF;
                int luma = (r * 3 + g * 6 + b) / 10;
                lumaSum += luma;
                if (luma > maxLuma) maxLuma = luma;
                samples++;
            }
        }
        double mean = samples == 0 ? 0.0 : (lumaSum / (double) samples);
        return mean < 3.5 && maxLuma < 14;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String act = intent == null ? ACTION_STOP : intent.getAction();
        if (ACTION_STOP.equals(act)) {
            stopVision();
            return START_NOT_STICKY;
        }
        if (active) return START_STICKY;

        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.createNotificationChannel(new NotificationChannel("zoya_screen_vis", "Zoya Live Screen Vision", NotificationManager.IMPORTANCE_LOW));
            }
            PendingIntent stopPi = PendingIntent.getService(
                this, 105,
                new Intent(this, ZoyaScreenVisionService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
            );
            Notification note = new Notification.Builder(this, "zoya_screen_vis")
                .setSmallIcon(R.drawable.pilot_icon)
                .setContentTitle("NeuroPilot Zoya · Live Screen Vision ON")
                .setContentText("Zoya aapki screen live dekh sakti hai (charts, reels, code)")
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Stop Screen Vision", stopPi).build())
                .build();

            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(915, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            } else {
                startForeground(915, note);
            }

            @SuppressWarnings("deprecation")
            Intent grant = intent.getParcelableExtra(EXTRA_GRANT);
            MediaProjectionManager mpm = getSystemService(MediaProjectionManager.class);
            if (grant == null || mpm == null) {
                stopVision();
                return START_NOT_STICKY;
            }
            projection = mpm.getMediaProjection(Activity.RESULT_OK, grant);
            if (projection == null) {
                stopVision();
                return START_NOT_STICKY;
            }
            projection.registerCallback(new MediaProjection.Callback() {
                @Override public void onStop() { stopVision(); }
            }, main);

            DisplayMetrics dm = getResources().getDisplayMetrics();
            int rawW = Math.max(360, dm.widthPixels);
            int rawH = Math.max(640, dm.heightPixels);
            double scale = Math.min(1.0, 768.0 / Math.max(rawW, rawH));
            int w = Math.max(240, ((int) (rawW * scale)) & ~1);
            int h = Math.max(320, ((int) (rawH * scale)) & ~1);

            imageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2);
            imageReader.setOnImageAvailableListener(r -> onFrameAvailable(r, w, h), main);

            virtualDisplay = projection.createVirtualDisplay(
                "ZoyaLiveScreenVision",
                w, h, dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader.getSurface(),
                null,
                main
            );
            active = true;
            AbuzarBus.screenVisionActive = true;
            AbuzarBus.log("sys", "👁️ Live Screen Vision ON — Ab Zoya/ULTRON aapki screen par charts, reels, photos aur code live dekh sakte hain.");
            AbuzarBus.notifyListeners();
        } catch (Exception e) {
            AbuzarBus.log("sys", "Screen Vision start nahi ho paayi: " + e.getMessage());
            stopVision();
        }
        return START_NOT_STICKY;
    }

    private void onFrameAvailable(ImageReader reader, int w, int h) {
        Image img = null;
        try {
            img = reader.acquireLatestImage();
            if (img == null || !active || encoding) return;
            long now = SystemClock.elapsedRealtime();
            if (now - lastCaptureMs < 1500L) return;
            Image.Plane plane = img.getPlanes()[0];
            int pixelStride = plane.getPixelStride();
            int rowStride = plane.getRowStride();
            if (pixelStride != 4) return;
            int rowWidth = rowStride / pixelStride;
            if (rowWidth < w || rowWidth > w + 512) return;
            Bitmap padded = Bitmap.createBitmap(rowWidth, h, Bitmap.Config.ARGB_8888);
            padded.copyPixelsFromBuffer(plane.getBuffer());
            Bitmap cropped = rowWidth == w ? padded : Bitmap.createBitmap(padded, 0, 0, w, h);
            if (cropped != padded) padded.recycle();

            encoding = true;
            lastCaptureMs = now;
            worker.execute(() -> {
                try {
                    if (isUniformBlackFrame(cropped)) {
                        if (!protectedScreenDetected) {
                            protectedScreenDetected = true;
                            protectedScreenReason = "Protected screen (FLAG_SECURE / black frame) detected. OCR stopped; use official Secure UPI Pay.";
                            latestJpegB64 = "";
                            AbuzarBus.log("sys", "Protected screen detected — screen capture/OCR paused. Use official Secure UPI Pay.");
                        }
                        return;
                    }
                    protectedScreenDetected = false;
                    protectedScreenReason = "";
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    cropped.compress(Bitmap.CompressFormat.JPEG, 70, out);
                    latestJpegB64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
                    latestFrameMs = SystemClock.elapsedRealtime();
                } catch (Exception ignored) {
                } finally {
                    try { cropped.recycle(); } catch (Exception ignored) {}
                    encoding = false;
                }
            });
        } catch (Exception ignored) {
        } finally {
            if (img != null) {
                try { img.close(); } catch (Exception ignored) {}
            }
        }
    }

    private void stopVision() {
        active = false;
        latestJpegB64 = "";
        latestFrameMs = 0L;
        protectedScreenDetected = false;
        protectedScreenReason = "";
        AbuzarBus.screenVisionActive = false;
        try { if (virtualDisplay != null) { virtualDisplay.release(); virtualDisplay = null; } } catch (Exception ignored) {}
        try { if (imageReader != null) { imageReader.close(); imageReader = null; } } catch (Exception ignored) {}
        try { if (projection != null) { projection.stop(); projection = null; } } catch (Exception ignored) {}
        try { stopForeground(STOP_FOREGROUND_REMOVE); } catch (Exception ignored) {}
        AbuzarBus.notifyListeners();
        stopSelf();
    }

    @Override
    public void onDestroy() {
        stopVision();
        worker.shutdownNow();
        super.onDestroy();
    }
}
