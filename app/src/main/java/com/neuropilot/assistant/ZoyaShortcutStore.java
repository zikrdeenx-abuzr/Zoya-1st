package com.neuropilot.assistant;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

final class ZoyaShortcutStore {
    private final Context ctx;
    private final AbuzarVault vault;
    private final Consumer<String> speaker;
    private final ZoyaDeviceController deviceCtrl;
    private final ZoyaDeepResearch research;
    private final ZoyaNavSosEngine navSos;
    private final BiConsumer<Integer, String> timerScheduler;

    ZoyaShortcutStore(
        Context ctx,
        AbuzarVault vault,
        Consumer<String> speaker,
        ZoyaDeviceController deviceCtrl,
        ZoyaDeepResearch research,
        ZoyaNavSosEngine navSos,
        BiConsumer<Integer, String> timerScheduler
    ) {
        this.ctx = ctx.getApplicationContext();
        this.vault = vault;
        this.speaker = speaker;
        this.deviceCtrl = deviceCtrl;
        this.research = research;
        this.navSos = navSos;
        this.timerScheduler = timerScheduler;
    }

    static String defaultShortcutsText() {
        return "gaming mode => routine:sleep\n"
            + "editing mode => routine:study\n"
            + "chai break => timer:10";
    }

    private Map<String, String> loadMap() {
        Map<String, String> map = new LinkedHashMap<>();
        String raw = vault.customShortcuts();
        if (raw.isBlank()) raw = defaultShortcutsText();
        for (String line : raw.split("\n")) {
            String trimmed = line.trim();
            int sep = trimmed.indexOf("=>");
            if (sep <= 0) continue;
            String k = trimmed.substring(0, sep).trim().toLowerCase(Locale.ROOT);
            String v = trimmed.substring(sep + 2).trim();
            if (!k.isEmpty() && !v.isEmpty()) map.put(k, v);
        }
        return map;
    }

    boolean handle(String raw) {
        if (raw == null) return false;
        String low = raw.trim().toLowerCase(Locale.ROOT);
        Map<String, String> map = loadMap();
        for (Map.Entry<String, String> entry : map.entrySet()) {
            if (low.equals(entry.getKey()) || low.contains(entry.getKey())) {
                AbuzarBus.log("me", raw);
                executeAction(entry.getKey(), entry.getValue());
                return true;
            }
        }
        return false;
    }

    private void executeAction(String trigger, String action) {
        String low = action.toLowerCase(Locale.ROOT);
        if (low.startsWith("routine:")) {
            String mode = low.substring(8).trim();
            if (mode.equals("study") && deviceCtrl != null) deviceCtrl.activateStudyMode();
            else if (mode.equals("sleep") && deviceCtrl != null) deviceCtrl.activateSleepMode();
            else if (deviceCtrl != null) deviceCtrl.activateNormalMode();
            return;
        }
        if (low.startsWith("timer:")) {
            try {
                int mins = Math.max(1, Integer.parseInt(low.substring(6).trim()));
                timerScheduler.accept(mins * 60, trigger);
                String ans = trigger + " shortcut active: " + mins + " minute timer start ho gaya hai.";
                AbuzarBus.log("ai", ans);
                speaker.accept(ans);
            } catch (Exception ignored) {}
            return;
        }
        if (low.startsWith("open:")) {
            String pkg = action.substring(5).trim();
            PackageManager pm = ctx.getPackageManager();
            Intent launch = pm.getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { ctx.startActivity(launch); } catch (Exception ignored) {}
                String ans = trigger + " shortcut chala diya hai, " + vault.activeSpeakerName() + ".";
                AbuzarBus.log("ai", ans);
                speaker.accept(ans);
            } else {
                String ans = "App package nahi mila: " + pkg;
                AbuzarBus.log("ai", ans);
                speaker.accept(ans);
            }
            return;
        }
        if (low.startsWith("research:") && research != null) {
            research.runResearch(action.substring(9).trim());
            return;
        }
        if (low.startsWith("maps:") && navSos != null) {
            navSos.launchMapsNavigation(action.substring(5).trim());
            return;
        }
        String spoken = low.startsWith("speak:") ? action.substring(6).trim() : action;
        AbuzarBus.log("ai", spoken);
        speaker.accept(spoken);
    }
}
