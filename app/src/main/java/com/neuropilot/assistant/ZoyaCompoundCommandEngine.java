package com.neuropilot.assistant;

import android.app.WallpaperManager;
import android.content.Context;
import android.content.Intent;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Advanced Single-Command Compound Phone Controller.
 * Executes single or chained Hinglish/Hindi/Urdu/English commands atomically:
 * - Direct YouTube video resolution with exact &t=XXs timestamp jump (skips ads & overrides playing video)
 * - Direct Local Phone / My Files audio playback with exact millisecond seekTo()
 * - Full phone hardware & settings control (Wi-Fi, Bluetooth, Data, Torch, Brightness %, Volume %, Silent/Mute, Dark Mode, Battery Saver, Auto-Rotate, Alarm, Apps, WhatsApp, Calls, SMS, Navigation, Seek, Skip Ad)
 */
final class ZoyaCompoundCommandEngine {
    static final class TimeSpec {
        final int seconds;
        final boolean isAbsolute;
        final boolean isForward;
        final String matchedText;
        TimeSpec(int seconds, boolean isAbsolute, boolean isForward, String matchedText) {
            this.seconds = seconds;
            this.isAbsolute = isAbsolute;
            this.isForward = isForward;
            this.matchedText = matchedText;
        }
    }

    private static final Pattern SPLIT_P = Pattern.compile(
        "(?:\\s*,\\s*|\\s*;\\s*|\\s*&&\\s*|\\s+(?:aur|or|and|then|phir|fir|uske\\s+baad|और|फिर|उसके\\s+बाद)\\s+)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern TIME_MMSS_P = Pattern.compile(
        "\\b(\\d{1,2})\\s*:\\s*(\\d{2})\\b"
    );
    private static final Pattern TIME_MIN_SEC_P = Pattern.compile(
        "(\\d{1,2})\\s*(?:minutes|minute|mins|min|मिनट)\\s*(?:(?:aur|and)?\\s*(\\d{1,2})\\s*(?:seconds|second|secs|sec|s|सेकंड|سیکنڈ))?",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern TIME_SEC_P = Pattern.compile(
        "(\\d{1,4})\\s*(?:seconds|second|secs|sec|सेकंड|سیکنڈ)(?:\\s*(?:ki|ka|ke)?\\s*(?:tim\\w*|time))?",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern BRIGHT_NUM_P = Pattern.compile(
        "(?:brightness|ब्राइटनेस)\\s*(?:ko|to|at|par|pe)?\\s*(\\d{1,3})\\s*%?",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern VOL_NUM_P = Pattern.compile(
        "(?:volume|vol|awaz|aawaz|आवाज|वॉल्यूम)\\s*(?:ko|to|at|par|pe)?\\s*(\\d{1,3})\\s*%?",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern OPEN_APP_P = Pattern.compile(
        "^(?:open|kholo|launch|start|chalu\\s+karo)\\s+([a-z0-9 ._-]{2,32})$|^([a-z0-9 ._-]{2,32})\\s+(?:app\\s+)?(?:open|kholo|khol\\s+do|launch\\s+karo|chalao)$",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern SEEK_TAIL_STRIP_P = Pattern.compile(
        "(?:\\b\\d{1,2}\\s*:\\s*\\d{2}\\b|\\b\\d{1,4}\\s*(?:min\\w*|minute\\w*|sec\\w*|second\\w*|मिनट|सेकंड|سیکنڈ).*$)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private final Context ctx;
    private final ZoyaDeviceController deviceCtrl;
    private final ZoyaDeepResearch deepResearch;
    private final Consumer<String> speaker;
    private ZoyaCommController commCtrl;
    private ZoyaAutonomousWebAgent webAgent;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService cmdExec = Executors.newSingleThreadExecutor();
    private volatile AbuzarVault cachedVault;
    private volatile AbuzarBrainApi cachedBrainApi;

    ZoyaCompoundCommandEngine(
        Context ctx,
        ZoyaDeviceController deviceCtrl,
        ZoyaDeepResearch deepResearch,
        Consumer<String> speaker
    ) {
        this.ctx = ctx.getApplicationContext();
        this.deviceCtrl = deviceCtrl;
        this.deepResearch = deepResearch;
        this.speaker = speaker;
    }

    void setCommController(ZoyaCommController commCtrl) {
        this.commCtrl = commCtrl;
    }

    void setWebAgent(ZoyaAutonomousWebAgent agent) {
        this.webAgent = agent;
    }

    private AbuzarVault sharedVault() {
        if (cachedVault == null) cachedVault = new AbuzarVault(ctx);
        return cachedVault;
    }

    private AbuzarBrainApi sharedBrainApi() {
        if (cachedBrainApi == null) cachedBrainApi = new AbuzarBrainApi(ctx, sharedVault());
        return cachedBrainApi;
    }

    void shutdown() {
        cmdExec.shutdownNow();
    }

    private void announce(String msg) {
        if (msg == null || msg.isBlank()) return;
        AbuzarBus.log("ai", msg);
        if (speaker != null && !AbuzarBus.liveActive) speaker.accept(msg);
    }

    private static boolean isConversationalQuestion(String raw) {
        if (raw == null) return false;
        String low = raw.toLowerCase(Locale.ROOT).trim();
        if (low.endsWith("?")) return true;
        return low.contains("kya hai") || low.contains("kya hota") || low.contains("kaise kaam")
            || low.contains("kaise grow") || low.contains("kyun ") || low.contains("kyon ")
            || low.contains("what is") || low.contains("how to") || low.contains("why is")
            || low.contains("explain ") || low.contains("definition") || low.contains("formula")
            || low.contains("gemini flash") || low.contains("3.8 flash") || low.contains("2.5 flash");
    }

    private static boolean hasActionVerb(String low) {
        return low.contains("on") || low.contains("off") || low.contains("chalu") || low.contains("band")
            || low.contains("karo") || low.contains("kro") || low.contains("kar do") || low.contains("kholo")
            || low.contains("khol do") || low.contains("open") || low.contains("set") || low.contains("kam")
            || low.contains("zyada") || low.contains("badha") || low.contains("full") || low.contains("max")
            || low.contains("low") || low.contains("high") || low.contains("jala") || low.contains("bujha")
            || low.contains("toggle") || low.contains("enable") || low.contains("disable")
            || low.contains("कम") || low.contains("ज्यादा") || low.contains("खोलो") || low.contains("करो") || low.contains("बंद");
    }

    boolean handle(String raw) {
        if (raw == null || raw.isBlank()) return false;
        if (isConversationalQuestion(raw)) return false;
        String trimmed = raw.trim().replaceAll("(?i)\\byou\\s+tube\\b", "youtube");
        List<String> steps = buildMergedSteps(trimmed);
        if (steps.isEmpty()) return false;

        boolean hasCompound = steps.size() > 1;
        boolean anyDirect = false;
        for (String st : steps) {
            if (isFusedMediaCommand(st) || canHandleSingle(st)) {
                anyDirect = true;
                break;
            }
        }
        if (!anyDirect) return false;
        if (!hasCompound && !isFusedMediaCommand(steps.get(0)) && !canHandleSingle(steps.get(0))) {
            return false;
        }

        AbuzarBus.log("me", trimmed);
        cmdExec.execute(() -> {
            String summary = executeStepsSync(steps);
            if (!summary.isEmpty()) {
                announce(summary);
            }
        });
        return true;
    }

    /** Synchronous entry point for Gemini Live tool (`run_compound_command`). */
    String executeAndReport(String raw) {
        if (raw == null || raw.isBlank()) return "Empty command.";
        List<String> steps = buildMergedSteps(raw.trim().replaceAll("(?i)\\byou\\s+tube\\b", "youtube"));
        if (steps.isEmpty()) return "Koi actionable phone control step nahi mila.";
        String res = executeStepsSync(steps);
        return res.isEmpty() ? "Command process nahi ho paaya." : res;
    }

    private List<String> buildMergedSteps(String raw) {
        String[] parts = SPLIT_P.split(raw);
        List<String> merged = new ArrayList<>();
        for (String p : parts) {
            String s = p == null ? "" : p.trim();
            if (s.isEmpty()) continue;
            // If this clause is just a timestamp/skip/play modifier (e.g. "49 second pr skip kro", "play kro"),
            // fuse it into the preceding YouTube/Music step instead of executing a broken separate step!
            if (!merged.isEmpty()) {
                String prev = merged.get(merged.size() - 1);
                if (isMediaLaunchStep(prev) && (isPureSeekOrPlayModifier(s) || isPlayResumeOnly(s))) {
                    merged.set(merged.size() - 1, prev + " " + s);
                    continue;
                }
                // Fuse "open youtube" + "honey singh play karo" into 1 direct YouTube command!
                if (isBareYouTubeOpen(prev) && (isMediaLaunchStep(s) || s.toLowerCase(Locale.ROOT).contains("play") || s.toLowerCase(Locale.ROOT).contains("chalao") || s.toLowerCase(Locale.ROOT).contains("bajao"))) {
                    merged.set(merged.size() - 1, "youtube par " + s);
                    continue;
                }
            }
            merged.add(s);
        }
        return merged;
    }

    private boolean isBareYouTubeOpen(String s) {
        String low = s.toLowerCase(Locale.ROOT).trim();
        return low.equals("youtube open") || low.equals("open youtube") || low.equals("youtube kholo")
            || low.equals("youtube open karo") || low.equals("youtube open kro") || low.equals("yt kholo")
            || low.equals("youtube chalu karo");
    }

    private boolean isPlayResumeOnly(String s) {
        String low = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\s]", "").trim();
        return low.equals("play") || low.equals("play karo") || low.equals("play kro")
            || low.equals("chalao") || low.equals("chala do") || low.equals("start") || low.equals("start karo");
    }

    private boolean isPureSeekOrPlayModifier(String s) {
        String low = s.toLowerCase(Locale.ROOT);
        TimeSpec ts = extractTimestamp(s);
        if (ts == null) return false;
        boolean mentionsNewApp = low.contains("youtube") || low.contains("spotify") || low.contains("local")
            || low.contains("wifi") || low.contains("bluetooth") || low.contains("brightness") || low.contains("volume");
        return !mentionsNewApp;
    }

    private boolean isMediaLaunchStep(String s) {
        String low = s.toLowerCase(Locale.ROOT);
        if (isConversationalQuestion(low) || low.contains("channel") || low.contains("stats") || low.contains("subscriber")) return false;
        boolean hasPlatform = low.contains("youtube") || low.contains("yt ") || low.contains("यूट्यूब")
            || low.contains("spotify") || low.contains("local") || low.contains("my file")
            || low.contains("phone me") || low.contains("phone mein") || low.contains("offline music");
        boolean hasPlayAction = low.contains("play") || low.contains("chalao") || low.contains("chala ")
            || low.contains("bajao") || low.contains("laga") || low.contains("sunao")
            || low.contains("चलाओ") || low.contains("बजाओ") || low.contains("लगा");
        boolean hasMediaNoun = low.contains("music") || low.contains("song") || low.contains("gana") || low.contains("gaana")
            || low.contains("trailer") || low.contains("video") || low.contains("गाना") || low.contains("म्यूजिक");
        return (hasPlatform && hasPlayAction) || (hasPlatform && hasMediaNoun && (low.contains("pr ") || low.contains("par ") || low.contains("pe ") || low.contains("me ") || low.contains("mein ") || low.contains("se ")));
    }

    private boolean isFusedMediaCommand(String s) {
        return isMediaLaunchStep(s);
    }

    private boolean canHandleSingle(String s) {
        String low = s.toLowerCase(Locale.ROOT);
        if (isConversationalQuestion(low)) return false;
        boolean act = hasActionVerb(low);
        return isMediaLaunchStep(s)
            || isStandaloneSeekCommand(s)
            || BRIGHT_NUM_P.matcher(s).find()
            || VOL_NUM_P.matcher(s).find()
            || ((low.contains("brightness") || low.contains("ब्राइटनेस")) && act)
            || ((low.contains("volume") || low.contains("awaz") || low.contains("aawaz")) && act)
            || low.equals("mute") || low.equals("unmute") || low.contains("silent mode") || low.contains("phone silent") || low.contains("vibrate mode") || low.contains("ring mode")
            || ((low.contains("torch") || low.contains("flashlight") || (low.contains("flash") && !low.contains("gemini"))) && act)
            || ((low.contains("wifi") || low.contains("wi-fi") || low.contains("bluetooth") || low.contains("hotspot") || low.contains("mobile data")) && act)
            || low.contains("data on") || low.contains("data off")
            || low.contains("sim on") || low.contains("sim off") || low.contains("sim setting")
            || ((low.contains("wallpaper") || low.contains("वॉलपेपर")) && act)
            || ((low.contains("battery saver") || low.contains("बैटरी सेवर") || low.contains("dark mode") || low.contains("डार्क मोड") || low.contains("auto rotate")) && act)
            || low.contains("airplane mode") || low.contains("flight mode")
            || low.contains("dnd") || low.contains("do not disturb")
            || low.contains("location on") || low.contains("location off") || low.contains("gps setting")
            || low.contains("open settings") || low.contains("phone setting") || low.contains("सेटिंग्स खोलो")
            || low.contains("google open") || low.contains("google kholo") || low.contains("गूगल ओपन")
            || low.contains("skip ad") || low.contains("ad skip")
            || low.equals("pause") || low.contains("pause music") || low.contains("music pause") || low.contains("pause song") || low.contains("video pause") || low.contains("gana roko") || low.contains("music roko")
            || low.contains("stop music") || low.contains("music stop") || low.contains("music band") || low.contains("gana band") || low.contains("audio band")
            || low.contains("resume music") || low.contains("music resume") || low.contains("video play")
            || low.contains("next song") || low.contains("next track") || low.contains("agla gana")
            || low.contains("previous song") || low.contains("pichla gana")
            || low.contains("screenshot") || low.contains("lock screen") || low.contains("phone lock")
            || low.contains("home screen") || low.equals("go home") || low.equals("back") || low.contains("back karo")
            || low.contains("slide up") || low.contains("slide down") || low.contains("slide left") || low.contains("slide right")
            || (low.contains("pyq") && (low.contains("research") || low.contains("website") || low.contains("download") || low.contains("neet")));
    }

    private boolean isStandaloneSeekCommand(String s) {
        TimeSpec ts = extractTimestamp(s);
        if (ts == null) return false;
        String low = s.toLowerCase(Locale.ROOT);
        return low.contains("skip") || low.contains("seek") || low.contains("aage") || low.contains("forward")
            || low.contains("shift") || low.contains("peeche") || low.contains("piche") || low.contains("back")
            || low.contains("rewind") || low.contains("jump") || low.contains("tim") || low.contains("par ") || low.contains("pr ");
    }

    static TimeSpec extractTimestamp(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String low = raw.toLowerCase(Locale.ROOT);
        boolean isBackward = low.contains("piche") || low.contains("peeche") || low.contains("rewind") || low.contains("पीछे");
        boolean isRelativeFwd = low.contains("aage") || low.contains("forward") || low.contains("आगे");
        boolean isRelative = isBackward || isRelativeFwd;
        // "49 second ki timing par skip karo" / "49 second par" = absolute jump to 0:49!
        boolean explicitAbsolute = low.contains("tim") || low.contains("par") || low.contains("pr") || low.contains("pe") || low.contains("at ");
        boolean isAbsolute = !isRelative || explicitAbsolute;
        if (isBackward) isAbsolute = false;

        Matcher mmss = TIME_MMSS_P.matcher(raw);
        if (mmss.find()) {
            int mins = ZoyaSafeUtil.parseIntClamped(mmss.group(1), 0, 0, 180);
            int secs = ZoyaSafeUtil.parseIntClamped(mmss.group(2), 0, 0, 59);
            return new TimeSpec(mins * 60 + secs, !isBackward && !isRelativeFwd, !isBackward, mmss.group(0));
        }
        Matcher ms = TIME_MIN_SEC_P.matcher(raw);
        if (ms.find()) {
            int mins = ZoyaSafeUtil.parseIntClamped(ms.group(1), 0, 0, 180);
            int secs = (ms.group(2) != null && !ms.group(2).isEmpty()) ? ZoyaSafeUtil.parseIntClamped(ms.group(2), 0, 0, 59) : 0;
            return new TimeSpec(mins * 60 + secs, isAbsolute, !isBackward, ms.group(0));
        }
        Matcher sc = TIME_SEC_P.matcher(raw);
        if (sc.find()) {
            int secs = ZoyaSafeUtil.parseIntClamped(sc.group(1), 0, 0, 7200);
            return new TimeSpec(secs, isAbsolute, !isBackward, sc.group(0));
        }
        return null;
    }

    private String executeStepsSync(List<String> steps) {
        List<String> reports = new ArrayList<>();
        String finalState = "verified";
        for (int i = 0; i < steps.size(); i++) {
            String step = steps.get(i);
            AbuzarBus.publishControlStatus("running", (i + 1) + "/" + steps.size() + " " + step);
            String out = executeSingleStep(step);
            if (out != null && !out.isBlank()) {
                reports.add(out);
                String up = out.toUpperCase(Locale.ROOT);
                if (up.startsWith("FAILED:") || up.contains("NAHI HO PAAYA")) {
                    finalState = "failed";
                } else if (up.startsWith("PERMISSION_REQUIRED:")) {
                    finalState = "permission_required";
                } else if (up.startsWith("YOUTUBE_SEARCH_OPENED:") || up.startsWith("HANDOFF:")) {
                    finalState = "handoff";
                }
            }
            if (i < steps.size() - 1) {
                try { Thread.sleep(650L); } catch (Exception ignored) {}
            }
        }
        String joined = String.join(" | ", reports);
        if (!joined.isEmpty()) {
            AbuzarBus.publishControlStatus(finalState, joined);
        }
        return joined;
    }

    private String executeSingleStep(String s) {
        String low = s.toLowerCase(Locale.ROOT).trim();

        // 1) Fused YouTube / Local Phone / Spotify Media + Exact Timestamp Jump
        if (isMediaLaunchStep(s)) {
            return executeMediaLaunchWithTimestamp(s);
        }

        // 2) Standalone Seek / Skip to Timestamp (e.g. "49 second ki timing par skip karo")
        if (isStandaloneSeekCommand(s)) {
            TimeSpec ts = extractTimestamp(s);
            if (ts != null) {
                if (commCtrl != null) {
                    return commCtrl.seekActiveMedia(ts.seconds, ts.isAbsolute, ts.isForward);
                }
                return executeFallbackSeek(ts.seconds, ts.isForward);
            }
        }

        // 3) Skip Ad on YouTube
        if (low.contains("skip ad") || low.contains("ad skip")) {
            boolean skipped = ZoyaAccessibilityService.isConnected()
                && (ZoyaAccessibilityService.clickTextOnScreen("Skip") || ZoyaAccessibilityService.clickTextOnScreen("Skip ad"));
            return skipped ? "YouTube ad skip kar diya hai." : "Abhi screen par Skip Ad button visible nahi hai.";
        }

        // 4) Volume controls (exact %, full, kam, mute, silent, vibrate, ring)
        Matcher vm = VOL_NUM_P.matcher(s);
        if (vm.find()) {
            int pct = ZoyaSafeUtil.parseIntClamped(vm.group(1), 50, 0, 100);
            return setMediaVolumePercent(pct);
        }
        if (low.contains("volume full") || low.contains("volume max") || low.contains("awaz full")) {
            return setMediaVolumePercent(100);
        }
        if (low.contains("volume kam") || low.contains("volume low") || low.contains("awaz kam")) {
            return setMediaVolumePercent(25);
        }
        if (low.contains("volume zyada") || low.contains("volume badha") || low.contains("volume up")) {
            return setMediaVolumePercent(85);
        }
        if (low.contains("mute") || low.contains("silent mode") || low.contains("phone silent")) {
            return setRingerModeSafe(AudioManager.RINGER_MODE_SILENT, "Phone Silent/Mute mode par kar diya hai.");
        }
        if (low.contains("vibrate mode")) {
            return setRingerModeSafe(AudioManager.RINGER_MODE_VIBRATE, "Phone Vibrate mode par kar diya hai.");
        }
        if (low.contains("ring mode") || low.contains("unmute")) {
            return setRingerModeSafe(AudioManager.RINGER_MODE_NORMAL, "Phone Ring/Normal mode restore kar diya hai.");
        }

        // 5) Brightness controls
        Matcher br = BRIGHT_NUM_P.matcher(s);
        if (br.find()) {
            int pct = ZoyaSafeUtil.parseIntClamped(br.group(1), 50, 5, 100);
            return setBrightnessPercent(pct);
        }
        if (low.contains("brightness kam") || low.contains("ब्राइटनेस कम") || low.contains("brightness low")) {
            return setBrightnessPercent(25);
        }
        if (low.contains("brightness zyada") || low.contains("brightness badha") || low.contains("brightness full") || low.contains("ब्राइटनेस ज्यादा")) {
            return setBrightnessPercent(95);
        }

        // 5b) Hardware-verified Torch ON/OFF (v16 CameraManager.TorchCallback confirmation)
        if ((low.contains("torch") || low.contains("flash") || low.contains("flashlight"))
            && (low.contains("on") || low.contains("off") || low.contains("jala") || low.contains("chalu") || low.contains("band") || low.contains("bujha"))) {
            boolean turnOn = low.contains("on") || low.contains("jala") || low.contains("chalu");
            return setTorchVerified(turnOn);
        }

        // 6) Wi-Fi / Bluetooth / Mobile Data / Hotspot / Airplane / DND / Location
        if (low.contains("wifi") || low.contains("wi-fi")) {
            if (deviceCtrl != null) {
                boolean off = low.contains("off") || low.contains("band");
                boolean on = low.contains("on") || low.contains("chalu") || low.contains("enable");
                if (on || off) return deviceCtrl.executePhoneControl(off ? "wifi_off" : "wifi_on", "");
                return deviceCtrl.openPhoneSettingDirect("wifi", false);
            }
        }
        if (low.contains("bluetooth")) {
            if (deviceCtrl != null) {
                boolean off = low.contains("off") || low.contains("band");
                boolean on = low.contains("on") || low.contains("chalu") || low.contains("enable");
                if (on || off) return deviceCtrl.executePhoneControl(off ? "bluetooth_off" : "bluetooth_on", "");
                return deviceCtrl.openPhoneSettingDirect("bluetooth", false);
            }
        }
        if (low.contains("mobile data") || low.contains("data on") || low.contains("data off")) {
            if (deviceCtrl != null) {
                boolean off = low.contains("off") || low.contains("band");
                return deviceCtrl.executePhoneControl(off ? "data_off" : "data_on", "");
            }
        }
        if (low.contains("hotspot")) {
            if (deviceCtrl != null) {
                String st = (low.contains("off") || low.contains("band")) ? "off" : ((low.contains("on") || low.contains("chalu")) ? "on" : "toggle");
                return deviceCtrl.openPhoneSettingDirect("hotspot", st);
            }
        }
        if (low.contains("airplane mode") || low.contains("flight mode") || low.contains("फ्लाइट मोड")) {
            if (deviceCtrl != null) {
                String st = (low.contains("off") || low.contains("band")) ? "off" : ((low.contains("on") || low.contains("chalu")) ? "on" : "toggle");
                return deviceCtrl.openPhoneSettingDirect("airplane", st);
            }
        }
        if (low.contains("dnd") || low.contains("do not disturb")) {
            if (deviceCtrl != null) {
                String st = (low.contains("off") || low.contains("band")) ? "off" : ((low.contains("on") || low.contains("chalu")) ? "on" : "open");
                return deviceCtrl.openPhoneSettingDirect("dnd", st);
            }
        }
        if (low.contains("location") || low.contains("gps")) {
            if (deviceCtrl != null) {
                String st = (low.contains("off") || low.contains("band")) ? "off" : ((low.contains("on") || low.contains("chalu")) ? "on" : "open");
                return deviceCtrl.openPhoneSettingDirect("location", st);
            }
        }

        if (low.contains("battery saver") || low.contains("बैटरी सेवर")) {
            boolean turnOff = low.contains("off") || low.contains("band");
            if (deviceCtrl != null) return deviceCtrl.openPhoneSettingDirect("battery_saver", turnOff ? "off" : "on");
        }
        if (low.contains("dark mode") || low.contains("डार्क मोड")) {
            boolean turnOff = low.contains("off") || low.contains("band");
            if (deviceCtrl != null) return deviceCtrl.openPhoneSettingDirect("dark_mode", turnOff ? "off" : "on");
        }
        if (low.contains("auto rotate") || low.contains("rotation")) {
            boolean turnOff = low.contains("off") || low.contains("band");
            if (deviceCtrl != null) return deviceCtrl.openPhoneSettingDirect("auto_rotate", turnOff ? "off" : "on");
        }
        if (low.contains("font size") || low.contains("font ") || low.contains("फ़ॉन्ट") || low.contains("फोंट")) {
            if (deviceCtrl != null) return deviceCtrl.openPhoneSettingDirect("font_size", "open");
        }
        if (low.contains("sim on") || low.contains("sim off") || low.contains("sim 1") || low.contains("sim 2") || low.contains("sim1") || low.contains("sim2") || low.contains("sim setting") || low.contains("सिम")) {
            if (deviceCtrl != null) {
                String simTgt = (low.contains("sim 2") || low.contains("sim2")) ? "sim2" : ((low.contains("sim 1") || low.contains("sim1")) ? "sim1" : "sim");
                String st = (low.contains("off") || low.contains("band")) ? "off" : ((low.contains("on") || low.contains("chalu")) ? "on" : "open");
                return deviceCtrl.openPhoneSettingDirect(simTgt, st);
            }
        }
        if (low.contains("nfc")) {
            if (deviceCtrl != null) {
                String st = (low.contains("off") || low.contains("band")) ? "off" : ((low.contains("on") || low.contains("chalu")) ? "on" : "toggle");
                return deviceCtrl.openPhoneSettingDirect("nfc", st);
            }
        }
        if (low.contains("wallpaper") || low.contains("वॉलपेपर")) {
            if (deviceCtrl != null) return deviceCtrl.openPhoneSettingDirect("wallpaper", "open");
        }
        // 7b) Complete OnePlus 11R 5G (OxygenOS 14/15) A-to-Z Settings Brain (73 settings!)
        if (deviceCtrl != null) {
            ZoyaOnePlusSettingsBrain.MatchResult opRes = ZoyaOnePlusSettingsBrain.resolve(s, "");
            if (opRes != null) {
                return deviceCtrl.openPhoneSettingDirect(s, opRes.desiredState());
            }
        }
        if (low.contains("open settings") || low.contains("phone setting") || low.contains("सेटिंग्स खोलो")) {
            return openSettingSafe(Settings.ACTION_SETTINGS, Settings.ACTION_SETTINGS, "Phone Settings khol di hain.");
        }

        // 7b2) Owner-Aware Dual-Camera Intruder Shield Voice Commands
        if (low.contains("kisne chhua") || low.contains("kisne mera phone") || low.contains("phone kisne")
            || low.contains("intruder photo") || low.contains("intruder vault") || low.contains("किसने छुआ")) {
            return ZoyaIntruderVault.formatVoiceReport(ctx, sharedVault());
        }
        if ((low.contains("intruder") || low.contains("touch guard")) && low.contains("test")) {
            Intent ti = new Intent(ctx, AbuzarBackgroundService.class).setAction(AbuzarBackgroundService.ACTION_TEST_INTRUDER_CAPTURE);
            ZoyaSafeUtil.startForegroundServiceSafe(ctx, ti);
            return "🧪 Dual-Camera (Front + Back) Intruder Test start kar diya hai — 3 second mein photo chat aur Security Vault mein aa jayegi!";
        }
        if (low.contains("stealth guard") || low.contains("intruder guard on") || low.contains("touch guard on")) {
            sharedVault().setTouchGuardStealthMode(!low.contains("siren"));
            sharedVault().setTouchGuardCameraMode("both");
            Intent ti = new Intent(ctx, AbuzarBackgroundService.class).setAction(AbuzarBackgroundService.ACTION_TOGGLE_TOUCH_GUARD);
            ZoyaSafeUtil.startForegroundServiceSafe(ctx, ti);
            return "🛡️ Owner-Aware Dual-Camera Intruder Guard ON kar diya hai!";
        }

        // 7c) Human-Mind Episodic Memory Recall ("us din maine kya kaha tha / main bhool gaya") & Proactive Suggestions!
        if (ZoyaHumanMindMemory.isRecallQuery(s)) {
            AbuzarVault mv = sharedVault();
            return ZoyaHumanMindMemory.recallLikeHuman(ctx, mv, s);
        }
        if (ZoyaHumanMindMemory.isSuggestionQuery(s)) {
            AbuzarVault mv = sharedVault();
            return ZoyaHumanMindMemory.thinkAndSuggest(ctx, mv, sharedBrainApi(), s);
        }

        // 7d) Top 14 AI Apps & 32 Websites Single-Command Smart Hub!
        {
            AbuzarVault wv = sharedVault();
            String webRes = ZoyaWebAndAiAppsBrain.tryHandleNaturalCommand(ctx, wv, webAgent, s);
            if (webRes != null && !webRes.isBlank()) return webRes;
        }

        // 8) Local & External Media playback stop / pause / resume / next / previous
        if (commCtrl != null) {
            if (low.contains("stop music") || low.contains("music stop") || low.contains("music band") || low.contains("gana band") || low.contains("audio band")) {
                String r = commCtrl.controlLocalPlayback("stop");
                if (!r.isEmpty()) return r;
            } else if (low.equals("pause") || low.contains("pause music") || low.contains("music pause") || low.contains("pause song") || low.contains("video pause") || low.contains("gana roko") || low.contains("music roko")) {
                String r = commCtrl.controlLocalPlayback("pause");
                if (!r.isEmpty()) return r;
            } else if (low.contains("resume music") || low.contains("music resume") || low.contains("video play")) {
                String r = commCtrl.controlLocalPlayback("resume");
                if (!r.isEmpty()) return r;
            } else if (low.contains("next song") || low.contains("next track") || low.contains("agla gana")) {
                String r = commCtrl.controlLocalPlayback("next");
                if (!r.isEmpty()) return r;
            } else if (low.contains("previous song") || low.contains("pichla gana")) {
                String r = commCtrl.controlLocalPlayback("prev");
                if (!r.isEmpty()) return r;
            }
        }

        // 8a) Auto-Match & Execute Any Saved Custom Skill (Single-Command Skill Runner!)
        {
            AbuzarVault skVault = sharedVault();
            String skRes = ZoyaSkillForgeEngine.matchAndRunSkill(ctx, skVault, sharedBrainApi(), this, webAgent, s);
            if (skRes != null && !skRes.isBlank()) return skRes;
        }

        // 8b) Human Social Awareness + Autonomous Skill Forge & Workspace Tasks (Phone & PC!)
        if (low.contains("social awareness") || low.contains("awareness on") || low.contains("awareness off")) {
            boolean turnOff = low.contains("off") || low.contains("band");
            AbuzarVault v = sharedVault();
            v.setSocialAwarenessEnabled(!turnOff);
            AbuzarBus.setSocialAwarenessActive(!turnOff);
            return turnOff
                ? "🧠 Social Awareness OFF kar diya hai."
                : "🧠 Human Social Awareness ON kar diya hai — ab jab aap kisi aur se baat karenge toh main chup rahungi!";
        }
        if ((low.contains("pending task") || low.contains("task list") || low.contains("work report") || low.contains("report") || low.contains("folder bana"))
            && (low.contains("folder") || low.contains("save") || low.contains("desktop") || low.contains("banao") || low.contains("list"))) {
            AbuzarVault v = sharedVault();
            return ZoyaSkillForgeEngine.executeWorkspaceTask(ctx, v, sharedBrainApi(), s, "", "", "", "");
        }
        if ((low.contains("organize") || low.contains("sort")) && (low.contains("file") || low.contains("folder") || low.contains("download") || low.contains("desktop"))) {
            AbuzarVault v = sharedVault();
            return ZoyaSkillForgeEngine.executeWorkspaceTask(ctx, v, sharedBrainApi(), s, "", "", "", "");
        }
        if (low.contains("skill dikhao") || low.contains("saved skills") || low.contains("my skills") || low.contains("list skills")) {
            return ZoyaSkillForgeEngine.formatSkillsSummary(ctx);
        }
        if ((low.contains("skill banao") || low.contains("save skill") || low.contains("create skill")) && s.length() > 14) {
            return ZoyaSkillForgeEngine.saveSkill(ctx, s.replaceAll("(?i)(?:skill\\s+banao|save\\s+skill|create\\s+skill|zoya|ek)", "").trim(), "", s, low.contains("pc") ? "pc" : "phone");
        }
        if (low.contains("pc hud") || low.contains("ambient hud") || low.contains("system control hud")) {
            AbuzarVault v = sharedVault();
            ZoyaPcBridge.PcResult pr = ZoyaPcBridge.execute(ctx, v, "ambient_hud", "");
            return pr.message();
        }

        // 9) Autonomous Web Agent: Single-Command PYQ/Paper Download, Movie Ticket Booking, or Any-Website Auto Control!
        if (webAgent != null) {
            boolean wantsDownload = (low.contains("pyq") || low.contains("previous year") || low.contains("question paper")
                || low.contains("sample paper") || low.contains("ncert") || low.contains("notes"))
                && (low.contains("download") || low.contains("nikal") || low.contains("paper") || low.contains("pdf"));
            if (wantsDownload) {
                return webAgent.startTaskAsync(s, "", "download");
            }
            boolean wantsTicket = (low.contains("ticket") || low.contains("टिकट") || low.contains("bookmyshow") || low.contains("showtime"))
                && (low.contains("book") || low.contains("बुक") || low.contains("karo") || low.contains("kro") || low.contains("movie"));
            if (wantsTicket) {
                return webAgent.startTaskAsync(s, "", "movie");
            }
            boolean wantsWebAuto = (low.contains("website") || low.contains("site") || low.contains("browser")
                || low.contains("day select") || low.contains("date select") || low.contains("din select") || low.contains("tarikh select"))
                && (low.contains("open") || low.contains("select") || low.contains("click") || low.contains("book")
                    || low.contains("download") || low.contains("karo") || low.contains("kro") || low.contains("chalao"));
            if (wantsWebAuto) {
                return webAgent.startTaskAsync(s, "", "browse");
            }
        }
        if (low.contains("pyq") && (low.contains("research") || low.contains("website") || low.contains("download") || low.contains("neet"))) {
            if (deepResearch != null) {
                deepResearch.runResearch(s + " — top verified websites and direct free PYQ PDF download guide");
                return "Deep Research start kar di hai.";
            }
        }
        if (low.contains("google open") || low.contains("google kholo") || low.contains("गूगल ओपन")) {
            Intent g = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { ctx.startActivity(g); } catch (Exception ignored) {}
            return "Google open kar diya hai.";
        }

        // 10) Delegate to commCtrl (WhatsApp, Call, SMS, Open App) & deviceCtrl (Torch, Media keys, Nav, Lock, Screenshot)
        if (commCtrl != null) {
            Matcher om = OPEN_APP_P.matcher(s);
            if (om.find()) {
                String app = om.group(1) != null ? om.group(1) : om.group(2);
                if (app != null && !app.isBlank()) {
                    return commCtrl.openAppDirect(app.trim());
                }
            }
            if (commCtrl.handle(s)) return "";
        }
        if (deviceCtrl != null && deviceCtrl.handle(s)) {
            return "";
        }
        return "";
    }

    private String executeMediaLaunchWithTimestamp(String raw) {
        String low = raw.toLowerCase(Locale.ROOT);
        TimeSpec ts = extractTimestamp(raw);
        int startSec = (ts != null && ts.seconds > 0) ? ts.seconds : 0;

        String platform;
        if (low.contains("my file") || low.contains("file manager")) {
            platform = "my_files";
        } else if (low.contains("local") || low.contains("phone me") || low.contains("phone mein") || low.contains("phone ka") || low.contains("offline")) {
            platform = "local_phone";
        } else if (low.contains("spotify")) {
            platform = "spotify";
        } else if (low.contains("youtube music") || low.contains("yt music")) {
            platform = "youtube_music";
        } else if (low.contains("youtube") || low.contains("yt ") || low.contains("यूट्यूब") || low.contains("trailer") || low.contains("video")) {
            platform = "youtube";
        } else {
            platform = "local_phone";
        }

        String cleanedQuery = cleanMediaQuery(raw);
        if (commCtrl != null) {
            return commCtrl.playMusicDirect(cleanedQuery, platform, startSec);
        }
        Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(cleanedQuery)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        try { ctx.startActivity(web); } catch (Exception ignored) {}
        return "YouTube search khol diya hai: " + cleanedQuery;
    }

    static String cleanMediaQuery(String raw) {
        if (raw == null) return "";
        String s = SEEK_TAIL_STRIP_P.matcher(raw).replaceAll(" ");
        s = s.replaceAll("(?i)\\b(zoya|hey\\s+zoya|please|youtube\\s+music|yt\\s+music|youtube|yt|spotify|my\\s+files|file\\s+manager|local\\s+phone|local\\s+music|local|phone\\s+me|phone\\s+mein|phone\\s+ka|mere\\s+phone|offline|open\\s+karke|open\\s+kro|open\\s+karo|khol\\s+ke|kholo|par|pr|pe|mein|me|on|ka|ki|ke|ek|ye|yeh|music|song|songs|gaana|gana|video|play\\s+karo|play\\s+kro|play|chalao|chala\\s+do|bajao|laga\\s+do|lagao|sunao|search\\s+karo|skip\\s+karo|skip\\s+kro|skip|seek|shift|timi|timing|time|aur|or|and|then|phir|fir|karo|kro)\\b", " ");
        s = s.replaceAll("(यूट्यूब|पर|में|का|की|के|गाना|म्यूजिक|चलाओ|बजाओ|लगा\\s*दो|स्किप|करो|और|फिर)", " ");
        s = s.replaceAll("[,.;:!?]+", " ").replaceAll("\\s+", " ").trim();
        return s;
    }

    private String executeFallbackSeek(int sec, boolean forward) {
        int safeSec = Math.max(5, Math.min(300, sec));
        int taps = Math.max(1, Math.round(safeSec / 10f));
        float w = ctx.getResources().getDisplayMetrics().widthPixels;
        float h = ctx.getResources().getDisplayMetrics().heightPixels;
        float tx = forward ? (w * 0.80f) : (w * 0.20f);
        float ty = h * 0.22f;

        if (ZoyaAccessibilityService.isConnected()) {
            ZoyaAccessibilityService.tapAt(tx, ty);
            for (int k = 0; k < taps; k++) {
                final long delay = 140L + (k * 165L);
                main.postDelayed(() -> ZoyaAccessibilityService.tapAt(tx, ty), delay);
            }
            return "Video " + safeSec + " second " + (forward ? "aage" : "peeche") + " shift kar diya hai.";
        }
        return "Video seek karne ke liye Accessibility Service ON karein.";
    }

    private String setMediaVolumePercent(int pct) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                int target = Math.round((pct / 100f) * max);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI);
                int actual = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                if (actual == target) {
                    return "VERIFIED: Media volume " + pct + "% par set aur verify ho gaya.";
                }
                return "FAILED: Volume " + pct + "% set verify nahi hua (current " + actual + "/" + max + ").";
            }
        } catch (Exception ignored) {}
        return "FAILED: Volume adjust nahi ho paaya.";
    }

    private String setTorchVerified(boolean on) {
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return "FAILED: CameraManager unavailable.";
            String rearId = null;
            for (String cid : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(cid);
                Boolean hasFlash = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(hasFlash) && facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    rearId = cid;
                    break;
                }
            }
            if (rearId == null) return "FAILED: Phone mein rear flashlight nahi mili.";
            final String targetCam = rearId;
            final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
            final boolean[] confirmed = {false};
            final boolean[] issued = {false};
            CameraManager.TorchCallback cb = new CameraManager.TorchCallback() {
                @Override
                public void onTorchModeChanged(String cameraId, boolean enabled) {
                    if (issued[0] && targetCam.equals(cameraId) && enabled == on) {
                        confirmed[0] = true;
                        latch.countDown();
                    }
                }
            };
            cm.registerTorchCallback(cb, main);
            try {
                issued[0] = true;
                cm.setTorchMode(targetCam, on);
                latch.await(2500L, java.util.concurrent.TimeUnit.MILLISECONDS);
            } finally {
                try { cm.unregisterTorchCallback(cb); } catch (Exception ignored) {}
            }
            return confirmed[0]
                ? ("VERIFIED: Flashlight hardware " + (on ? "ON" : "OFF") + " confirm ho gaya.")
                : ("HANDOFF: Flashlight " + (on ? "ON" : "OFF") + " command bhej di (camera busy ho sakta hai).");
        } catch (Exception e) {
            return "FAILED: Flashlight toggle nahi ho paaya (" + e.getClass().getSimpleName() + ").";
        }
    }

    private String setRingerModeSafe(int mode, String okMsg) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                am.setRingerMode(mode);
                return okMsg;
            }
        } catch (Exception ignored) {}
        return openSettingSafe(Settings.ACTION_SOUND_SETTINGS, Settings.ACTION_SETTINGS, "Sound settings khol di hain.");
    }

    private String setBrightnessPercent(int pct) {
        int val = Math.round((pct / 100f) * 255f);
        if (ZoyaShizukuBridge.isReady()) {
            ZoyaShizukuBridge.execShell("settings put system screen_brightness_mode 0 && settings put system screen_brightness " + val, 2000L);
            return "Brightness " + pct + "% par set kar di hai.";
        }
        try {
            if (Settings.System.canWrite(ctx)) {
                Settings.System.putInt(ctx.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                boolean ok = Settings.System.putInt(ctx.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, val);
                int readBack = Settings.System.getInt(ctx.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, -1);
                if (ok && readBack == val) {
                    return "VERIFIED: Brightness " + pct + "% par set aur verify ho gayi.";
                }
                return "HANDOFF: Brightness " + pct + "% write hui (adaptive brightness override ho sakta hai).";
            }
        } catch (Exception ignored) {}
        return openSettingSafe(Settings.ACTION_DISPLAY_SETTINGS, Settings.ACTION_SETTINGS, "Brightness control ke liye Display Settings khol di hain.");
    }

    private String openSettingSafe(String primary, String fallback, String msg) {
        try {
            ctx.startActivity(new Intent(primary).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            try { ctx.startActivity(new Intent(fallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) {}
        }
        return msg;
    }
}
