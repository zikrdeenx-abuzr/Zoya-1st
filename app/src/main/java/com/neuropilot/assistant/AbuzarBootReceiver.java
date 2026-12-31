package com.neuropilot.assistant;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

public final class AbuzarBootReceiver extends BroadcastReceiver {
    @SuppressLint("MissingPermission")
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        AbuzarVault vault = new AbuzarVault(ctx);
        if (!vault.autoStart()) return;
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        try {
            String ch = "neuropilot_abuzar_boot";
            NotificationManager nm = ctx.getSystemService(NotificationManager.class);
            if (nm == null) return;
            nm.createNotificationChannel(new NotificationChannel(ch, "NeuroPilot Zoya started", NotificationManager.IMPORTANCE_HIGH));
            Intent launch = new Intent(ctx, AbuzarHubActivity.class)
                .putExtra("auto", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent open = PendingIntent.getActivity(ctx, 2, launch, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n = new Notification.Builder(ctx, ch)
                .setContentTitle("NeuroPilot Zoya is ready")
                .setContentText("Tap to restart the background AI")
                .setSmallIcon(R.drawable.pilot_icon)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
            nm.notify(402, n);
        } catch (Exception ignored) {}
    }
}
