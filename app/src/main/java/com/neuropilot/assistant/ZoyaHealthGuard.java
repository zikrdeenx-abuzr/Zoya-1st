package com.neuropilot.assistant;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Build;
import android.provider.Settings;
import java.io.File;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

final class ZoyaHealthGuard {
    private static volatile boolean installed = false;
    private static final String CRASH_FILE = "zoya_last_crash.txt";

    private ZoyaHealthGuard() {}

    static synchronized void install(Context ctx) {
        if (installed) return;
        installed = true;
        Context app = ctx.getApplicationContext();
        Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                SharedPreferences sp = app.getSharedPreferences("zoya_health_v107", Context.MODE_PRIVATE);
                String stamp = new SimpleDateFormat("dd MMM yyyy h:mm:ss a", Locale.US).format(new Date());
                String summary = stamp + " | " + t.getName() + " | " + e.getClass().getSimpleName() + ": " + (e.getMessage() == null ? "" : e.getMessage());
                if (summary.length() > 300) summary = summary.substring(0, 300);
                sp.edit().putString("last_crash", summary).putBoolean("crash_unread", true).commit();

                StringWriter sw = new StringWriter();
                PrintWriter pw = new PrintWriter(sw);
                pw.println("NeuroPilot Zoya Crash Report");
                pw.println("Time: " + stamp);
                pw.println("Version: " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")");
                pw.println("Device: " + Build.MANUFACTURER + " " + Build.MODEL + " (API " + Build.VERSION.SDK_INT + ")");
                pw.println("Thread: " + t.getName());
                pw.println("--- STACK TRACE ---");
                e.printStackTrace(pw);
                pw.flush();
                String fullTrace = sw.toString();
                if (fullTrace.length() > 4200) fullTrace = fullTrace.substring(0, 4200) + "\n...(truncated)";
                File f = new File(app.getFilesDir(), CRASH_FILE);
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(f)) {
                    fos.write(fullTrace.getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                }
            } catch (Throwable ignored) {}
            if (prev != null) prev.uncaughtException(t, e);
        });
    }

    static String lastCrash(Context ctx) {
        return ctx.getApplicationContext()
            .getSharedPreferences("zoya_health_v107", Context.MODE_PRIVATE)
            .getString("last_crash", "");
    }

    static String readFullCrashTrace(Context ctx) {
        try {
            File f = new File(ctx.getApplicationContext().getFilesDir(), CRASH_FILE);
            if (f.isFile() && f.length() > 0L) {
                try (java.io.FileInputStream fis = new java.io.FileInputStream(f)) {
                    byte[] data = new byte[(int) Math.min(8192L, f.length())];
                    int n = fis.read(data);
                    if (n > 0) return new String(data, 0, n, StandardCharsets.UTF_8);
                }
            }
        } catch (Throwable ignored) {}
        return lastCrash(ctx);
    }

    static String consumeUnreadCrashNotice(Context ctx) {
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences("zoya_health_v107", Context.MODE_PRIVATE);
        if (!sp.getBoolean("crash_unread", false)) return "";
        sp.edit().putBoolean("crash_unread", false).apply();
        return sp.getString("last_crash", "");
    }

    static void clearLastCrash(Context ctx) {
        ctx.getApplicationContext()
            .getSharedPreferences("zoya_health_v107", Context.MODE_PRIVATE)
            .edit().remove("last_crash").putBoolean("crash_unread", false).apply();
        try {
            File f = new File(ctx.getApplicationContext().getFilesDir(), CRASH_FILE);
            if (f.exists()) f.delete();
        } catch (Throwable ignored) {}
    }

    static String buildHealthReport(Context ctx, AbuzarVault vault) {
        StringBuilder sb = new StringBuilder();
        sb.append("🛡️ NEUROPILOT ZOYA HEALTH CHECK (v").append(BuildConfig.VERSION_NAME).append(" · #").append(BuildConfig.VERSION_CODE).append(")\n");
        sb.append("• Human Social Awareness: ").append(vault.socialAwarenessEnabled() ? "✅ ON (3-Layer Guard)" : "⚪ OFF").append("\n");
        sb.append("• Destructive Safety Gate: ").append(vault.safetyGateEnabled() ? "✅ ON (18s Confirm)" : "⚪ OFF").append("\n");
        sb.append("• Earbuds Msg Reader: ").append(vault.earbudsMessageReaderEnabled() ? "✅ ON (Private BT)" : "⚪ OFF").append("\n");
        sb.append("• Saved Custom Skills: ").append(ZoyaSkillForgeEngine.listSkills(ctx).size()).append(" auto-runnable\n");
        sb.append("• SAF Granted Folders: ").append(vault.safFolderUris().size()).append(" full-access folder(s)\n");
        sb.append("• Android Control (Accessibility): ").append(ZoyaAccessibilityService.isConnected() ? "✅ Connected" : (vault.wasAccessibilityEverEnabled() ? "⚠️ KILLED BY OS (Tap to Re-Enable!)" : "⚠️ OFF")).append("\n");
        sb.append("• Shizuku Hardware Bridge: ").append(ZoyaShizukuBridge.isReady() ? "✅ ACTIVE (UID 2000)" : "⚪ Optional (Zero-Shizuku Brain Active)").append("\n");
        sb.append("• Voice Engine: ").append(vault.activeVoiceProviderLabel()).append("\n");
        sb.append("• Home TV Link: ").append(AbuzarBus.tvConnected ? ("🟢 Connected (" + AbuzarBus.tvConnectedName + ")") : "⚪ Standby").append("\n");
        sb.append("• Background Service: ").append(AbuzarBus.serviceRunning ? "✅ Running" : "⏹ Stopped").append("\n");
        sb.append("• Overlay Permission: ").append(Settings.canDrawOverlays(ctx) ? "✅ Allowed" : "⚠️ OFF").append("\n");
        sb.append("• Network: ").append(AbuzarNet.isOnline(ctx) ? "✅ Online" : "📴 Offline").append("\n");

        ActivityManager am = ctx.getSystemService(ActivityManager.class);
        if (am != null) {
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            long freeMb = mi.availMem / (1024L * 1024L);
            long totalMb = mi.totalMem / (1024L * 1024L);
            sb.append("• Phone RAM: ").append(freeMb).append(" MB free / ").append(totalMb).append(" MB\n");
        }

        try {
            Intent bi = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bi != null) {
                int lv = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int sc = bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                float temp = bi.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
                int pct = (lv >= 0 && sc > 0) ? Math.round((lv * 100f) / sc) : -1;
                sb.append("• Battery & Temp: ").append(pct).append("% · ").append(String.format(Locale.US, "%.1f°C", temp)).append("\n");
            }
        } catch (Exception ignored) {}

        sb.append(ZoyaRoboticsCore.buildRoboticsTelemetryReport(ctx));
        sb.append("\n🧠 MULTI-BRAIN & STORAGE:\n").append(vault.brainStatusSummary());

        String crash = lastCrash(ctx);
        sb.append("\n\n🩺 Crash Guard: ").append(crash.isEmpty() ? "✅ No crashes recorded" : ("⚠️ Last: " + crash));
        return sb.toString();
    }
}
