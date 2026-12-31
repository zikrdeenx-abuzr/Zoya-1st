package com.neuropilot.assistant;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import java.util.concurrent.TimeUnit;

public final class ZoyaKeepAliveWorker extends Worker {
    private static final String UNIQUE_NAME = "zoya_24h_watchdog_v120";

    public ZoyaKeepAliveWorker(Context context, WorkerParameters params) {
        super(context, params);
    }

    static void schedule(Context ctx) {
        try {
            PeriodicWorkRequest req = new PeriodicWorkRequest.Builder(ZoyaKeepAliveWorker.class, 15, TimeUnit.MINUTES).build();
            WorkManager.getInstance(ctx.getApplicationContext()).enqueueUniquePeriodicWork(
                UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            );
        } catch (Throwable ignored) {}
    }

    static void cancel(Context ctx) {
        try {
            WorkManager.getInstance(ctx.getApplicationContext()).cancelUniqueWork(UNIQUE_NAME);
        } catch (Throwable ignored) {}
    }

    @Override
    public Result doWork() {
        Context app = getApplicationContext();
        AbuzarVault vault = new AbuzarVault(app);
        if (vault.autoStart() && !AbuzarBus.serviceRunning) {
            Intent i = new Intent(app, AbuzarBackgroundService.class).setAction(AbuzarBackgroundService.ACTION_START);
            boolean started = ZoyaSafeUtil.startForegroundServiceSafe(app, i);
            if (!started) {
                postRevivePromptNotification(app);
            }
        }
        return Result.success();
    }

    @SuppressLint("MissingPermission")
    private static void postRevivePromptNotification(Context app) {
        try {
            if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                return;
            }
            NotificationManager nm = app.getSystemService(NotificationManager.class);
            if (nm == null) return;
            String ch = "neuropilot_abuzar_boot";
            nm.createNotificationChannel(new NotificationChannel(ch, "NeuroPilot Zoya Recovery", NotificationManager.IMPORTANCE_DEFAULT));
            Intent launch = new Intent(app, AbuzarHubActivity.class)
                .putExtra("auto", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent open = PendingIntent.getActivity(app, 412, launch, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n = new Notification.Builder(app, ch)
                .setContentTitle("NeuroPilot Zoya paused by Android")
                .setContentText("Tap to restore 24/7 background voice & automation")
                .setSmallIcon(R.drawable.pilot_icon)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
            nm.notify(412, n);
        } catch (Throwable ignored) {}
    }
}
