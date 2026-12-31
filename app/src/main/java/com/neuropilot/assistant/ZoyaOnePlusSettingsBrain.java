package com.neuropilot.assistant;

import android.content.Intent;
import android.provider.Settings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Complete A-to-Z OnePlus 11R 5G (OxygenOS 14/15) Settings Brain.
 * Covers every small-to-large setting from initial menu open -> sub-menu breadcrumb path
 * -> final ON/OFF switch or radio value selection, with a hard Do-Not-Click safety shield
 * that prevents accidental taps on Factory Reset, Erase Data, Delete eSIM, or disabling Zoya.
 */
final class ZoyaOnePlusSettingsBrain {
    enum SafetyClass {
        SAFE_AUTO,           // Safe to open, navigate, and toggle/select automatically
        OPEN_ONLY_SENSITIVE, // Sensitive page (Password/Biometrics/Developer/Privacy): open only, NEVER auto-modify
        FORBIDDEN_DANGEROUS  // Destructive reset/wipe/unlock: NEVER click automatically
    }

    record SettingSpec(
        String id,
        String label,
        String intentAction,
        String[] pathSteps,
        String targetSwitchLabel,
        String valueChoice,
        String searchFallback,
        SafetyClass safetyClass,
        String[] triggers
    ) {}

    record MatchResult(SettingSpec spec, String desiredState, String valueOverride) {}

    // HARD DO-NOT-CLICK GUARD: Zoya will NEVER click these nodes inside Android/OxygenOS Settings!
    private static final String[] FORBIDDEN_CLICK_TERMS = {
        "erase all data", "factory reset", "reset phone", "reset all settings",
        "erase downloaded sims", "delete esim", "erase esim", "format sd", "format storage",
        "oem unlocking", "unlock bootloader", "revoke usb", "remove password",
        "turn off password", "delete fingerprint", "delete face", "remove account",
        "clear all data", "wipe data", "reset network settings", "reset system settings"
    };

    private static final List<SettingSpec> CATALOG = buildCatalog();

    private ZoyaOnePlusSettingsBrain() {}

    static int totalSupportedSettings() {
        return CATALOG.size();
    }

    static boolean isForbiddenDangerousNode(String nodeText) {
        if (nodeText == null || nodeText.isBlank()) return false;
        String low = nodeText.toLowerCase(Locale.ROOT);
        for (String bad : FORBIDDEN_CLICK_TERMS) {
            if (low.contains(bad)) return true;
        }
        // Protect NeuroPilot Zoya itself from being force-stopped, disabled, or uninstalled!
        if ((low.contains("neuropilot") || low.contains("zoya"))
            && (low.contains("uninstall") || low.contains("force stop") || low.contains("disable") || low.contains("clear data"))) {
            return true;
        }
        return false;
    }

    static boolean isDangerousSettingRequest(String raw) {
        if (raw == null || raw.isBlank()) return false;
        String low = raw.toLowerCase(Locale.ROOT);
        return low.contains("factory reset") || low.contains("erase all data") || low.contains("phone reset")
            || low.contains("format phone") || low.contains("delete esim") || low.contains("oem unlock")
            || low.contains("remove lock screen") || low.contains("delete fingerprint");
    }

