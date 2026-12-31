package com.neuropilot.assistant;

import android.content.Context;
import android.media.AudioManager;
import android.os.SystemClock;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

final class ZoyaMacroEngine {
    private ZoyaMacroEngine() {}

    static String detectMacroCommand(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String low = raw.trim().toLowerCase(Locale.ROOT);
        if (low.contains("night macro") || low.contains("night routine") || low.contains("sone ka routine") || low.contains("good night routine")) {
            return "night_mode";
        }
        if (low.contains("focus macro") || low.contains("focus routine") || low.contains("study routine") || low.contains("deep focus mode")) {
            return "focus_mode";
        }
        if (low.contains("gaming macro") || low.contains("gaming routine") || low.contains("game mode on") || low.contains("pro gaming mode")) {
            return "gaming_mode";
        }
        if (low.contains("battery emergency") || low.contains("ultra save macro") || low.contains("low battery routine")) {
            return "battery_emergency";
        }
        if (low.contains("stark briefing") || low.contains("jarvis briefing") || low.contains("ultron briefing") || low.contains("morning macro") || low.contains("full executive brief")) {
            return "morning_brief";
        }
        if (low.contains("sos macro") || low.contains("emergency macro") || low.contains("full sos")) {
            return "sos_full";
        }
        return null;
    }

    static String executeMacro(
        Context ctx,
        AbuzarVault vault,
        ZoyaDeviceController dev,
        ZoyaNavSosEngine navSos,
        Consumer<Boolean> torchSetter,
        BiConsumer<Integer, String> timerSetter,
        String rawMacro
    ) {
        long t0 = SystemClock.elapsedRealtime();
        String m = rawMacro == null ? "" : rawMacro.trim().toLowerCase(Locale.ROOT);
        String name = vault.activeSpeakerName();
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);

        if (m.contains("night") || m.contains("sleep")) {
            if (torchSetter != null) { try { torchSetter.accept(false); } catch (Exception ignored) {} }
            setMusicVolFraction(am, 0.22);
            ZoyaEmotionCore.setLiveMood(vault, ZoyaEmotionCore.MOOD_LATE_NIGHT, "Night Macro");
            if (dev != null) dev.openPhoneSettingDirect("eye_comfort", "on");
            String alarmNote = dev != null ? dev.setAlarmDirect(6, 30, "Morning Wakeup") : "";
            AbuzarBus.logTaskStep("Night Routine: Torch OFF · Vol 22% · Eye Comfort · 6:30 AM Alarm", SystemClock.elapsedRealtime() - t0, true);
            String out = "🌙 Night Routine Complete (" + name + "): Flashlight OFF, Media Volume soft (22%), Eye Comfort ON, Late-Night mood ON. " + alarmNote;
            AbuzarBus.log("sys", out);
            return out;
        }

        if (m.contains("focus") || m.contains("study")) {
            setMusicVolFraction(am, 0.28);
            ZoyaEmotionCore.setLiveMood(vault, ZoyaEmotionCore.MOOD_FOCUSED, "Focus Macro");
            if (timerSetter != null) timerSetter.accept(45 * 60, "Deep Focus 45m");
            if (dev != null) dev.openPhoneSettingDirect("dnd", "on");
            AbuzarBus.logTaskStep("Deep Focus Routine: 45m Timer · Vol 28% · DND Armed", SystemClock.elapsedRealtime() - t0, true);
            String out = "📚 Deep Focus Routine ON (" + name + "): 45-minute Focus Timer started, Volume balanced, DND & Focused Mode active!";
            AbuzarBus.log("sys", out);
            return out;
        }

        if (m.contains("gaming") || m.contains("game")) {
            setMusicVolFraction(am, 0.72);
            if (dev != null) dev.openPhoneSettingDirect("120hz refresh rate", "select");
            AbuzarBus.logTaskStep("OnePlus 11R Gaming Macro: 120Hz High Refresh · Vol 72%", SystemClock.elapsedRealtime() - t0, true);
            String out = "🎮 OnePlus 11R Gaming Mode ON (" + name + "): 120Hz High Refresh Rate trigger & Media Volume 72% set!";
            AbuzarBus.log("sys", out);
            return out;
        }

        if (m.contains("battery") || m.contains("ultra save")) {
            if (torchSetter != null) { try { torchSetter.accept(false); } catch (Exception ignored) {} }
            AbuzarBus.coolModeActive = true;
            if (dev != null) dev.openPhoneSettingDirect("battery_saver", "on");
            AbuzarBus.logTaskStep("Battery Emergency Macro: Cool Mode ON · Torch OFF · Power Saver", SystemClock.elapsedRealtime() - t0, true);
            String out = "🔋 Battery Emergency Macro ON (" + name + "): Cool GPU Mode ON, Torch OFF, Power Saving Mode activated!";
            AbuzarBus.log("sys", out);
            return out;
        }

        if (m.contains("sos") || m.contains("emergency")) {
            if (torchSetter != null) { try { torchSetter.accept(true); } catch (Exception ignored) {} }
            if (navSos != null) navSos.triggerSos();
            AbuzarBus.logTaskStep("Emergency SOS Macro: Torch ON · GPS & Alert Triggered", SystemClock.elapsedRealtime() - t0, true);
            String out = "🚨 Full Emergency SOS Macro Activated: Flashlight ON, Live GPS fetched aur emergency contact alert trigger kar diya gaya hai.";
            AbuzarBus.log("sys", out);
            return out;
        }

        StringBuilder sb = new StringBuilder();
        sb.append("🌅 Executive Stark Briefing for ").append(name).append(": ");
        if (dev != null) sb.append(dev.readDeviceStatus()).append(" ");
        sb.append(ZoyaProAgentEngine.listUpcomingMeetings(ctx, 2)).append(" ");
        if (AbuzarNet.isOnline(ctx) && !vault.youtubeApiKey().isBlank() && !vault.youtubeChannelHandle().isBlank()) {
            sb.append(ZoyaProAgentEngine.fetchYouTubeChannelStats(ctx, vault, "")).append(" ");
        }
        AbuzarBus.logTaskStep("Executive Stark Briefing Compiled", SystemClock.elapsedRealtime() - t0, true);
        String finalRep = sb.toString().trim();
        AbuzarBus.log("sys", finalRep);
        return finalRep;
    }

    private static void setMusicVolFraction(AudioManager am, double frac) {
        if (am == null) return;
        try {
            int maxM = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(1, (int) (maxM * frac)), 0);
        } catch (Throwable ignored) {}
    }
}
