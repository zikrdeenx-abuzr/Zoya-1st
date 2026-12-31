package com.neuropilot.assistant;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.SystemClock;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.view.KeyEvent;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ZoyaDeviceController {
    private static final Pattern ALARM_P = Pattern.compile("(?:alarm|alaram|uthana|jagana).*?(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|baje|subah|raat|shaam)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern VOL_NUM_P = Pattern.compile("(?:volume|awaz|sound)\\s*(?:ko\\s*)?(\\d{1,3})\\s*%?", Pattern.CASE_INSENSITIVE);

    private final Context ctx;
    private final AbuzarVault vault;
    private final Consumer<String> speaker;
    private final Consumer<Boolean> flashCtrl;
    private final BiConsumer<Integer, String> timerScheduler;

    ZoyaDeviceController(
        Context ctx,
        AbuzarVault vault,
        Consumer<String> speaker,
        Consumer<Boolean> flashCtrl,
        BiConsumer<Integer, String> timerScheduler
    ) {
        this.ctx = ctx.getApplicationContext();
        this.vault = vault;
        this.speaker = speaker;
        this.flashCtrl = flashCtrl;
        this.timerScheduler = timerScheduler;
    }

    private void reply(String text) {
        AbuzarBus.log("ai", text);
        speaker.accept(text);
    }

    void activateStudyMode() {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
            try {
                int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(1, (int) (max * 0.25f)), 0);
                am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
            } catch (RuntimeException ignored) {}
        }
        timerScheduler.accept(25 * 60, "25 min Study Pomodoro");
        reply(vault.activeSpeakerName() + ", Study aur Coding Mode ON kar diya hai. Phone vibrate par set hai aur 25 minute ka Pomodoro focus timer start ho gaya hai.");
    }

    void activateSleepMode() {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
            try {
                int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(1, (int) (max * 0.15f)), 0);
                am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
            } catch (RuntimeException ignored) {}
        }
        try { flashCtrl.accept(false); } catch (Exception ignored) {}
        reply(vault.activeSpeakerName() + ", Night Sleep Mode ON ho gaya hai. Volume low aur phone silent-vibrate par hai. Good night!");
    }

    void activateNormalMode() {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
            try {
                am.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
                int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(1, (int) (max * 0.65f)), 0);
            } catch (RuntimeException ignored) {}
        }
        reply(vault.activeSpeakerName() + ", Normal Mode restore kar diya hai. Ringer aur media volume balanced set hain.");
    }

    void openSmartDevices(boolean preferCast) {
        String action = preferCast ? Settings.ACTION_CAST_SETTINGS : Settings.ACTION_BLUETOOTH_SETTINGS;
        Intent intent = new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(intent);
            reply(preferCast
                ? "Smart TV aur Wireless Cast screen khol di hai, " + vault.activeSpeakerName() + ". Apna TV select kar lijiye."
                : "Bluetooth devices panel khol diya hai, " + vault.activeSpeakerName() + ". Apna speaker, earbuds ya smartwatch connect kar lijiye.");
        } catch (Exception e) {
            try {
                ctx.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                reply("Device settings khol di hain.");
            } catch (Exception ignored) {
                reply("Settings open nahi ho paayi.");
            }
        }
    }

    String readDeviceStatus() {
        IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        Intent st = ctx.registerReceiver(null, f);
        int pct = -1;
        boolean charging = false;
        float tempC = 0f;
        if (st != null) {
            int level = st.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = st.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            if (level >= 0 && scale > 0) pct = Math.round((level * 100f) / scale);
            int status = st.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
            tempC = st.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
        }
        String net = "Offline";
        ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm != null) {
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            if (nc != null) {
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) net = "Wi-Fi connected";
                else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) net = "Mobile Data connected";
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append(vault.activeSpeakerName()).append(", ");
        if (pct >= 0) {
            sb.append("battery ").append(pct).append("% hai");
            if (charging) sb.append(" (charging)");
            if (tempC > 0f) sb.append(", temperature ").append(String.format(Locale.US, "%.1f°C", tempC));
            sb.append(". ");
        }
        sb.append("Network: ").append(net).append(".");
        return sb.toString();
    }

    private void dispatchMediaKey(int keyCode) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        long now = SystemClock.uptimeMillis();
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0));
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0));
    }

    private boolean launchPackage(String pkg, String appLabel) {
        PackageManager pm = ctx.getPackageManager();
        Intent launch = pm.getLaunchIntentForPackage(pkg);
        if (launch == null) return false;
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(launch);
            reply(appLabel + " khol diya hai, " + vault.activeSpeakerName() + ".");
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    String executePhoneControl(String action, String target) {
        return executePhoneControl(action, target, false);
    }

    String executePhoneControl(String action, String target, boolean submit) {
        String aPre = action == null ? "" : action.trim().toLowerCase(Locale.ROOT);
        if (aPre.contains("unlock")) {
            return ZoyaShizukuBridge.unlockPhone(vault);
        }
        if (aPre.contains("shutdown") || aPre.contains("power_off") || aPre.contains("poweroff") || aPre.contains("switch_off")) {
            return ZoyaShizukuBridge.shutdownPhone(vault);
        }
        if (aPre.contains("reboot") || aPre.contains("restart")) {
            return ZoyaShizukuBridge.rebootPhone(vault);
        }
        if (aPre.equals("lock_screen") || aPre.equals("sleep")) {
            return ZoyaShizukuBridge.sleepPhone();
        }
        if (aPre.equals("wifi_on") || aPre.equals("wifi_off") || aPre.equals("bluetooth_on") || aPre.equals("bluetooth_off")
            || aPre.equals("data_on") || aPre.equals("data_off") || aPre.equals("airplane_on") || aPre.equals("airplane_off")
            || aPre.equals("hotspot_on") || aPre.equals("hotspot_off") || aPre.equals("location_on") || aPre.equals("location_off")
            || aPre.equals("sim_on") || aPre.equals("sim_off") || aPre.equals("sim1_on") || aPre.equals("sim1_off")
            || aPre.equals("sim2_on") || aPre.equals("sim2_off") || aPre.equals("dark_mode_on") || aPre.equals("dark_mode_off")
            || aPre.equals("auto_rotate_on") || aPre.equals("auto_rotate_off") || aPre.equals("battery_saver_on") || aPre.equals("battery_saver_off")
            || aPre.equals("nfc_on") || aPre.equals("nfc_off")) {
            if (ZoyaShizukuBridge.isReady() && (aPre.startsWith("wifi_") || aPre.startsWith("bluetooth_") || aPre.startsWith("data_"))) {
                return ZoyaShizukuBridge.executeAction(ctx, vault, aPre, target);
            }
            boolean wantOn = aPre.endsWith("_on");
            String baseSetting = aPre.replace("_on", "").replace("_off", "");
            return openPhoneSettingDirect(baseSetting, wantOn ? "on" : "off");
        }
        if (!ZoyaAccessibilityService.isConnected()) {
            if (ZoyaShizukuBridge.isReady() && (aPre.contains("tap_xy") || aPre.contains("type"))) {
                return ZoyaShizukuBridge.executeAction(ctx, vault, aPre, target);
            }
            try {
                ctx.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {}
            return vault.activeSpeakerName() + ", screen read, tap aur full Android control ke liye maine Accessibility Settings khol di hain. Wahan 'NeuroPilot Zoya Android Control' ON kar dijiye.";
        }
        String a = action == null ? "" : action.trim().toLowerCase(Locale.ROOT);
        if (a.contains("read")) {
            return ZoyaAccessibilityService.readScreenSummary();
        }
        if (a.contains("tap_xy") || a.contains("coord")) {
            String[] xy = target == null ? new String[0] : target.replaceAll("[^0-9.,]", "").split(",");
            if (xy.length >= 2) {
                try {
                    float tx = Float.parseFloat(xy[0].trim());
                    float ty = Float.parseFloat(xy[1].trim());
                    return ZoyaAccessibilityService.tapAt(tx, ty)
                        ? ("Screen point (" + Math.round(tx) + "," + Math.round(ty) + ") par tap kar diya hai.")
                        : "Tap nahi ho paaya.";
                } catch (Exception ignored) {}
            }
            return "Valid x,y coordinate nahi mila.";
        }
        if (a.contains("double_tap") || a.contains("doubletap")) {
            return ZoyaAccessibilityService.doubleTapCenter() ? "Screen par double tap (like) kar diya hai." : "Double tap nahi ho paaya.";
        }
        if (a.contains("type")) {
            return ZoyaAccessibilityService.typeTextIntoActiveField(target, submit)
                ? ("Text '" + target + "' type kar diya hai.")
                : "Screen par koi active text box nahi mila. Pehle text box par tap karein.";
        }
        if (a.contains("slide_up") || a.contains("swipe_up") || a.contains("scroll_down")) {
            return ZoyaAccessibilityService.performSwipe("up") ? "Screen upar slide kar di hai." : "Slide nahi ho paayi.";
        }
        if (a.contains("slide_down") || a.contains("swipe_down") || a.contains("scroll_up")) {
            return ZoyaAccessibilityService.performSwipe("down") ? "Screen neeche slide kar di hai." : "Slide nahi ho paayi.";
        }
        if (a.contains("slide_left") || a.contains("swipe_left")) {
            return ZoyaAccessibilityService.performSwipe("left") ? "Screen left slide kar di hai." : "Slide nahi ho paayi.";
        }
        if (a.contains("slide_right") || a.contains("swipe_right")) {
            return ZoyaAccessibilityService.performSwipe("right") ? "Screen right slide kar di hai." : "Slide nahi ho paayi.";
        }
        if (a.contains("click") || a.contains("tap")) {
            if (ZoyaAccessibilityService.clickTextOnScreen(target)) {
                try { Thread.sleep(360L); } catch (Exception ignored) {}
                return "TAPPED '" + target + "'. VERIFIED SCREEN NOW:\n" + ZoyaAccessibilityService.readScreenSummary();
            }
            for (int sc = 0; sc < 2; sc++) {
                ZoyaAccessibilityService.performSwipe("up");
                try { Thread.sleep(520L); } catch (Exception ignored) {}
                if (ZoyaAccessibilityService.clickTextOnScreen(target)) {
                    try { Thread.sleep(360L); } catch (Exception ignored) {}
                    return "SCROLLED & TAPPED '" + target + "'. VERIFIED SCREEN NOW:\n" + ZoyaAccessibilityService.readScreenSummary();
                }
            }
            return "NOT_FOUND: Screen par '" + target + "' nahi mila (DO NOT claim success). Current screen:\n" + ZoyaAccessibilityService.readScreenSummary();
        }
        boolean ok = ZoyaAccessibilityService.performNav(a);
        return ok ? ("Done " + vault.activeSpeakerName() + ".") : "Ye navigation action abhi execute nahi ho paaya.";
    }

    String openPhoneSettingDirect(String rawSetting) {
        return openPhoneSettingDirect(rawSetting, "open");
    }

    String openPhoneSettingDirect(String rawSetting, boolean autoToggle) {
        return openPhoneSettingDirect(rawSetting, autoToggle ? "toggle" : "open");
    }

    String openPhoneSettingDirect(String rawSetting, String desiredState) {
        String s = rawSetting == null ? "" : rawSetting.trim().toLowerCase(Locale.ROOT);
        ZoyaOnePlusSettingsBrain.MatchResult opMatch = ZoyaOnePlusSettingsBrain.resolve(
            rawSetting + ((desiredState == null || desiredState.isBlank() || "open".equalsIgnoreCase(desiredState)) ? "" : (" " + desiredState)),
            desiredState
        );
        if (opMatch != null) {
            ZoyaOnePlusSettingsBrain.SettingSpec sp = opMatch.spec();
            if (sp.safetyClass() == ZoyaOnePlusSettingsBrain.SafetyClass.FORBIDDEN_DANGEROUS) {
                return "🛡️ Safety Shield: '" + rawSetting + "' ek destructive/dangerous setting hai (data loss ya phone lock risk), isliye Zoya is par auto-click nahi karegi.";
            }
            String wantState = opMatch.desiredState();
            String valCh = opMatch.valueOverride();
            boolean needAcc = ZoyaAccessibilityService.isConnected()
                && (sp.pathSteps().length > 0 || !"open".equals(wantState) || !valCh.isEmpty());
            if (needAcc) {
                ZoyaAccessibilityService.armOnePlusSettingPath(
                    sp.pathSteps(), sp.targetSwitchLabel(), wantState, valCh, sp.searchFallback(), 14_000L
                );
            }
            try {
                ctx.startActivity(new Intent(sp.intentAction()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                if (sp.safetyClass() == ZoyaOnePlusSettingsBrain.SafetyClass.OPEN_ONLY_SENSITIVE) {
                    return "🔒 " + sp.label() + " safely open kar di hai (sensitive security setting hai, isliye aap khud change karein), " + vault.activeSpeakerName() + ".";
                }
                if (needAcc && !valCh.isEmpty()) {
                    return "⚡ OnePlus 11R: " + sp.label() + " khol kar '" + valCh + "' auto-select kar rahi hoon, " + vault.activeSpeakerName() + ".";
                }
                if (needAcc && !"open".equals(wantState)) {
                    return "⚡ OnePlus 11R: " + sp.label() + " khol kar automatically " + wantState.toUpperCase(Locale.ROOT) + " kar rahi hoon, " + vault.activeSpeakerName() + ".";
                }
                return "✅ OnePlus 11R: " + sp.label() + " khol di hai, " + vault.activeSpeakerName() + ".";
            } catch (Exception e) {
                try {
                    if (ZoyaAccessibilityService.isConnected() && !sp.searchFallback().isEmpty()) {
                        ZoyaAccessibilityService.armOnePlusSettingPath(
                            new String[0], sp.targetSwitchLabel(), wantState, valCh, sp.searchFallback(), 14_000L
                        );
                    }
                    ctx.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return "⚡ OnePlus Settings khol kar '" + sp.label() + "' search kar rahi hoon.";
                } catch (Exception ignored) {
                    return "Settings open nahi ho paayi.";
                }
            }
        }
        String want = (desiredState == null || desiredState.isBlank()) ? "open" : desiredState.trim().toLowerCase(Locale.ROOT);
        if (want.equals("open") && (s.endsWith("_on") || s.contains(" on"))) want = "on";
        else if (want.equals("open") && (s.endsWith("_off") || s.contains(" off"))) want = "off";

        String action = Settings.ACTION_SETTINGS;
        String label = "Phone Settings";
        String targetRowLabel = "";
        String searchQuery = "";

        if (s.contains("bluetooth") || s.equals("bt")) {
            action = Settings.ACTION_BLUETOOTH_SETTINGS;
            label = "Bluetooth Settings";
            targetRowLabel = "Bluetooth";
            searchQuery = "Bluetooth";
        } else if (s.contains("wifi") || s.contains("wi-fi")) {
            action = Settings.ACTION_WIFI_SETTINGS;
            label = "Wi-Fi Settings";
            targetRowLabel = "Wi-Fi";
            searchQuery = "Wi-Fi";
        } else if (s.contains("sim1") || s.contains("sim 1")) {
            action = Settings.ACTION_NETWORK_OPERATOR_SETTINGS;
            label = "SIM 1 Settings";
            targetRowLabel = "SIM 1";
            searchQuery = "SIM 1";
        } else if (s.contains("sim2") || s.contains("sim 2")) {
            action = Settings.ACTION_NETWORK_OPERATOR_SETTINGS;
            label = "SIM 2 Settings";
            targetRowLabel = "SIM 2";
            searchQuery = "SIM 2";
        } else if (s.contains("sim") || s.contains("network") || s.contains("सिम")) {
            action = Settings.ACTION_WIRELESS_SETTINGS;
            label = "SIM & Mobile Network Settings";
            targetRowLabel = "SIM";
            searchQuery = "SIM";
        } else if (s.contains("data")) {
            action = Settings.ACTION_WIRELESS_SETTINGS;
            label = "Mobile Data Settings";
            targetRowLabel = "Mobile data";
            searchQuery = "Mobile data";
        } else if (s.contains("hotspot") || s.contains("tether")) {
            action = Settings.ACTION_WIRELESS_SETTINGS;
            label = "Hotspot Settings";
            targetRowLabel = "Hotspot";
            searchQuery = "Hotspot";
        } else if (s.contains("airplane") || s.contains("flight") || s.contains("aeroplane")) {
            action = Settings.ACTION_AIRPLANE_MODE_SETTINGS;
            label = "Airplane / Flight Mode Settings";
            targetRowLabel = "Airplane mode";
            searchQuery = "Airplane mode";
        } else if (s.contains("smart_tv") || s.contains("cast") || s.contains("tv") || s.contains("mirror")) {
            action = Settings.ACTION_CAST_SETTINGS;
            label = "Smart TV / Wireless Cast";
        } else if (s.contains("google_home") || s.contains("smart_home") || s.contains("home_device")) {
            Intent gh = ctx.getPackageManager().getLaunchIntentForPackage("com.google.android.apps.chromecast.app");
            if (gh != null) {
                gh.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    ctx.startActivity(gh);
                    return "Google Home app khol diya hai, " + vault.activeSpeakerName() + ".";
                } catch (Exception ignored) {}
            }
            action = Settings.ACTION_CAST_SETTINGS;
            label = "Smart TV & Cast Devices";
        } else if (s.contains("font")) {
            action = Settings.ACTION_DISPLAY_SETTINGS;
            label = "Font Size & Display Settings";
            targetRowLabel = "Font";
            searchQuery = "Font size";
        } else if (s.contains("wallpaper")) {
            try {
                ctx.startActivity(new Intent(Intent.ACTION_SET_WALLPAPER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return "Wallpaper chooser khol diya hai, " + vault.activeSpeakerName() + ".";
            } catch (Exception ignored) {
                action = Settings.ACTION_DISPLAY_SETTINGS;
                label = "Wallpaper Settings";
                targetRowLabel = "Wallpaper";
                searchQuery = "Wallpaper";
            }
        } else if (s.contains("dark")) {
            action = Settings.ACTION_DISPLAY_SETTINGS;
            label = "Dark Mode Settings";
            targetRowLabel = "Dark";
            searchQuery = "Dark mode";
        } else if (s.contains("rotate") || s.contains("rotation")) {
            action = Settings.ACTION_DISPLAY_SETTINGS;
            label = "Auto-Rotate Settings";
            targetRowLabel = "Auto-rotate";
            searchQuery = "Auto-rotate";
        } else if (s.contains("bright") || s.contains("display")) {
            action = Settings.ACTION_DISPLAY_SETTINGS;
            label = "Display & Brightness Settings";
        } else if (s.contains("sound") || s.contains("volume") || s.contains("ring")) {
            action = Settings.ACTION_SOUND_SETTINGS;
            label = "Sound & Volume Settings";
        } else if (s.contains("dnd") || s.contains("disturb")) {
            action = Settings.ACTION_SETTINGS;
            label = "Do Not Disturb Settings";
            targetRowLabel = "Do Not Disturb";
            searchQuery = "Do Not Disturb";
        } else if (s.contains("battery_saver") || s.contains("power saving")) {
            action = Settings.ACTION_BATTERY_SAVER_SETTINGS;
            label = "Battery Saver Settings";
            targetRowLabel = "Battery saver";
            searchQuery = "Battery saver";
        } else if (s.contains("battery")) {
            action = Intent.ACTION_POWER_USAGE_SUMMARY;
            label = "Battery Settings";
        } else if (s.contains("location") || s.contains("gps")) {
            action = Settings.ACTION_LOCATION_SOURCE_SETTINGS;
            label = "Location / GPS Settings";
            targetRowLabel = "Location";
            searchQuery = "Location";
        } else if (s.contains("nfc")) {
            action = Settings.ACTION_NFC_SETTINGS;
            label = "NFC Settings";
            targetRowLabel = "NFC";
            searchQuery = "NFC";
        } else if (s.contains("access")) {
            action = Settings.ACTION_ACCESSIBILITY_SETTINGS;
            label = "Accessibility Settings";
        } else if (s.contains("storage")) {
            action = Settings.ACTION_INTERNAL_STORAGE_SETTINGS;
            label = "Storage Settings";
        } else if (s.contains("security") || s.contains("fingerprint") || s.contains("lock")) {
            action = Settings.ACTION_SECURITY_SETTINGS;
            label = "Security & Lock Settings";
        } else if (s.contains("app")) {
            action = Settings.ACTION_APPLICATION_SETTINGS;
            label = "Apps Settings";
        } else if (!s.isEmpty() && !s.equals("all_settings") && !s.equals("settings")) {
            action = Settings.ACTION_SETTINGS;
            label = "Settings (" + rawSetting + ")";
            targetRowLabel = rawSetting;
            searchQuery = rawSetting;
        }

        boolean armed = false;
        if (ZoyaAccessibilityService.isConnected() && (!"open".equals(want) || !searchQuery.isEmpty())) {
            ZoyaAccessibilityService.armSmartSettingAction(targetRowLabel, want, searchQuery, 9500L);
            armed = true;
        }
        try {
            ctx.startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            if (armed && !"open".equals(want)) {
                return label + " khol kar automatically " + want.toUpperCase(Locale.ROOT) + " kar rahi hoon (bina Shizuku ke), " + vault.activeSpeakerName() + ".";
            }
            return label + " khol di hai, " + vault.activeSpeakerName() + ".";
        } catch (Exception e) {
            try {
                if (ZoyaAccessibilityService.isConnected() && !searchQuery.isEmpty()) {
                    ZoyaAccessibilityService.armSmartSettingAction(targetRowLabel, want, searchQuery, 9500L);
                }
                ctx.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return "Phone Settings khol kar '" + (searchQuery.isEmpty() ? label : searchQuery) + "' search kar rahi hoon.";
            } catch (Exception ignored) {
                return "Settings open nahi ho paayi.";
            }
        }
    }

    String setAlarmDirect(int hour, int min, String label) {
        int h = Math.max(0, Math.min(23, hour));
        int m = Math.max(0, Math.min(59, min));
        String msg = (label == null || label.isBlank()) ? "Zoya Alarm" : label.trim();
        Intent alarm = new Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, h)
            .putExtra(AlarmClock.EXTRA_MINUTES, m)
            .putExtra(AlarmClock.EXTRA_MESSAGE, msg)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(alarm);
            return String.format(Locale.US, "%02d:%02d ka alarm (%s) set kar diya hai, %s.", h, m, msg, vault.activeSpeakerName());
        } catch (Exception e) {
            return "Alarm set nahi ho paaya: " + e.getMessage();
        }
    }

    boolean handle(String raw) {
        if (raw == null) return false;
        String lower = raw.trim().toLowerCase(Locale.ROOT);

        if (lower.contains("guest permission on") || lower.contains("guest mode on") || lower.contains("permission de raha") || lower.contains("permission de rahi") || lower.contains("inse baat kar lo") || lower.contains("allow guest")) {
            AbuzarBus.log("me", raw);
            vault.grantGuestPermissionMinutes(10);
            AbuzarBus.notifyListeners();
            reply("Ji " + vault.bossTitle() + ", aapki permission mil gayi hai. Ab main 10 minute ke liye guest se general baat kar sakti hoon, lekin aapka private data phir bhi safe rahega.");
            return true;
        }
        if (lower.contains("guest permission off") || lower.contains("guest mode off") || lower.contains("permission band") || lower.contains("lock wapas") || lower.contains("sirf meri aawaz")) {
            AbuzarBus.log("me", raw);
            vault.revokeGuestPermission();
            AbuzarBus.notifyListeners();
            reply("Ji " + vault.bossTitle() + ", guest permission band kar di hai. Ab sirf aapki aawaz par hi strict Voice Lock chalega.");
            return true;
        }
        if (lower.contains("earbuds mode") || lower.contains("earbud mode") || lower.contains("calling mode") || lower.contains("private mode") || lower.contains("headset mode") || lower.contains("earpiece mode")) {
            AbuzarBus.log("me", raw);
            vault.setEarbudsCallMode(true);
            ZoyaAudioRouter.applyMode(ctx, true);
            AbuzarBus.notifyListeners();
            reply(ZoyaAudioRouter.currentRouteSummary(ctx, true) + " active kar diya hai, " + vault.activeSpeakerName() + ". Ab aap akele mein comfortably baat kar sakte hain.");
            return true;
        }
        if (lower.contains("speaker mode") || lower.contains("direct speaker") || lower.contains("loudspeaker") || lower.contains("loud speaker") || lower.contains("bina earbuds")) {
            AbuzarBus.log("me", raw);
            vault.setEarbudsCallMode(false);
            ZoyaAudioRouter.applyMode(ctx, false);
            AbuzarBus.notifyListeners();
            reply(ZoyaAudioRouter.currentRouteSummary(ctx, false) + " active kar diya hai, " + vault.activeSpeakerName() + ".");
            return true;
        }
        if (lower.contains("slide up") || lower.contains("upar slide") || lower.contains("swipe up") || lower.contains("scroll down") || lower.contains("neeche scroll") || lower.contains("next reel") || lower.contains("agla video")) {
            AbuzarBus.log("me", raw);
            reply(executePhoneControl("slide_up", ""));
            return true;
        }
        if (lower.contains("slide down") || lower.contains("neeche slide") || lower.contains("swipe down") || lower.contains("scroll up") || lower.contains("upar scroll")) {
            AbuzarBus.log("me", raw);
            reply(executePhoneControl("slide_down", ""));
            return true;
        }
        if (lower.contains("slide left") || lower.contains("left slide") || lower.contains("swipe left") || lower.contains("baaye slide") || lower.contains("agla photo")) {
            AbuzarBus.log("me", raw);
            reply(executePhoneControl("slide_left", ""));
            return true;
        }
        if (lower.contains("slide right") || lower.contains("right slide") || lower.contains("swipe right") || lower.contains("daaye slide") || lower.contains("pichla photo")) {
            AbuzarBus.log("me", raw);
            reply(executePhoneControl("slide_right", ""));
            return true;
        }
        if (lower.equals("back") || lower.contains("back karo") || lower.contains("piche jao") || lower.contains("go back")) {
            AbuzarBus.log("me", raw);
            reply(executePhoneControl("back", ""));
            return true;
        }
        if (lower.contains("home screen") || lower.equals("go home") || lower.contains("home jao")) {
            AbuzarBus.log("me", raw);
            reply(executePhoneControl("home", ""));
            return true;
        }
        if (lower.contains("recent app") || lower.contains("recents kholo")) {
            AbuzarBus.log("me", raw);
            reply(executePhoneControl("recents", ""));
            return true;
        }
        if (lower.contains("notification panel") || lower.contains("notifications kholo")) {
            AbuzarBus.log("me", raw);
            reply(executePhoneControl("notifications", ""));
            return true;
        }
        if (lower.contains("screenshot") || lower.contains("screen shot")) {
            AbuzarBus.log("me", raw);
            reply(executePhoneControl("screenshot", ""));
            return true;
        }
        if (lower.contains("lock screen") || lower.contains("phone lock") || lower.contains("screen off") || lower.contains("screen band") || lower.contains("phone sleep")) {
            AbuzarBus.log("me", raw);
            reply(executePhoneControl("lock_screen", ""));
            return true;
        }
        if (lower.contains("unlock phone") || lower.contains("phone unlock") || lower.contains("screen unlock") || lower.contains("phone khol")) {
            AbuzarBus.log("me", raw);
            reply(executePhoneControl("unlock_phone", ""));
            return true;
        }
        if (lower.contains("shizuku status") || lower.contains("check shizuku")) {
            AbuzarBus.log("me", raw);
            reply(ZoyaShizukuBridge.statusSummary(ctx));
            return true;
        }
        if (lower.contains("power off") || lower.contains("switch off") || lower.contains("shutdown phone") || lower.contains("phone band")) {
            AbuzarBus.log("me", raw);
            reply(executePhoneControl("shutdown", ""));
            return true;
        }
        if (lower.contains("restart phone") || lower.contains("reboot phone") || lower.contains("phone restart")) {
            AbuzarBus.log("me", raw);
            reply(executePhoneControl("reboot", ""));
            return true;
        }
        if (lower.contains("power menu")) {
            AbuzarBus.log("me", raw);
            reply(executePhoneControl("power_dialog", ""));
            return true;
        }
        if (lower.contains("study mode") || lower.contains("coding mode") || lower.contains("focus mode") || lower.contains("pomodoro")) {
            AbuzarBus.log("me", raw);
            activateStudyMode();
            return true;
        }
        if (lower.contains("sleep mode") || lower.contains("night mode") || lower.contains("sone ja raha")) {
            AbuzarBus.log("me", raw);
            activateSleepMode();
            return true;
        }
        if (lower.contains("normal mode") || lower.contains("work mode") || lower.contains("routine off")) {
            AbuzarBus.log("me", raw);
            activateNormalMode();
            return true;
        }
        if (lower.contains("battery") || lower.contains("device status") || lower.contains("phone status")) {
            AbuzarBus.log("me", raw);
            reply(readDeviceStatus());
            return true;
        }
        if ((lower.contains("torch") || lower.contains("flash") || lower.contains("light")) && (lower.contains("on") || lower.contains("jala") || lower.contains("chalu"))) {
            AbuzarBus.log("me", raw);
            try { flashCtrl.accept(true); } catch (Exception ignored) {}
            reply("Flashlight ON kar di hai, " + vault.activeSpeakerName() + ".");
            return true;
        }
        if ((lower.contains("torch") || lower.contains("flash") || lower.contains("light")) && (lower.contains("off") || lower.contains("band") || lower.contains("bujha"))) {
            AbuzarBus.log("me", raw);
            try { flashCtrl.accept(false); } catch (Exception ignored) {}
            reply("Flashlight OFF kar di hai.");
            return true;
        }
        if (lower.contains("smart tv") || lower.contains("cast") || lower.contains("tv connect") || lower.contains("screen mirror")) {
            AbuzarBus.log("me", raw);
            openSmartDevices(true);
            return true;
        }
        if (lower.contains("bluetooth") || lower.contains("earbuds") || lower.contains("speaker connect") || lower.contains("smartwatch") || lower.contains("watch connect")) {
            AbuzarBus.log("me", raw);
            openSmartDevices(false);
            return true;
        }
        if (lower.contains("wifi setting") || lower.contains("wi-fi setting")) {
            AbuzarBus.log("me", raw);
            try {
                ctx.startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                reply("Wi-Fi settings khol di hain.");
            } catch (Exception ignored) {}
            return true;
        }
        if (lower.contains("next song") || lower.contains("next track") || lower.contains("agla gana")) {
            AbuzarBus.log("me", raw);
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT);
            reply("Next track play kar diya hai.");
            return true;
        }
        if (lower.contains("previous song") || lower.contains("pichla gana")) {
            AbuzarBus.log("me", raw);
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
            reply("Previous track laga diya hai.");
            return true;
        }
        if (lower.contains("pause music") || lower.contains("pause song") || lower.contains("gana roko") || lower.contains("music band")) {
            AbuzarBus.log("me", raw);
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE);
            reply("Music pause kar diya hai.");
            return true;
        }
        if (lower.contains("play music") || lower.contains("resume music") || lower.contains("gana chalao")) {
            AbuzarBus.log("me", raw);
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY);
            reply("Music resume kar diya hai.");
            return true;
        }

        Matcher vm = VOL_NUM_P.matcher(lower);
        if (vm.find()) {
            AbuzarBus.log("me", raw);
            int pct = ZoyaSafeUtil.parseIntClamped(vm.group(1), 50, 0, 100);
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round((pct / 100f) * max), AudioManager.FLAG_SHOW_UI);
            }
            reply("Volume " + pct + "% par set kar diya hai.");
            return true;
        }
        if (lower.contains("volume up") || lower.contains("awaz badhao") || lower.contains("volume full") || lower.contains("volume max")) {
            AbuzarBus.log("me", raw);
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                if (lower.contains("full") || lower.contains("max")) {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), AudioManager.FLAG_SHOW_UI);
                } else {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
                }
            }
            reply("Volume badha diya hai.");
            return true;
        }
        if (lower.contains("volume down") || lower.contains("awaz kam") || lower.contains("volume mute") || lower.contains("mute phone")) {
            AbuzarBus.log("me", raw);
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                if (lower.contains("mute")) {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI);
                } else {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
                }
            }
            reply("Volume kam kar diya hai.");
            return true;
        }

        Matcher amMatch = ALARM_P.matcher(lower);
        if (amMatch.find()) {
            AbuzarBus.log("me", raw);
            int hour = ZoyaSafeUtil.parseIntClamped(amMatch.group(1), 7, 0, 23);
            int min = amMatch.group(2) != null ? ZoyaSafeUtil.parseIntClamped(amMatch.group(2), 0, 0, 59) : 0;
            String tag = amMatch.group(3) != null ? amMatch.group(3).toLowerCase(Locale.ROOT) : "";
            if ((tag.equals("pm") || tag.equals("shaam") || tag.equals("raat")) && hour < 12) hour += 12;
            if (tag.equals("am") && hour == 12) hour = 0;
            hour = Math.max(0, Math.min(23, hour));
            min = Math.max(0, Math.min(59, min));
            Intent alarm = new Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, min)
                .putExtra(AlarmClock.EXTRA_MESSAGE, "Zoya Alarm")
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                ctx.startActivity(alarm);
                reply(String.format(Locale.US, "%02d:%02d ka alarm set kar diya hai, %s.", hour, min, vault.activeSpeakerName()));
            } catch (Exception e) {
                reply("Alarm app open nahi ho paaya.");
            }
            return true;
        }

        if (lower.contains("open youtube") || lower.contains("youtube kholo")) {
            AbuzarBus.log("me", raw);
            if (!launchPackage("com.google.android.youtube", "YouTube")) reply("YouTube app nahi mila.");
            return true;
        }
        if (lower.contains("open whatsapp") || lower.contains("whatsapp kholo")) {
            AbuzarBus.log("me", raw);
            if (!launchPackage("com.whatsapp", "WhatsApp")) reply("WhatsApp app nahi mila.");
            return true;
        }
        if (lower.contains("open instagram") || lower.contains("instagram kholo")) {
            AbuzarBus.log("me", raw);
            if (!launchPackage("com.instagram.android", "Instagram")) reply("Instagram app nahi mila.");
            return true;
        }
        if (lower.contains("open chrome") || lower.contains("chrome kholo")) {
            AbuzarBus.log("me", raw);
            if (!launchPackage("com.android.chrome", "Chrome")) reply("Chrome app nahi mila.");
            return true;
        }
        if (lower.contains("open telegram") || lower.contains("telegram kholo")) {
            AbuzarBus.log("me", raw);
            if (!launchPackage("org.telegram.messenger", "Telegram")) reply("Telegram app nahi mila.");
            return true;
        }
        if (lower.contains("skip ad") || lower.contains("ad skip") || lower.contains("youtube skip")) {
            AbuzarBus.log("me", raw);
            boolean skipped = ZoyaAccessibilityService.clickTextOnScreen("Skip");
            reply(skipped ? "YouTube ad skip kar diya hai." : "Screen par Skip button nahi mila.");
            return true;
        }
        if (lower.contains("youtube fullscreen") || lower.contains("full screen karo") || lower.contains("fullscreen karo")) {
            AbuzarBus.log("me", raw);
            boolean ok = ZoyaAccessibilityService.clickTextOnScreen("Enter fullscreen") || ZoyaAccessibilityService.clickTextOnScreen("Full screen");
            reply(ok ? "YouTube fullscreen kar diya hai." : "Fullscreen button screen par nahi mila.");
            return true;
        }
        if (lower.contains("youtube pause") || lower.contains("video pause") || lower.contains("video roko")) {
            AbuzarBus.log("me", raw);
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            reply("Video pause ya resume kar diya hai.");
            return true;
        }
        if (lower.contains("youtube next") || lower.contains("next video")) {
            AbuzarBus.log("me", raw);
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT);
            reply("Agla video chala diya hai.");
            return true;
        }
        if (lower.contains("youtube previous") || lower.contains("pichla video")) {
            AbuzarBus.log("me", raw);
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
            reply("Pichla video laga diya hai.");
            return true;
        }
        if (lower.contains("previous reel") || lower.contains("pichli reel") || lower.contains("pichla reel")) {
            AbuzarBus.log("me", raw);
            reply(executePhoneControl("slide_down", ""));
            return true;
        }
        if (lower.contains("like reel") || lower.contains("reel like") || lower.contains("post like") || lower.contains("double tap") || lower.contains("like karo")) {
            AbuzarBus.log("me", raw);
            boolean ok = ZoyaAccessibilityService.doubleTapCenter();
            reply(ok ? "Reel like kar di hai." : "Like karne ke liye Accessibility Service ON karein.");
            return true;
        }
        if (lower.contains("security on") || lower.contains("anti touch on") || lower.contains("touch guard on") || lower.contains("s guard on") || lower.contains("s-guard on") || lower.contains("head guard on") || lower.contains("guard mode on") || lower.contains("phone security on") || lower.contains("alarm mode on")) {
            AbuzarBus.log("me", raw);
            if (!AbuzarBus.touchGuardActive) {
                Intent tg = new Intent(ctx, AbuzarBackgroundService.class).setAction(AbuzarBackgroundService.ACTION_TOGGLE_TOUCH_GUARD);
                try { ctx.startService(tg); } catch (Exception ignored) {}
            }
            reply("Anti-Touch Security Alarm ON kar diya hai. Bina permission phone chhune par siren bajega aur photo click hogi.");
            return true;
        }
        if (lower.contains("security off") || lower.contains("anti touch off") || lower.contains("touch guard off") || lower.contains("s guard off") || lower.contains("s-guard off") || lower.contains("head guard off") || lower.contains("guard mode off") || lower.contains("security band") || lower.contains("alarm band")) {
            AbuzarBus.log("me", raw);
            if (AbuzarBus.touchGuardActive) {
                Intent tg = new Intent(ctx, AbuzarBackgroundService.class).setAction(AbuzarBackgroundService.ACTION_TOGGLE_TOUCH_GUARD);
                try { ctx.startService(tg); } catch (Exception ignored) {}
            }
            reply("Anti-Touch Security Alarm OFF kar diya hai.");
            return true;
        }
        if (lower.contains("double clap") || lower.contains("clap wake") || lower.contains("tali on") || lower.contains("tali off")) {
            AbuzarBus.log("me", raw);
            vault.setClapWakeEnabled(false);
            AbuzarBus.notifyListeners();
            reply("Double Clap aur Double Tap wake/sleep permanently OFF rakha gaya hai.");
            return true;
        }
        if (lower.contains("call receive") || lower.contains("call uthao") || lower.contains("answer call") || lower.contains("pickup call")) {
            AbuzarBus.log("me", raw);
            boolean ok = ZoyaAccessibilityService.answerCallViaScreen();
            reply(ok ? "Call receive kar liya hai." : "Incoming call receive karne ki koshish ki gayi hai.");
            return true;
        }
        if (lower.contains("call cut") || lower.contains("call kato") || lower.contains("end call") || lower.contains("disconnect call")) {
            AbuzarBus.log("me", raw);
            boolean ok = ZoyaAccessibilityService.endOrRejectCallViaScreen();
            reply(ok ? "Call cut kar diya hai." : "Call cut karne ki koshish ki gayi hai.");
            return true;
        }
        if (lower.contains("wifi on") || lower.contains("wifi off") || lower.contains("wi-fi on") || lower.contains("wi-fi off")) {
            AbuzarBus.log("me", raw);
            reply(openPhoneSettingDirect("wifi", true));
            return true;
        }
        if (lower.contains("hotspot on") || lower.contains("hotspot off") || lower.contains("hotspot kholo") || lower.contains("mobile data")) {
            AbuzarBus.log("me", raw);
            reply(openPhoneSettingDirect("hotspot", false));
            return true;
        }
        if (lower.contains("brightness") || lower.contains("display setting")) {
            AbuzarBus.log("me", raw);
            reply(openPhoneSettingDirect("brightness", false));
            return true;
        }
        if (lower.contains("silent mode") || lower.contains("phone silent")) {
            AbuzarBus.log("me", raw);
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                try { am.setRingerMode(AudioManager.RINGER_MODE_SILENT); } catch (Exception ignored) { am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE); }
            }
            reply("Phone silent mode par kar diya hai.");
            return true;
        }
        if (lower.contains("vibrate mode") || lower.contains("phone vibrate")) {
            AbuzarBus.log("me", raw);
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                try { am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE); } catch (Exception ignored) {}
            }
            reply("Phone vibrate mode par kar diya hai.");
            return true;
        }
        if (lower.contains("lock screen") || lower.contains("phone lock") || lower.contains("screen lock")) {
            AbuzarBus.log("me", raw);
            reply(executePhoneControl("lock_screen", ""));
            return true;
        }
        return false;
    }
}