    static MatchResult resolve(String rawQuery, String explicitDesiredState) {
        if (rawQuery == null || rawQuery.isBlank()) return null;
        String low = rawQuery.trim().toLowerCase(Locale.ROOT);

        // Guard against destructive requests immediately
        if (isDangerousSettingRequest(low)) {
            return new MatchResult(
                new SettingSpec(
                    "blocked_reset", "Protected Reset / Wipe Setting", Settings.ACTION_SETTINGS,
                    new String[0], "", "", "", SafetyClass.FORBIDDEN_DANGEROUS, new String[0]
                ),
                "blocked",
                ""
            );
        }

        String want = (explicitDesiredState == null || explicitDesiredState.isBlank())
            ? inferDesiredState(low)
            : explicitDesiredState.trim().toLowerCase(Locale.ROOT);

        // Dynamic Screen Timeout value extraction (e.g. "screen timeout 2 minute", "auto screen off 30 sec")
        if (low.contains("screen timeout") || low.contains("auto screen off") || low.contains("screen off time") || low.contains("display timeout")) {
            String timeoutChoice = extractTimeoutChoice(low);
            SettingSpec sp = findById("auto_screen_off");
            if (sp != null) {
                return new MatchResult(sp, timeoutChoice.isEmpty() ? "open" : "select", timeoutChoice);
            }
        }

        // Dynamic Refresh Rate choice (120Hz / High vs 60Hz / Standard vs Auto)
        if (low.contains("refresh rate") || low.contains("120hz") || low.contains("120 hz") || low.contains("60hz") || low.contains("60 hz")) {
            String rateChoice = (low.contains("120") || low.contains("high") || low.contains("max")) ? "High"
                : ((low.contains("60") || low.contains("standard") || low.contains("low")) ? "Standard"
                : (low.contains("auto") ? "Auto-select" : ""));
            SettingSpec sp = findById("refresh_rate");
            if (sp != null) {
                return new MatchResult(sp, rateChoice.isEmpty() ? "open" : "select", rateChoice);
            }
        }

        SettingSpec best = null;
        int bestScore = 0;
        for (SettingSpec spec : CATALOG) {
            int sc = scoreSpec(low, spec);
            if (sc > bestScore) {
                bestScore = sc;
                best = spec;
            }
        }
        if (best == null || bestScore < 20) return null;

        String finalState = want;
        String valOverride = best.valueChoice();
        if (best.safetyClass() == SafetyClass.OPEN_ONLY_SENSITIVE) {
            finalState = "open";
            valOverride = "";
        } else if (!valOverride.isEmpty() && ("open".equals(finalState) || "on".equals(finalState))) {
            finalState = "select";
        }
        return new MatchResult(best, finalState, valOverride);
    }

    private static SettingSpec findById(String id) {
        for (SettingSpec s : CATALOG) {
            if (s.id().equals(id)) return s;
        }
        return null;
    }

    private static int scoreSpec(String low, SettingSpec spec) {
        if (low.equals(spec.id()) || low.equals(spec.id().replace("_", " "))) return 200;
        int best = 0;
        for (String tr : spec.triggers()) {
            if (tr.isEmpty()) continue;
            if (low.equals(tr)) return 180;
            if (low.contains(tr)) {
                int s = 30 + tr.length() * 4;
                if (s > best) best = s;
            }
        }
        return best;
    }

    private static String inferDesiredState(String low) {
        if (low.contains(" off") || low.endsWith("_off") || low.contains("band") || low.contains("disable") || low.contains("hatao") || low.contains("hide") || low.contains("बंद")) {
            return "off";
        }
        if (low.contains(" on") || low.endsWith("_on") || low.contains("chalu") || low.contains("enable") || low.contains("start") || low.contains("dikhao") || low.contains("show") || low.contains("laga") || low.contains("चालू") || low.contains("ऑन")) {
            return "on";
        }
        if (low.contains("toggle") || low.contains("switch") || low.contains("badlo")) {
            return "toggle";
        }
        return "open";
    }

    private static String extractTimeoutChoice(String low) {
        if (low.contains("15 sec") || low.contains("15s")) return "15 seconds";
        if (low.contains("30 sec") || low.contains("30s")) return "30 seconds";
        if (low.contains("30 min")) return "30 minutes";
        if (low.contains("10 min")) return "10 minutes";
        if (low.contains("5 min")) return "5 minutes";
        if (low.contains("2 min")) return "2 minutes";
        if (low.contains("1 min")) return "1 minute";
        Matcher m = Pattern.compile("\\b(15|30)\\s*(?:sec|s)|\\b(1|2|5|10|30)\\s*(?:min|m)").matcher(low);
        if (m.find()) {
            if (m.group(1) != null) return m.group(1) + " seconds";
            if (m.group(2) != null) return m.group(2) + ("1".equals(m.group(2)) ? " minute" : " minutes");
        }
        return "";
    }

