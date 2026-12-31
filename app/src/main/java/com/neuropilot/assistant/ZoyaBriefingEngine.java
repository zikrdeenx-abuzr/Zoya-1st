package com.neuropilot.assistant;

import android.content.Context;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

final class ZoyaBriefingEngine {
    private final Context ctx;
    private final AbuzarVault vault;
    private final AbuzarBrainApi brainApi;
    private final ZoyaDeviceController deviceCtrl;
    private final Consumer<String> speaker;
    private final Runnable onFinishIdle;
    private final ExecutorService exec = Executors.newSingleThreadExecutor();

    ZoyaBriefingEngine(
        Context ctx,
        AbuzarVault vault,
        AbuzarBrainApi brainApi,
        ZoyaDeviceController deviceCtrl,
        Consumer<String> speaker,
        Runnable onFinishIdle
    ) {
        this.ctx = ctx.getApplicationContext();
        this.vault = vault;
        this.brainApi = brainApi;
        this.deviceCtrl = deviceCtrl;
        this.speaker = speaker;
        this.onFinishIdle = onFinishIdle;
    }

    boolean handle(String raw) {
        if (raw == null) return false;
        String low = raw.trim().toLowerCase(Locale.ROOT);
        if (low.contains("good morning") || low.contains("morning brief") || low.contains("daily brief") || low.contains("aaj ka update") || low.contains("subah ka update")) {
            AbuzarBus.log("me", raw);
            runBriefing();
            return true;
        }
        return false;
    }

    void runBriefing() {
        AbuzarBus.update(AbuzarBus.OrbState.THINK, "Preparing Executive Briefing…");
        exec.execute(() -> {
            try {
                int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
                String greet = hour < 12 ? "Good morning" : (hour < 17 ? "Good afternoon" : (hour < 21 ? "Good evening" : "Hello"));
                String dateStr = new SimpleDateFormat("EEEE, d MMMM, h:mm a", Locale.US).format(new Date());

                StringBuilder sb = new StringBuilder();
                sb.append(greet).append(" ").append(vault.activeSpeakerName()).append("! Aaj ").append(dateStr).append(" hai. ");
                if (deviceCtrl != null) sb.append(deviceCtrl.readDeviceStatus()).append(" ");

                try {
                    ZoyaDeenIbadahEngine.PrayerSchedule ps = ZoyaDeenIbadahEngine.computeToday(vault.savedLat(), vault.savedLon(), vault.hanafiAsr());
                    if (ps != null && ps.nextName() != null && !ps.nextName().isEmpty()) {
                        sb.append("Agli Namaz ").append(ps.nextName()).append(" ").append(ps.nextTime()).append(" par hai. ");
                    }
                } catch (Throwable ignored) {}

                try {
                    String meets = ZoyaProAgentEngine.listUpcomingMeetings(ctx, 1);
                    if (meets != null && meets.startsWith("Upcoming Meetings")) {
                        sb.append(meets).append(". ");
                    }
                } catch (Throwable ignored) {}

                if (AbuzarBus.tvConnected) {
                    sb.append("Home TV (").append(AbuzarBus.tvConnectedName).append(") Wi-Fi par connected hai. ");
                }

                int habits = ZoyaLifeTrackerDb.get(ctx).habitCount();
                int kcal = ZoyaCalorieTracker.todayTotal(vault);
                if (habits > 0 || kcal > 0) {
                    sb.append("Tracker: ").append(habits).append(" active habits, ").append(kcal).append(" kcal logged aaj. ");
                }

                MessageListener ml = MessageListener.current();
                if (ml != null) {
                    List<MessageListener.Item> msgs = ml.items();
                    if (msgs != null && !msgs.isEmpty()) {
                        sb.append("Aapke paas ").append(msgs.size()).append(" unread messages hain, latest ").append(msgs.get(0).sender()).append(" se hai. ");
                    }
                }

                List<String> notes = vault.notes();
                if (!notes.isEmpty()) {
                    sb.append("Top saved reminders: ");
                    int start = Math.max(0, notes.size() - 3);
                    for (int i = start; i < notes.size(); i++) {
                        sb.append(notes.get(i)).append(". ");
                    }
                }

                if (AbuzarNet.isOnline(ctx) && vault.hasAnyAiKey()) {
                    String sys = "You are Zoya, a warm sharp Hinglish executive AI companion. Give a crisp 2-sentence day energy tip and one focused action recommendation in natural Hinglish without markdown or emojis.";
                    AbuzarBrainApi.Reply r = brainApi.generateWithSystem(sys, "Give today's fresh motivating daily energy tip for " + vault.activeSpeakerName() + ".", null, false, 150, 0.45, false);
                    if (r.ok() && r.text() != null) sb.append(r.text().replaceAll("[*_#`]", "").trim());
                } else {
                    sb.append("Aaj ka din shandaar jaaye, main hamesha aapke saath hoon.");
                }

                String out = sb.toString().trim();
                AbuzarBus.log("ai", "☀ EXECUTIVE DAILY BRIEFING\n" + out);
                speaker.accept(out);
            } catch (Throwable e) {
                AbuzarBus.log("sys", "Briefing error: " + e.getMessage());
                onFinishIdle.run();
            }
        });
    }

    void shutdown() {
        exec.shutdownNow();
    }
}