    static String formatCategoryOverview() {
        return "📱 OnePlus 11R 5G (OxygenOS) A–Z Settings Brain (" + CATALOG.size() + " settings ready):\n"
            + "• Network & SIM: Wi-Fi, Wi-Fi Assistant, Mobile Data, SIM 1/2, 5G/4G Mode, VoWiFi, Roaming, Hotspot, USB/BT Tethering, Airplane, VPN, Private DNS, NFC, Quick Share, Screencast\n"
            + "• Display & Style: Brightness, Auto Brightness, Dark/Light Mode, 120Hz/60Hz Refresh Rate, Eye Comfort, Screen Color Mode (Vivid/Natural), Video Color Boost, Auto-Rotate, Screen Timeout, Always-On Display (AOD), Font/Display Size, Wallpaper, Edge Lighting\n"
            + "• Sound & Status Bar: Volume, Ring/Vibrate/Silent, Dolby Atmos, O-Haptics, Live Caption, DND, Real-Time Network Speed, Battery Percentage, Notification History\n"
            + "• Battery (SuperVOOC): Power Saving, Super Power Saving, High Performance Mode, Stop Charging at 80%, Battery Health, App Battery Management\n"
            + "• OxygenOS Special & System: Smart Sidebar, Split Screen, Zen Space, One-Handed Mode, OTG Connection, RAM Expansion, Gestures/Buttons Nav, Double-Tap Wake, Raise to Wake, 3-Finger Screenshot, Pocket Mistouch, App Lock, App Cloner, Auto-Launch, Language, Accessibility, Developer Options (Safe Open), Storage, Software Update\n"
            + "• Hard Safety Shield: Factory Reset, Erase All Data, Delete eSIM, Remove Lock PIN & Uninstall Zoya are permanently BLOCKED from auto-click.";
    }

    private static List<SettingSpec> buildCatalog() {
        List<SettingSpec> c = new ArrayList<>();
        String S = Settings.ACTION_SETTINGS;
        String D = Settings.ACTION_DISPLAY_SETTINGS;
        String W = Settings.ACTION_WIRELESS_SETTINGS;
        String A = Settings.ACTION_APPLICATION_SETTINGS;

        // ===== 1. WI-FI, NETWORK, SIM & CONNECTION & SHARING =====
        c.add(new SettingSpec("wifi", "Wi-Fi", Settings.ACTION_WIFI_SETTINGS, new String[0], "Wi-Fi", "", "Wi-Fi", SafetyClass.SAFE_AUTO,
            new String[]{"wi-fi", "wifi", "वाईफाई"}));
        c.add(new SettingSpec("wifi_assistant", "Wi-Fi Assistant / Auto-Switch", Settings.ACTION_WIFI_SETTINGS, new String[]{"Wi-Fi assistant"}, "Auto switch", "", "Wi-Fi assistant", SafetyClass.SAFE_AUTO,
            new String[]{"wifi assistant", "wi-fi assistant", "dual channel network"}));
        c.add(new SettingSpec("bluetooth", "Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS, new String[0], "Bluetooth", "", "Bluetooth", SafetyClass.SAFE_AUTO,
            new String[]{"bluetooth", "ब्लूटूथ", "bt on", "bt off"}));
        c.add(new SettingSpec("mobile_network", "Mobile Network", W, new String[]{"Mobile network"}, "", "", "Mobile network", SafetyClass.SAFE_AUTO,
            new String[]{"mobile network", "network setting", "नेटवर्क सेटिंग"}));
        c.add(new SettingSpec("mobile_data", "Mobile Data", W, new String[]{"Mobile network"}, "Mobile data", "", "Mobile data", SafetyClass.SAFE_AUTO,
            new String[]{"mobile data", "cellular data", "internet data", "data on", "data off", "मोबाइल डेटा"}));
        c.add(new SettingSpec("sim1", "SIM 1 Enable / Disable", Settings.ACTION_NETWORK_OPERATOR_SETTINGS, new String[]{"SIM 1"}, "Enable", "", "SIM 1", SafetyClass.SAFE_AUTO,
            new String[]{"sim 1", "sim1", "पहली सिम", "सिम 1"}));
        c.add(new SettingSpec("sim2", "SIM 2 Enable / Disable", Settings.ACTION_NETWORK_OPERATOR_SETTINGS, new String[]{"SIM 2"}, "Enable", "", "SIM 2", SafetyClass.SAFE_AUTO,
            new String[]{"sim 2", "sim2", "दूसरी सिम", "सिम 2"}));
        c.add(new SettingSpec("sim_general", "SIM Card Settings", W, new String[]{"Mobile network"}, "SIM", "", "Mobile network", SafetyClass.SAFE_AUTO,
            new String[]{"sim card", "sim setting", "sim on", "sim off", "सिम"}));
        c.add(new SettingSpec("preferred_5g", "5G / Preferred Network Type", W, new String[]{"Mobile network", "SIM 1", "Preferred network type"}, "", "5G", "Preferred network type", SafetyClass.SAFE_AUTO,
            new String[]{"5g mode", "5g network", "5g on", "preferred network", "network type", "5g select"}));
        c.add(new SettingSpec("preferred_4g", "4G / LTE Network Type", W, new String[]{"Mobile network", "SIM 1", "Preferred network type"}, "", "4G", "Preferred network type", SafetyClass.SAFE_AUTO,
            new String[]{"4g mode", "4g only", "4g network", "lte mode"}));
        c.add(new SettingSpec("wifi_calling", "Wi-Fi Calling (VoWiFi)", W, new String[]{"Mobile network", "SIM 1", "Wi-Fi calling"}, "Wi-Fi calling", "", "Wi-Fi calling", SafetyClass.SAFE_AUTO,
            new String[]{"wifi calling", "wi-fi calling", "vowifi"}));
        c.add(new SettingSpec("data_roaming", "Data Roaming", Settings.ACTION_DATA_ROAMING_SETTINGS, new String[0], "Data roaming", "", "Data roaming", SafetyClass.SAFE_AUTO,
            new String[]{"data roaming", "roaming"}));
        c.add(new SettingSpec("hotspot", "Personal Hotspot", W, new String[]{"Connection & sharing", "Personal hotspot"}, "Personal hotspot", "", "Personal hotspot", SafetyClass.SAFE_AUTO,
            new String[]{"personal hotspot", "hotspot", "हॉटस्पॉट", "tether"}));
        c.add(new SettingSpec("usb_tethering", "USB Tethering", W, new String[]{"Connection & sharing", "Personal hotspot"}, "USB tethering", "", "USB tethering", SafetyClass.SAFE_AUTO,
            new String[]{"usb tethering", "usb tether"}));
        c.add(new SettingSpec("bt_tethering", "Bluetooth Tethering", W, new String[]{"Connection & sharing", "Personal hotspot"}, "Bluetooth tethering", "", "Bluetooth tethering", SafetyClass.SAFE_AUTO,
            new String[]{"bluetooth tethering", "bt tethering"}));
        c.add(new SettingSpec("airplane", "Airplane / Flight Mode", Settings.ACTION_AIRPLANE_MODE_SETTINGS, new String[0], "Airplane mode", "", "Airplane mode", SafetyClass.SAFE_AUTO,
            new String[]{"airplane mode", "flight mode", "aeroplane mode", "फ्लाइट मोड", "एयरप्लेन मोड"}));
        c.add(new SettingSpec("vpn", "VPN Settings", Settings.ACTION_VPN_SETTINGS, new String[0], "VPN", "", "VPN", SafetyClass.SAFE_AUTO,
            new String[]{"vpn setting", "open vpn", "vpn"}));
        c.add(new SettingSpec("private_dns", "Private DNS", W, new String[]{"Connection & sharing", "Private DNS"}, "", "", "Private DNS", SafetyClass.SAFE_AUTO,
            new String[]{"private dns", "dns setting"}));
        c.add(new SettingSpec("nfc", "NFC", Settings.ACTION_NFC_SETTINGS, new String[0], "NFC", "", "NFC", SafetyClass.SAFE_AUTO,
            new String[]{"nfc", "tap and pay"}));
        c.add(new SettingSpec("quick_share", "Quick Share / Nearby Share", S, new String[]{"Connection & sharing", "Quick Share"}, "Quick Share", "", "Quick Share", SafetyClass.SAFE_AUTO,
            new String[]{"quick share", "nearby share"}));
        c.add(new SettingSpec("screencast", "Screencast / Wireless Display", Settings.ACTION_CAST_SETTINGS, new String[0], "", "", "Screencast", SafetyClass.SAFE_AUTO,
            new String[]{"screencast", "screen cast", "wireless display", "cast setting", "tv mirror"}));
        c.add(new SettingSpec("android_auto", "Android Auto", S, new String[]{"Connection & sharing", "Android Auto"}, "", "", "Android Auto", SafetyClass.SAFE_AUTO,
            new String[]{"android auto"}));

        // ===== 2. DISPLAY & BRIGHTNESS (ONEPLUS 11R 5G) =====
        c.add(new SettingSpec("display", "Display & Brightness", D, new String[0], "", "", "Display & brightness", SafetyClass.SAFE_AUTO,
            new String[]{"display setting", "brightness setting", "screen setting"}));
        c.add(new SettingSpec("dark_mode", "Dark Mode", D, new String[0], "Dark mode", "", "Dark mode", SafetyClass.SAFE_AUTO,
            new String[]{"dark mode", "dark theme", "night mode", "डार्क मोड"}));
        c.add(new SettingSpec("light_mode", "Light Mode", D, new String[0], "", "Light mode", "Light mode", SafetyClass.SAFE_AUTO,
            new String[]{"light mode", "light theme", "day mode"}));
        c.add(new SettingSpec("auto_brightness", "Auto Brightness", D, new String[0], "Auto brightness", "", "Auto brightness", SafetyClass.SAFE_AUTO,
            new String[]{"auto brightness", "adaptive brightness"}));
        c.add(new SettingSpec("eye_comfort", "Eye Comfort / Night Shield", D, new String[]{"Eye comfort"}, "Eye comfort", "", "Eye comfort", SafetyClass.SAFE_AUTO,
            new String[]{"eye comfort", "night light", "blue light", "reading mode", "आंखों की सुरक्षा"}));
        c.add(new SettingSpec("refresh_rate", "Screen Refresh Rate (120Hz / 60Hz)", D, new String[]{"Screen refresh rate"}, "", "", "Screen refresh rate", SafetyClass.SAFE_AUTO,
            new String[]{"refresh rate", "screen refresh", "120hz", "120 hz", "60hz", "60 hz"}));
        c.add(new SettingSpec("screen_color_vivid", "Screen Color Mode — Vivid", D, new String[]{"Screen color mode"}, "", "Vivid", "Screen color mode", SafetyClass.SAFE_AUTO,
            new String[]{"vivid color", "vivid mode", "screen color mode", "color mode"}));
        c.add(new SettingSpec("screen_color_natural", "Screen Color Mode — Natural", D, new String[]{"Screen color mode"}, "", "Natural", "Screen color mode", SafetyClass.SAFE_AUTO,
            new String[]{"natural color", "natural mode"}));
        c.add(new SettingSpec("video_color_boost", "Image Sharpener / Video Color Boost", D, new String[]{"Video color boost"}, "Video color boost", "", "Video color boost", SafetyClass.SAFE_AUTO,
            new String[]{"video color boost", "bright hdr video", "image sharpener", "hdr video"}));
        c.add(new SettingSpec("auto_rotate", "Auto-Rotate Screen", D, new String[0], "Auto rotate", "", "Auto rotate", SafetyClass.SAFE_AUTO,
            new String[]{"auto rotate", "auto-rotate", "screen rotation", "rotation"}));
        c.add(new SettingSpec("auto_screen_off", "Auto Screen Off (Timeout)", D, new String[]{"Auto screen off"}, "", "", "Auto screen off", SafetyClass.SAFE_AUTO,
            new String[]{"auto screen off", "screen timeout", "display timeout", "sleep timeout"}));
        c.add(new SettingSpec("font_size", "Font & Display Size", D, new String[]{"Font"}, "", "", "Font", SafetyClass.SAFE_AUTO,
            new String[]{"font size", "display size", "text size", "font style", "फ़ॉन्ट", "फोंट"}));

        // ===== 3. WALLPAPERS, STYLE & HOME/LOCK SCREEN (OXYGENOS) =====
        c.add(new SettingSpec("wallpaper", "Wallpapers & Style", Intent.ACTION_SET_WALLPAPER, new String[0], "", "", "Wallpapers & style", SafetyClass.SAFE_AUTO,
            new String[]{"wallpaper", "वॉलपेपर", "theme style"}));
        c.add(new SettingSpec("aod", "Always-On Display (AOD)", S, new String[]{"Wallpapers & style", "Always-On Display"}, "Always-On Display", "", "Always-On Display", SafetyClass.SAFE_AUTO,
            new String[]{"always on display", "always-on display", "aod"}));
        c.add(new SettingSpec("edge_lighting", "Edge Lighting", S, new String[]{"Wallpapers & style", "Edge lighting"}, "", "", "Edge lighting", SafetyClass.SAFE_AUTO,
            new String[]{"edge lighting", "horizon light"}));
        c.add(new SettingSpec("fingerprint_anim", "Fingerprint Animation", S, new String[]{"Wallpapers & style", "Fingerprint animation"}, "", "", "Fingerprint animation", SafetyClass.SAFE_AUTO,
            new String[]{"fingerprint animation"}));
        c.add(new SettingSpec("home_lock_screen", "Home Screen & Lock Screen", S, new String[]{"Home screen & Lock screen"}, "", "", "Home screen & Lock screen", SafetyClass.SAFE_AUTO,
            new String[]{"home screen setting", "lock screen setting"}));
        c.add(new SettingSpec("double_tap_wake", "Double-Tap to Wake / Turn Off", S, new String[]{"Home screen & Lock screen"}, "Double-tap to wake", "", "Double-tap to wake", SafetyClass.SAFE_AUTO,
            new String[]{"double tap to wake", "double-tap to wake", "double tap wake", "double tap to lock"}));
        c.add(new SettingSpec("raise_to_wake", "Raise to Wake", S, new String[]{"Home screen & Lock screen"}, "Raise to wake", "", "Raise to wake", SafetyClass.SAFE_AUTO,
            new String[]{"raise to wake", "lift to wake"}));
        c.add(new SettingSpec("pocket_mistouch", "Pocket Mistouch Prevention", S, new String[]{"Home screen & Lock screen"}, "Pocket mistouch prevention", "", "Pocket mistouch prevention", SafetyClass.SAFE_AUTO,
            new String[]{"pocket mistouch", "pocket mode", "mistouch prevention"}));

        // ===== 4. SOUND, VIBRATION, NOTIFICATIONS & STATUS BAR =====
        c.add(new SettingSpec("sound", "Sound & Vibration", Settings.ACTION_SOUND_SETTINGS, new String[0], "", "", "Sound & vibration", SafetyClass.SAFE_AUTO,
            new String[]{"sound setting", "vibration setting", "ringtone setting"}));
        c.add(new SettingSpec("dnd", "Do Not Disturb (DND)", S, new String[]{"Sound & vibration", "Do Not Disturb"}, "Do Not Disturb", "", "Do Not Disturb", SafetyClass.SAFE_AUTO,
            new String[]{"do not disturb", "dnd"}));
        c.add(new SettingSpec("dolby_atmos", "Dolby Atmos / Spatial Audio", Settings.ACTION_SOUND_SETTINGS, new String[]{"Dolby Atmos"}, "", "", "Dolby Atmos", SafetyClass.SAFE_AUTO,
            new String[]{"dolby atmos", "spatial audio", "dolby"}));
        c.add(new SettingSpec("o_haptics", "O-Haptics / Haptics & Tones", Settings.ACTION_SOUND_SETTINGS, new String[]{"Haptics and tones"}, "System haptics", "", "Haptics and tones", SafetyClass.SAFE_AUTO,
            new String[]{"o-haptics", "haptics", "touch vibration"}));
        c.add(new SettingSpec("live_caption", "Live Caption", Settings.ACTION_SOUND_SETTINGS, new String[]{"Live Caption"}, "Use Live Caption", "", "Live Caption", SafetyClass.SAFE_AUTO,
            new String[]{"live caption"}));
        c.add(new SettingSpec("real_time_net_speed", "Real-Time Network Speed", S, new String[]{"Notifications & status bar", "Status bar"}, "Real-time network speed", "", "Real-time network speed", SafetyClass.SAFE_AUTO,
            new String[]{"network speed", "internet speed indicator", "real-time network speed", "net speed status bar"}));
        c.add(new SettingSpec("battery_percentage", "Battery Percentage in Status Bar", S, new String[]{"Notifications & status bar", "Status bar"}, "Battery percentage", "", "Battery percentage", SafetyClass.SAFE_AUTO,
            new String[]{"battery percentage", "show battery percent"}));
        c.add(new SettingSpec("notification_history", "Notification History", S, new String[]{"Notifications & status bar", "More settings", "Notification history"}, "Notification history", "", "Notification history", SafetyClass.SAFE_AUTO,
            new String[]{"notification history", "deleted notifications"}));
        c.add(new SettingSpec("notification_settings", "Notifications & Status Bar", Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS, new String[0], "", "", "Notifications & status bar", SafetyClass.SAFE_AUTO,
            new String[]{"notification setting", "status bar setting"}));

        // ===== 5. BATTERY & SUPERVOOC (ONEPLUS 11R 5G) =====
        c.add(new SettingSpec("battery", "Battery Overview", Intent.ACTION_POWER_USAGE_SUMMARY, new String[0], "", "", "Battery", SafetyClass.SAFE_AUTO,
            new String[]{"battery usage", "battery setting", "बैटरी सेटिंग"}));
        c.add(new SettingSpec("battery_saver", "Power Saving Mode / Battery Saver", Settings.ACTION_BATTERY_SAVER_SETTINGS, new String[0], "Power saving mode", "", "Power saving mode", SafetyClass.SAFE_AUTO,
            new String[]{"battery saver", "power saving mode", "power saver", "बैटरी सेवर"}));
        c.add(new SettingSpec("super_power_saving", "Super Power Saving Mode", Intent.ACTION_POWER_USAGE_SUMMARY, new String[]{"Power saving mode"}, "Super power saving mode", "", "Super power saving mode", SafetyClass.SAFE_AUTO,
            new String[]{"super power saving", "ultra battery saver"}));
        c.add(new SettingSpec("high_perf_mode", "High Performance Mode", Intent.ACTION_POWER_USAGE_SUMMARY, new String[]{"More settings"}, "High performance mode", "", "High performance mode", SafetyClass.SAFE_AUTO,
            new String[]{"high performance mode", "performance mode", "gaming performance mode"}));
        c.add(new SettingSpec("stop_charging_80", "Charging Limit (Stop at 80%) / Battery Health", Intent.ACTION_POWER_USAGE_SUMMARY, new String[]{"Battery health"}, "Stop charging at 80%", "", "Battery health", SafetyClass.SAFE_AUTO,
            new String[]{"80% charging", "80 percent charging", "charging limit", "stop charging at 80", "battery health", "wise charging", "optimized night charging"}));

        // ===== 6. APPS, CLONER, APP LOCK & PERMISSIONS =====
        c.add(new SettingSpec("apps", "App Management", A, new String[0], "", "", "App management", SafetyClass.SAFE_AUTO,
            new String[]{"app management", "apps setting", "manage apps"}));
        c.add(new SettingSpec("default_apps", "Default Apps", Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, new String[0], "", "", "Default apps", SafetyClass.SAFE_AUTO,
            new String[]{"default apps", "default browser", "default assistant"}));
        c.add(new SettingSpec("app_cloner", "App Cloner (Dual Apps)", S, new String[]{"Apps", "App cloner"}, "", "", "App cloner", SafetyClass.SAFE_AUTO,
            new String[]{"app cloner", "dual app", "clone app"}));
        c.add(new SettingSpec("app_lock", "App Lock (Sensitive — Open Only)", S, new String[]{"Privacy", "App lock"}, "", "", "App lock", SafetyClass.OPEN_ONLY_SENSITIVE,
            new String[]{"app lock", "lock apps"}));
        c.add(new SettingSpec("auto_launch", "Auto-Launch / Background App Management", S, new String[]{"Apps", "Auto launch"}, "", "", "Auto launch", SafetyClass.SAFE_AUTO,
            new String[]{"auto launch", "background app launch"}));
        c.add(new SettingSpec("overlay_access", "Display Over Other Apps", Settings.ACTION_MANAGE_OVERLAY_PERMISSION, new String[0], "", "", "Display over other apps", SafetyClass.SAFE_AUTO,
            new String[]{"display over other apps", "overlay permission", "draw over apps"}));
        c.add(new SettingSpec("notification_access", "Notification Access", Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, new String[0], "", "", "Notification access", SafetyClass.SAFE_AUTO,
            new String[]{"notification access", "notification listener"}));

        // ===== 7. PRIVACY, SECURITY & LOCATION =====
        c.add(new SettingSpec("location", "Location / GPS", Settings.ACTION_LOCATION_SOURCE_SETTINGS, new String[0], "Location", "", "Location", SafetyClass.SAFE_AUTO,
            new String[]{"location", "gps", "लोकेशन"}));
        c.add(new SettingSpec("privacy", "Privacy & Permission Manager", Settings.ACTION_PRIVACY_SETTINGS, new String[0], "", "", "Privacy", SafetyClass.OPEN_ONLY_SENSITIVE,
            new String[]{"privacy setting", "permission manager", "private safe"}));
        c.add(new SettingSpec("security_biometrics", "Password, Fingerprint & Face Unlock (Open Only)", Settings.ACTION_SECURITY_SETTINGS, new String[0], "", "", "Password & security", SafetyClass.OPEN_ONLY_SENSITIVE,
            new String[]{"password setting", "security setting", "fingerprint setting", "face unlock", "lock screen password"}));
        c.add(new SettingSpec("emergency_sos", "Safety & Emergency SOS", S, new String[]{"Safety & emergency"}, "", "", "Safety & emergency", SafetyClass.OPEN_ONLY_SENSITIVE,
            new String[]{"safety and emergency", "emergency sos setting"}));

        // ===== 8. OXYGENOS SPECIAL FEATURES & ADDITIONAL SYSTEM SETTINGS =====
        c.add(new SettingSpec("smart_sidebar", "Smart Sidebar", S, new String[]{"Special features", "Smart Sidebar"}, "Smart Sidebar", "", "Smart Sidebar", SafetyClass.SAFE_AUTO,
            new String[]{"smart sidebar", "sidebar"}));
        c.add(new SettingSpec("zen_space", "Zen Space / Focus Mode", S, new String[]{"Special features", "Zen Space"}, "", "", "Zen Space", SafetyClass.SAFE_AUTO,
            new String[]{"zen space", "zen mode", "focus mode"}));
        c.add(new SettingSpec("system_nav_gestures", "System Navigation — Gestures", S, new String[]{"Additional settings", "System navigation"}, "", "Gestures", "System navigation", SafetyClass.SAFE_AUTO,
            new String[]{"gesture navigation", "navigation gestures", "full screen gestures", "system navigation"}));
        c.add(new SettingSpec("system_nav_buttons", "System Navigation — Buttons", S, new String[]{"Additional settings", "System navigation"}, "", "Buttons", "System navigation", SafetyClass.SAFE_AUTO,
            new String[]{"button navigation", "3 button navigation", "navigation buttons"}));
        c.add(new SettingSpec("one_handed", "One-Handed Mode", S, new String[]{"Additional settings", "One-handed mode"}, "One-handed mode", "", "One-handed mode", SafetyClass.SAFE_AUTO,
            new String[]{"one handed mode", "one-handed mode"}));
        c.add(new SettingSpec("otg", "OTG Connection", S, new String[]{"Additional settings"}, "OTG connection", "", "OTG connection", SafetyClass.SAFE_AUTO,
            new String[]{"otg", "otg connection", "usb otg"}));
        c.add(new SettingSpec("gestures_motions", "Gestures & Motions (3-Finger Screenshot / Screen-Off)", S, new String[]{"Additional settings", "Gestures & motions"}, "", "", "Gestures & motions", SafetyClass.SAFE_AUTO,
            new String[]{"gestures and motions", "screen off gestures", "three finger screenshot", "3 finger screenshot"}));
        c.add(new SettingSpec("power_button", "Power Button Settings", S, new String[]{"Additional settings", "Power button"}, "", "", "Power button", SafetyClass.SAFE_AUTO,
            new String[]{"power button setting"}));
        c.add(new SettingSpec("ram_expansion", "RAM Expansion (Virtual RAM)", S, new String[]{"About device", "RAM"}, "RAM Expansion", "", "RAM Expansion", SafetyClass.SAFE_AUTO,
            new String[]{"ram expansion", "virtual ram", "expand ram"}));
        c.add(new SettingSpec("language", "Language & Region", Settings.ACTION_LOCALE_SETTINGS, new String[0], "", "", "Languages & region", SafetyClass.SAFE_AUTO,
            new String[]{"language setting", "phone language", "भाषा सेटिंग"}));
        c.add(new SettingSpec("keyboard", "Keyboard & Input Method", Settings.ACTION_INPUT_METHOD_SETTINGS, new String[0], "", "", "Keyboard & input method", SafetyClass.SAFE_AUTO,
            new String[]{"keyboard setting", "gboard setting", "input method"}));
        c.add(new SettingSpec("date_time", "Date & Time", Settings.ACTION_DATE_SETTINGS, new String[0], "", "", "Date & time", SafetyClass.SAFE_AUTO,
            new String[]{"date and time", "time setting", "24 hour format"}));
        c.add(new SettingSpec("accessibility", "Accessibility Settings", Settings.ACTION_ACCESSIBILITY_SETTINGS, new String[0], "", "", "Accessibility", SafetyClass.SAFE_AUTO,
            new String[]{"accessibility", "talkback"}));
        c.add(new SettingSpec("developer_options", "Developer Options (Safe Open Only)", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, new String[0], "", "", "Developer options", SafetyClass.OPEN_ONLY_SENSITIVE,
            new String[]{"developer options", "usb debugging", "wireless debugging"}));
        c.add(new SettingSpec("storage", "Storage & Space Cleanup", Settings.ACTION_INTERNAL_STORAGE_SETTINGS, new String[0], "", "", "Storage", SafetyClass.SAFE_AUTO,
            new String[]{"storage setting", "phone storage", "internal storage"}));
        c.add(new SettingSpec("about_device", "About Device (OnePlus 11R 5G)", Settings.ACTION_DEVICE_INFO_SETTINGS, new String[0], "", "", "About device", SafetyClass.SAFE_AUTO,
            new String[]{"about device", "about phone", "device info", "software update", "oxygenos update", "system update"}));

        return c;
    }
}
