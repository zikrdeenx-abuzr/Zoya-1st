package com.neuropilot.assistant;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.telecom.TelecomManager;
import android.telephony.SmsManager;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ZoyaCommController {
    private static final Pattern WA_CALL_1 = Pattern.compile(
        "(?:whatsapp|wa)\\s+(video\\s+)?(?:call|phone)\\s+(?:karo|kro|lagao|milao|to|kar)?\\s*(.+)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern WA_CALL_2 = Pattern.compile(
        "^(.+?)\\s+(?:ko\\s+)?(?:whatsapp|wa)\\s+(video\\s+)?(?:call|phone)\\s*(?:karo|kro|lagao|milao|kar)?[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern WA_HI_1 = Pattern.compile(
        "(?:whatsapp|wa)\\s+(?:par|pe|mein|me)?\\s*(.+?)\\s+(?:ko\\s+)?(?:bhejo|message\\s+bhejo|msg\\s+bhejo|message\\s+dal\\s+do|msg\\s+dal\\s+do|likho|send\\s+karo|msg\\s+karo|message\\s+karo)(?:\\s+ki)?[\\s:,.-]+(.+)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern WA_HI_2 = Pattern.compile(
        "^(.+?)\\s+ko\\s+(?:whatsapp|wa)(?:\\s+(?:par|pe|mein|me))?\\s+(?:message\\s+bhejo|msg\\s+bhejo|message\\s+dal\\s+do|msg\\s+dal\\s+do|message\\s+karo|msg\\s+karo|bhejo|send\\s+karo|likho)(?:\\s+ki)?[\\s:,.-]+(.+)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern WA_EN_P = Pattern.compile(
        "(?:send\\s+)?(?:a\\s+)?(?:whatsapp|wa)\\s+(?:message\\s+)?to\\s+(.+?)\\s+(?:saying|that|:|-)[\\s:,.-]*(.+)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern SMS_HI_1 = Pattern.compile(
        "(?:sms|text\\s+message|text|message)\\s+(?:par|pe|mein|me)?\\s*(.+?)\\s+(?:ko\\s+)?(?:bhejo|dal\\s+do|send\\s+karo|karo|likho)(?:\\s+ki)?[\\s:,.-]+(.+)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern SMS_HI_2 = Pattern.compile(
        "^(.+?)\\s+ko\\s+(?:sms|text\\s+message|text|normal\\s+message|message)\\s+(?:bhejo|dal\\s+do|send\\s+karo|karo|likho)(?:\\s+ki)?[\\s:,.-]+(.+)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern SMS_EN_P = Pattern.compile(
        "(?:send\\s+)?(?:an?\\s+)?(?:sms|text\\s+message|text)\\s+to\\s+(.+?)\\s+(?:saying|that|:|-)[\\s:,.-]*(.+)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern CALL_HI_P = Pattern.compile(
        "^(.+?)\\s+ko\\s+(?:call|phone)\\s+(?:lagao|laga\\s+do|karo|kar\\s+do|milao|kro)[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern CALL_EN_P = Pattern.compile(
        "^(?:please\\s+)?(?:call|dial|phone)\\s+(.+?)[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern YT_PLAY_P = Pattern.compile(
        "(?:youtube\\s+music|yt\\s+music|youtube|spotify)\\s+(?:par|pe|mein|me|open\\s+karke)?\\s*(.+?)\\s*(?:chalao|bajao|play\\s+karo|sunao|lagao|search\\s+karo)?[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern PLAY_SONG_P = Pattern.compile(
        "^(?:play|chalao|bajao|sunao)\\s+(?:song|music|gaana|gana)?\\s*(.+?)(?:\\s+(?:on|par|pe)\\s+(youtube\\s+music|youtube|spotify))?[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern GOOGLE_SEARCH_P = Pattern.compile(
        "^(?:google\\s+(?:par|pe|mein|me)\\s+(.+?)\\s*(?:search\\s+karo|dhoondo|batao|kholo)?|search\\s+(?:on\\s+)?google\\s+(?:for\\s+)?(.+))[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern OPEN_APP_EN_P = Pattern.compile(
        "^(?:please\\s+)?(?:open|launch|start)\\s+(.+?)[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern OPEN_APP_HI_P = Pattern.compile(
        "^(.+?)\\s+(?:app\\s+)?(?:kholo|khol\\s+do|open\\s+karo|open\\s+kro|on\\s+karo|chalu\\s+karo)[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );

    private final Context ctx;
    private final AbuzarVault vault;
    private final Consumer<String> speaker;
    private com.neuropilot.assistant.repair.LocalMusic localMusicPlayer;
    private static final java.util.concurrent.ExecutorService ytResolveExec = java.util.concurrent.Executors.newCachedThreadPool();
    private volatile String lastYouTubeVideoId = "";
    private volatile String lastYouTubeTitle = "";
    private final ZoyaMediaSessionController mediaSessionCtrl;
    private volatile long lastCallPlacedMs = 0L;
    private volatile String lastCallPlacedNumber = "";

    void shutdown() {
        try { mediaSessionCtrl.shutdown(); } catch (Exception ignored) {}
    }

    void setLocalMusicPlayer(com.neuropilot.assistant.repair.LocalMusic player) {
        this.localMusicPlayer = player;
    }

    ZoyaCommController(Context ctx, AbuzarVault vault, Consumer<String> speaker) {
        this.ctx = ctx.getApplicationContext();
        this.mediaSessionCtrl = new ZoyaMediaSessionController(this.ctx);
        this.vault = vault;
        this.speaker = speaker;
    }

    private void reply(String text) {
        AbuzarBus.log("ai", text);
        speaker.accept(text);
    }

    boolean handle(String raw) {
        if (raw == null) return false;
        String t = raw.trim();
        com.neuropilot.assistant.repair.RepairCore.Intent repairIntent = com.neuropilot.assistant.repair.RepairCore.route(t);
        if (repairIntent == com.neuropilot.assistant.repair.RepairCore.Intent.LOCAL_MUSIC) {
            AbuzarBus.log("me", t);
            boolean wantsFiles = t.toLowerCase(Locale.ROOT).contains("file");
            reply(playLocalPhoneMusicDirect(t, wantsFiles));
            return true;
        }
        String low = t.toLowerCase(Locale.ROOT);

        // Phone storage file -> WhatsApp / Share / List handler (e.g. "phone se resume pdf nikal kar Papa ko whatsapp par bhej do")
        if ((low.contains("file") || low.contains("dike") || low.contains("pdf") || low.contains("photo") || low.contains("image") || low.contains("screenshot") || low.contains("resume") || low.contains("document") || low.contains("zip") || low.contains("apk") || low.contains("neuropilot"))
            && (low.contains("whatsapp") || low.contains("wa ") || low.contains("send") || low.contains("bhej") || low.contains("nikal"))
            && !low.contains("banao") && !low.contains("create") && !low.contains("bana do") && !low.contains("copy")) {
            AbuzarBus.log("me", t);
            String recipient = "";
            Matcher rm1 = Pattern.compile("(?:whatsapp|wa)\\s+(?:par|pe)?\\s*([a-zA-Z0-9\\u0900-\\u097f\\s]{2,26})\\s+ko\\b", Pattern.CASE_INSENSITIVE).matcher(t);
            Matcher rm2 = Pattern.compile("\\b([a-zA-Z0-9\\u0900-\\u097f]{2,22})\\s+ko\\s+(?:whatsapp|wa)", Pattern.CASE_INSENSITIVE).matcher(t);
            Matcher rm3 = Pattern.compile("\\bto\\s+([a-zA-Z0-9\\s]{2,24})\\s+(?:on|via)\\s+(?:whatsapp|wa)", Pattern.CASE_INSENSITIVE).matcher(t);
            if (rm1.find()) recipient = rm1.group(1).trim();
            else if (rm2.find()) recipient = rm2.group(1).trim();
            else if (rm3.find()) recipient = rm3.group(1).trim();
            String fileQ = t;
            if (!recipient.isEmpty()) fileQ = fileQ.replace(recipient, " ");
            String res = ZoyaPhoneFileFinder.findAndDispatchFile(ctx, vault, this, "send_whatsapp", fileQ, "any", recipient, "");
            reply(res);
            return true;
        }

        Matcher wc2 = WA_CALL_2.matcher(t);
        if (wc2.find()) {
            AbuzarBus.log("me", t);
            reply(makeWhatsAppCallDirect(wc2.group(1).trim(), wc2.group(2) != null));
            return true;
        }
        Matcher wc1 = WA_CALL_1.matcher(t);
        if (wc1.find()) {
            AbuzarBus.log("me", t);
            reply(makeWhatsAppCallDirect(wc1.group(2).trim(), wc1.group(1) != null));
            return true;
        }

        Matcher wm1 = WA_HI_1.matcher(t);
        if (wm1.find()) {
            AbuzarBus.log("me", t);
            reply(sendWhatsAppDirect(wm1.group(1).trim(), wm1.group(2).trim()));
            return true;
        }
        Matcher wm2 = WA_HI_2.matcher(t);
        if (wm2.find()) {
            AbuzarBus.log("me", t);
            reply(sendWhatsAppDirect(wm2.group(1).trim(), wm2.group(2).trim()));
            return true;
        }
        Matcher wm3 = WA_EN_P.matcher(t);
        if (wm3.find()) {
            AbuzarBus.log("me", t);
            reply(sendWhatsAppDirect(wm3.group(1).trim(), wm3.group(2).trim()));
            return true;
        }

        Matcher sm1 = SMS_HI_2.matcher(t);
        if (sm1.find() && !low.contains("whatsapp")) {
            AbuzarBus.log("me", t);
            reply(sendSmsDirect(sm1.group(1).trim(), sm1.group(2).trim()));
            return true;
        }
        Matcher sm2 = SMS_EN_P.matcher(t);
        if (sm2.find() && !low.contains("whatsapp")) {
            AbuzarBus.log("me", t);
            reply(sendSmsDirect(sm2.group(1).trim(), sm2.group(2).trim()));
            return true;
        }
        Matcher sm3 = SMS_HI_1.matcher(t);
        if (sm3.find() && !low.contains("whatsapp")) {
            AbuzarBus.log("me", t);
            reply(sendSmsDirect(sm3.group(1).trim(), sm3.group(2).trim()));
            return true;
        }

        Matcher cm1 = CALL_HI_P.matcher(t);
        if (cm1.find()) {
            AbuzarBus.log("me", t);
            reply(callTargetDirect(cm1.group(1).trim()));
            return true;
        }
        Matcher cm2 = CALL_EN_P.matcher(t);
        if (cm2.find()) {
            String target = cm2.group(1).trim();
            String lowT = target.toLowerCase(Locale.ROOT);
            if (!lowT.equals("status") && !lowT.equals("me") && !lowT.startsWith("you") && !lowT.contains("uthao") && !lowT.contains("cut") && !lowT.contains("receive") && !lowT.contains("whatsapp")) {
                AbuzarBus.log("me", t);
                reply(callTargetDirect(target));
                return true;
            }
        }

        Matcher gs = GOOGLE_SEARCH_P.matcher(t);
        if (gs.find() && !low.contains("map")) {
            String q = gs.group(1) != null ? gs.group(1).trim() : (gs.group(2) != null ? gs.group(2).trim() : "");
            if (!q.isEmpty() && !q.equalsIgnoreCase("on") && !q.equalsIgnoreCase("open")) {
                AbuzarBus.log("me", t);
                reply(openGoogleSearchDirect(q));
                return true;
            }
        }

        Matcher ps = PLAY_SONG_P.matcher(t);
        if (ps.find() && !low.equals("play music") && !low.equals("gana chalao")) {
            String q = ps.group(1) == null ? "" : ps.group(1).trim();
            String plat = ps.group(2) == null ? "youtube_music" : ps.group(2).trim();
            if (!q.isEmpty()) {
                AbuzarBus.log("me", t);
                reply(playMusicDirect(q, plat));
                return true;
            }
        }
        if ((low.contains("youtube") || low.contains("spotify")) && (low.contains("chalao") || low.contains("bajao") || low.contains("play") || low.contains("sunao") || low.contains("search"))) {
            Matcher yt = YT_PLAY_P.matcher(t);
            if (yt.find()) {
                String q = yt.group(1) == null ? "" : yt.group(1).trim();
                String plat = low.contains("youtube music") || low.contains("yt music") ? "youtube_music" : (low.contains("spotify") ? "spotify" : "youtube");
                if (!q.isEmpty()) {
                    AbuzarBus.log("me", t);
                    reply(playMusicDirect(q, plat));
                    return true;
                }
            }
        }

        Matcher oaEn = OPEN_APP_EN_P.matcher(t);
        if (oaEn.find()) {
            String app = oaEn.group(1).trim();
            if (isKnownAppRequest(app)) {
                AbuzarBus.log("me", t);
                reply(openAppDirect(app));
                return true;
            }
        }
        Matcher oaHi = OPEN_APP_HI_P.matcher(t);
        if (oaHi.find()) {
            String app = oaHi.group(1).trim();
            if (isKnownAppRequest(app)) {
                AbuzarBus.log("me", t);
                reply(openAppDirect(app));
                return true;
            }
        }

        return false;
    }

    private boolean isKnownAppRequest(String raw) {
        String low = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (low.isEmpty() || low.contains("torch") || low.contains("flash") || low.contains("study") || low.contains("sleep") || low.contains("earbud") || low.contains("speaker") || low.contains("location") || low.contains("gps") || low.contains("bluetooth") || low.contains("wifi") || low.contains("auto answer") || low.contains("guest")) {
            return false;
        }
        String[] known = {
            "chatgpt", "claude", "perplexity", "gemini", "deepseek", "grok", "google home", "smartthings", "whatsapp", "wa", "youtube", "yt music", "music", "spotify", "google", "chrome",
            "photo", "photos", "gallery", "camera", "gmail", "instagram", "insta", "telegram",
            "facebook", "play store", "files", "calculator", "clock", "calendar", "settings",
            "messages", "sms", "phone", "dialer", "maps"
        };
        for (String k : known) {
            if (low.contains(k)) return true;
        }
        return findInstalledPackageByName(low) != null;
    }

    void dialTarget(String nameOrNumber) {
        reply(callTargetDirect(nameOrNumber));
    }

    void sendWhatsApp(String nameOrNumber, String message) {
        reply(sendWhatsAppDirect(nameOrNumber, message));
    }

    String openMyFilesDirect(boolean audioFolder) {
        return openMyFilesDirect(audioFolder, "");
    }

    String openMyFilesDirect(boolean audioFolder, String songQuery) {
        String[] filePkgs = {
            "com.google.android.apps.nbu.files",
            "com.oneplus.filemanager",
            "com.coloros.filemanager",
            "com.sec.android.app.myfiles",
            "com.mi.android.globalFileexplorer",
            "com.android.documentsui"
        };
        for (String p : filePkgs) {
            if (audioFolder && ZoyaAccessibilityService.isConnected()) {
                ZoyaAccessibilityService.armGoogleFilesAudioPlay(songQuery, 15_000L);
            }
            if (launchPkg(p)) {
                return audioFolder
                    ? ("Google Files khol kar Audio section se " + (songQuery == null || songQuery.isBlank() ? "song" : ("'" + songQuery + "'")) + " play kar rahi hoon, " + vault.activeSpeakerName() + ".")
                    : ("Google Files / File Manager khol diya hai, " + vault.activeSpeakerName() + ".");
            }
        }
        Intent doc = new Intent(Intent.ACTION_VIEW);
        doc.setType(audioFolder ? "audio/*" : "*/*");
        doc.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (tryStartActivity(doc)) return "Phone Files / Audio browser khol diya hai, " + vault.activeSpeakerName() + ".";
        return "My Files app phone mein nahi mila.";
    }

    String playLocalPhoneMusicDirect(String query, boolean preferFilesApp) {
        return playLocalPhoneMusicDirect(query, preferFilesApp, 0);
    }

    String playLocalPhoneMusicDirect(String query, boolean preferFilesApp, int startSeconds) {
        int safeSec = Math.max(0, startSeconds);
        String cleanTitle = com.neuropilot.assistant.repair.RepairCore.extractSongTitle(query);
        if (localMusicPlayer != null) {
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                localMusicPlayer.playAt(cleanTitle, safeSec, res -> {
                    if (res != null && res.canConfirm()) {
                        AbuzarBus.publishControlStatus("verified", res.evidence);
                        AbuzarBus.log("ai", "LOCAL_AUDIO_PLAYING: " + res.evidence);
                    } else if (res != null) {
                        AbuzarBus.publishControlStatus("failed", res.evidence);
                        AbuzarBus.log("sys", "Local audio: " + res.evidence);
                    }
                });
                return cleanTitle.isEmpty()
                    ? ("Phone ke local storage se music start kar rahi hoon, " + vault.activeSpeakerName() + ".")
                    : ("Local phone storage mein '" + cleanTitle + "' play kar rahi hoon, " + vault.activeSpeakerName() + ".");
            }
            java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
            final com.neuropilot.assistant.repair.RepairCore.Result[] holder = new com.neuropilot.assistant.repair.RepairCore.Result[1];
            localMusicPlayer.playAt(cleanTitle, safeSec, res -> {
                holder[0] = res;
                latch.countDown();
            });
            try { latch.await(4200L, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (Exception ignored) {}
            com.neuropilot.assistant.repair.RepairCore.Result r = holder[0];
            if (r != null && r.canConfirm()) {
                return "LOCAL_AUDIO_PLAYING: " + r.evidence + ", " + vault.activeSpeakerName() + ".";
            }
            if (r != null && r.status == com.neuropilot.assistant.repair.RepairCore.Status.NEEDS_PERMISSION) {
                AbuzarBus.log("sys", "Local audio permission needed: " + r.evidence);
            }
        }
        if (preferFilesApp) {
            return openMyFilesDirect(true, cleanTitle);
        }
        String[] localMusicPkgs = {
            "com.heytap.music",
            "com.oplus.music",
            "com.oneplus.music",
            "com.sec.android.app.music",
            "com.miui.player",
            "org.videolan.vlc"
        };
        for (String mp : localMusicPkgs) {
            if (launchPkg(mp)) {
                return cleanTitle.isEmpty()
                    ? ("Phone ka Local Music Player khol diya hai, " + vault.activeSpeakerName() + ".")
                    : ("Local Music Player khol diya hai ('" + cleanTitle + "'), " + vault.activeSpeakerName() + ".");
            }
        }
        Intent catMusic = new Intent(Intent.ACTION_MAIN);
        catMusic.addCategory(Intent.CATEGORY_APP_MUSIC);
        catMusic.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (tryStartActivity(catMusic)) {
            return "Phone ka Music app khol diya hai, " + vault.activeSpeakerName() + ".";
        }
        return openMyFilesDirect(true);
    }

    String seekActiveMedia(int seconds, boolean isAbsolute, boolean forward) {
        int safeSec = Math.max(0, Math.min(7200, seconds));
        if (localMusicPlayer != null && localMusicPlayer.hasActivePlayer()) {
            boolean ok = isAbsolute
                ? localMusicPlayer.seekToSeconds(safeSec)
                : localMusicPlayer.seekRelativeSeconds(forward ? safeSec : -safeSec);
            if (ok) {
                String tr = localMusicPlayer.currentTrackTitle();
                return isAbsolute
                    ? ("Local audio" + (tr.isEmpty() ? "" : " ('" + tr + "')") + " ko exact " + formatSecLabel(safeSec) + " par skip karke play kar diya hai.")
                    : ("Local audio " + safeSec + " second " + (forward ? "aage" : "peeche") + " skip kar diya hai.");
            }
        }
        // Official Android MediaSessionManager verified seekTo() (works across YouTube, Spotify, YouTube Music!)
        long seekArgMs = isAbsolute ? (safeSec * 1000L) : ((forward ? 1L : -1L) * safeSec * 1000L);
        String verifiedSessionRes = mediaSessionCtrl.executeBlocking("", "play", seekArgMs, !isAbsolute, 4200L);
        if (verifiedSessionRes != null && verifiedSessionRes.startsWith("VERIFIED:")) {
            return verifiedSessionRes;
        }
        if (isAbsolute && lastYouTubeVideoId != null && !lastYouTubeVideoId.isEmpty()) {
            if (ZoyaAccessibilityService.isConnected()) {
                ZoyaAccessibilityService.armYouTubeAdSkip(18_000L);
            }
            Uri u = Uri.parse("https://www.youtube.com/watch?v=" + lastYouTubeVideoId + "&t=" + safeSec + "s");
            Intent watchApp = new Intent(Intent.ACTION_VIEW, u);
            watchApp.setPackage("com.google.android.youtube");
            watchApp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            if (tryStartActivity(watchApp)) {
                mediaSessionCtrl.verifyYouTubeLaunchAt(safeSec * 1000L);
                String t = lastYouTubeTitle.isEmpty() ? "YouTube video" : ("'" + lastYouTubeTitle + "'");
                return "DIRECT_VIDEO_OPENED: " + t + " ko exact " + formatSecLabel(safeSec) + " par skip karke play kar diya hai.";
            }
        }
        if (ZoyaAccessibilityService.isConnected()) {
            int taps = Math.max(1, Math.round(safeSec / 10f));
            android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            float tx = forward ? (dm.widthPixels * 0.80f) : (dm.widthPixels * 0.20f);
            float ty = dm.heightPixels * 0.22f;
            ZoyaAccessibilityService.tapAt(tx, ty);
            android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
            for (int k = 0; k < taps; k++) {
                final long delay = 140L + (k * 165L);
                h.postDelayed(() -> ZoyaAccessibilityService.tapAt(tx, ty), delay);
            }
            return "Video ko " + safeSec + " second " + (forward ? "aage" : "peeche") + " skip kar diya hai.";
        }
        return "Seek karne ke liye pehle music play karein ya Accessibility ON karein.";
    }

    String controlLocalPlayback(String action) {
        String a = action == null ? "" : action.trim().toLowerCase(Locale.ROOT);
        if (localMusicPlayer != null && localMusicPlayer.hasActivePlayer()) {
            if ("stop".equals(a)) {
                localMusicPlayer.stop();
                AbuzarBus.publishControlStatus("verified", "Local background music stopped");
                return "VERIFIED: Local background music stop kar diya hai.";
            }
            if ("pause".equals(a)) {
                localMusicPlayer.pause();
                AbuzarBus.publishControlStatus("verified", "Local background music paused");
                return "VERIFIED: Local background music pause kar diya hai.";
            }
            if ("resume".equals(a) || "play".equals(a)) {
                localMusicPlayer.resume();
                AbuzarBus.publishControlStatus("verified", "Local background music resumed");
                return "VERIFIED: Local background music resume kar diya hai.";
            }
            if ("next".equals(a)) {
                localMusicPlayer.next(null);
                AbuzarBus.publishControlStatus("verified", "Next local track playing");
                return "VERIFIED: Next local track play kar diya hai.";
            }
            if ("prev".equals(a) || "previous".equals(a)) {
                localMusicPlayer.previous(null);
                AbuzarBus.publishControlStatus("verified", "Previous local track playing");
                return "VERIFIED: Previous local track play kar diya hai.";
            }
        }
        String sessionAct = "stop".equals(a) ? "pause" : ("resume".equals(a) ? "play" : ("previous".equals(a) ? "prev" : a));
        String extRes = mediaSessionCtrl.executeBlocking("", sessionAct, null, false, 3000L);
        if (extRes != null && extRes.startsWith("VERIFIED:")) return extRes;
        try {
            android.media.AudioManager am = (android.media.AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                int code = "pause".equals(sessionAct) ? android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
                    : "play".equals(sessionAct) ? android.view.KeyEvent.KEYCODE_MEDIA_PLAY
                    : "next".equals(sessionAct) ? android.view.KeyEvent.KEYCODE_MEDIA_NEXT
                    : "prev".equals(sessionAct) ? android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    : 0;
                if (code != 0) {
                    long t = android.os.SystemClock.uptimeMillis();
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_DOWN, code, 0));
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_UP, code, 0));
                    return "HANDOFF: Media " + a + " command active player ko bhej di hai.";
                }
            }
        } catch (Exception ignored) {}
        return "";
    }

    private static String formatSecLabel(int sec) {
        if (sec < 60) return sec + " second";
        int m = sec / 60;
        int s = sec % 60;
        return m + ":" + (s < 10 ? "0" + s : String.valueOf(s));
    }

    String playMusicDirect(String query, String platform) {
        return playMusicDirect(query, platform, 0);
    }

    String playMusicDirect(String query, String platform, int startSeconds) {
        int safeSec = Math.max(0, Math.min(7200, startSeconds));
        String q = query == null ? "" : query.trim();
        String plat = platform == null ? "" : platform.trim().toLowerCase(Locale.ROOT);
        String qLow = q.toLowerCase(Locale.ROOT);
        com.neuropilot.assistant.repair.RepairCore.Intent routed = com.neuropilot.assistant.repair.RepairCore.route(q + " " + plat);
        boolean wantsFiles = plat.contains("file") || plat.contains("my_files") || qLow.contains("google file") || qLow.contains("my file") || qLow.contains("file manager");
        boolean wantsLocal = routed == com.neuropilot.assistant.repair.RepairCore.Intent.LOCAL_MUSIC
            || wantsFiles || plat.contains("local") || plat.contains("phone") || plat.contains("offline")
            || qLow.contains("phone music") || qLow.contains("local music") || qLow.contains("mere phone");
        if (wantsLocal) {
            return playLocalPhoneMusicDirect(q, wantsFiles, safeSec);
        }
        if (q.isEmpty()) {
            if (plat.contains("spotify")) return openAppDirect("spotify");
            if (plat.contains("youtube") && !plat.contains("music")) return openAppDirect("youtube");
            if (plat.contains("youtube_music") || plat.contains("yt")) {
                if (launchPkg("com.google.android.apps.youtube.music")) return "YouTube Music khol diya hai, " + vault.activeSpeakerName() + ".";
            }
            return playLocalPhoneMusicDirect("", false, safeSec);
        }

        try {
            String enc = URLEncoder.encode(q, StandardCharsets.UTF_8.name());
            if (plat.contains("spotify")) {
                Intent sp = new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
                sp.setPackage("com.spotify.music");
                sp.putExtra(android.app.SearchManager.QUERY, q);
                sp.putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*");
                sp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (tryStartActivity(sp)) return "Spotify par '" + q + "' play kar diya hai, " + vault.activeSpeakerName() + ".";
            }

            // If user explicitly asked for YouTube Music (and not a timestamped YouTube video)
            if (plat.contains("youtube_music") || (plat.contains("music") && !plat.contains("youtube") && safeSec == 0)) {
                Intent ytmPlay = new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
                ytmPlay.setPackage("com.google.android.apps.youtube.music");
                ytmPlay.putExtra(android.app.SearchManager.QUERY, q);
                ytmPlay.putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*");
                ytmPlay.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (tryStartActivity(ytmPlay)) {
                    return "YouTube Music par '" + q + "' play kar diya hai, " + vault.activeSpeakerName() + ".";
                }
                Intent ytmUrl = new Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/search?q=" + enc));
                ytmUrl.setPackage("com.google.android.apps.youtube.music");
                ytmUrl.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (tryStartActivity(ytmUrl)) {
                    return "YouTube Music par '" + q + "' khol diya hai, " + vault.activeSpeakerName() + ".";
                }
            }

            // 1) Resolve exact organic YouTube videoId safely off main thread (skips Sponsored banners + jumps directly to &t=XXs!)
            String[] resolved = resolveFirstYouTubeVideoSafe(q);
            if (resolved != null && resolved[0] != null && !resolved[0].isEmpty()) {
                String vid = resolved[0];
                String vTitle = (resolved.length > 1 && resolved[1] != null && !resolved[1].isEmpty()) ? resolved[1] : q;
                lastYouTubeVideoId = vid;
                lastYouTubeTitle = vTitle;
                if (ZoyaAccessibilityService.isConnected()) {
                    ZoyaAccessibilityService.armYouTubeAdSkip(22_000L);
                }
                String watchUrl = "https://www.youtube.com/watch?v=" + vid + (safeSec > 0 ? ("&t=" + safeSec + "s") : "");
                String timeNote = safeSec > 0 ? (" (" + formatSecLabel(safeSec) + " se start)") : "";
                Intent watchApp = new Intent(Intent.ACTION_VIEW, Uri.parse(watchUrl));
                watchApp.setPackage("com.google.android.youtube");
                watchApp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                if (tryStartActivity(watchApp)) {
                    mediaSessionCtrl.verifyYouTubeLaunchAt(safeSec * 1000L);
                    return "DIRECT_VIDEO_OPENED: YouTube par seedha '" + vTitle + "'" + timeNote + " play kar diya hai, " + vault.activeSpeakerName() + ".";
                }
                Intent watchAny = new Intent(Intent.ACTION_VIEW, Uri.parse(watchUrl));
                watchAny.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                if (tryStartActivity(watchAny)) {
                    return "DIRECT_VIDEO_OPENED: YouTube video '" + vTitle + "'" + timeNote + " khol diya hai, " + vault.activeSpeakerName() + ".";
                }
            }

            // 2) Fallback: Open YouTube search via ACTION_VIEW + Smart Long-Video Accessibility Picker
            boolean allowShorts = qLow.contains("short") || qLow.contains("reel");
            boolean preferLong = !allowShorts && (qLow.contains("lecture") || qLow.contains("class") || qLow.contains("chapter")
                || qLow.contains("one shot") || qLow.contains("pw") || qLow.contains("physics wallah") || qLow.contains("unacademy")
                || qLow.contains("ncert") || qLow.contains("neet") || qLow.contains("biology") || qLow.contains("morphology")
                || qLow.contains("full") || qLow.contains("course") || qLow.contains("tutorial"));
            if (ZoyaAccessibilityService.isConnected()) {
                ZoyaAccessibilityService.armYouTubeSearchAndPlay(q, preferLong, allowShorts, 16_000L);
                ZoyaAccessibilityService.armYouTubeAdSkip(22_000L);
            }
            Intent ytWeb = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + enc));
            ytWeb.setPackage("com.google.android.youtube");
            ytWeb.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            if (tryStartActivity(ytWeb)) {
                return ZoyaAccessibilityService.isConnected()
                    ? ("YOUTUBE_SEARCH_OPENED: YouTube par '" + q + "' search khol diya hai aur pehla video click karne ki koshish chal rahi hai.")
                    : ("YOUTUBE_SEARCH_OPENED: YouTube par '" + q + "' ke search results khol diye hain, " + vault.activeSpeakerName() + ".");
            }

            Intent ytSearch = new Intent(Intent.ACTION_SEARCH);
            ytSearch.setPackage("com.google.android.youtube");
            ytSearch.putExtra(android.app.SearchManager.QUERY, q);
            ytSearch.putExtra("query", q);
            ytSearch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            if (tryStartActivity(ytSearch)) {
                return "YOUTUBE_SEARCH_OPENED: YouTube search khol diya hai ('" + q + "').";
            }

            Intent genericWeb = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + enc));
            genericWeb.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (tryStartActivity(genericWeb)) {
                return "YOUTUBE_SEARCH_OPENED: Browser mein YouTube par '" + q + "' khol diya hai, " + vault.activeSpeakerName() + ".";
            }
        } catch (Exception ignored) {}
        return "FAILED: YouTube ya Music play nahi ho paaya.";
    }

    private String[] resolveFirstYouTubeVideoSafe(String query) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            try {
                java.util.concurrent.Future<String[]> fut = ytResolveExec.submit(() -> resolveFirstYouTubeVideo(query));
                return fut.get(4500L, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (Exception ignored) {
                return null;
            }
        }
        return resolveFirstYouTubeVideo(query);
    }

    private String[] resolveFirstYouTubeVideo(String query) {
        HttpURLConnection conn = null;
        try {
            String qLow = query == null ? "" : query.toLowerCase(Locale.ROOT);
            boolean allowShorts = qLow.contains("short") || qLow.contains("reel");
            boolean preferLong = !allowShorts && (qLow.contains("lecture") || qLow.contains("class") || qLow.contains("chapter")
                || qLow.contains("one shot") || qLow.contains("pw") || qLow.contains("physics wallah") || qLow.contains("unacademy")
                || qLow.contains("ncert") || qLow.contains("neet") || qLow.contains("biology") || qLow.contains("morphology")
                || qLow.contains("full") || qLow.contains("course") || qLow.contains("tutorial") || qLow.contains("explain"));

            String searchQ = (preferLong && !qLow.contains("lecture") && !qLow.contains("one shot") && !qLow.contains("full"))
                ? (query + " full lecture")
                : query;
            String enc = URLEncoder.encode(searchQ, StandardCharsets.UTF_8.name());
            String spParam = allowShorts ? "" : "&sp=EgIQAQ%253D%253D";
            URL url = new URL("https://www.youtube.com/results?search_query=" + enc + spParam + "&hl=en");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(3500);
            conn.setReadTimeout(4200);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36");
            conn.setRequestProperty("Accept-Language", "en-IN,en;q=0.9,hi;q=0.8");
            conn.setRequestProperty("Cookie", "CONSENT=YES+cb; SOCS=CAI");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) return null;

            StringBuilder sb = new StringBuilder(98304);
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                char[] buf = new char[8192];
                int n;
                int maxChars = 850_000;
                while ((n = br.read(buf)) > 0 && sb.length() < maxChars) {
                    sb.append(buf, 0, n);
                    if (sb.indexOf("\"videoRenderer\":{\"videoId\":\"") >= 0 && sb.length() > 360_000) {
                        break;
                    }
                }
            }
            String html = sb.toString();

            String cleanedTokensStr = qLow
                .replaceAll("\\b(youtube|yt|video|lecture|class|play|laga|lagao|chalao|open|kholo|ka|ki|ke|par|pe|mein|se|the|of|on|in|and|for|by|full)\\b", " ")
                .replaceAll("[^a-z0-9\\u0900-\\u097f]+", " ")
                .trim();
            List<String> qTokens = new ArrayList<>();
            if (!cleanedTokensStr.isEmpty()) {
                for (String tok : cleanedTokensStr.split("\\s+")) {
                    if (tok.length() >= 2) qTokens.add(tok);
                }
            }

            Pattern vrPat = Pattern.compile("\"(?:videoRenderer|compactVideoRenderer|videoWithContextRenderer)\"\\s*:\\s*\\{[^\\{]{0,180}\"videoId\"\\s*:\\s*\"([A-Za-z0-9_-]{11})\"");
            Pattern titlePat = Pattern.compile("\"title\"\\s*:\\s*\\{\\s*\"runs\"\\s*:\\s*\\[\\s*\\{\\s*\"text\"\\s*:\\s*\"([^\"]{2,150})\"");
            Pattern ownerPat = Pattern.compile("\"(?:ownerText|longBylineText|shortBylineText)\"\\s*:\\s*\\{\\s*\"runs\"\\s*:\\s*\\[\\s*\\{\\s*\"text\"\\s*:\\s*\"([^\"]{2,90})\"");
            Pattern lenPat = Pattern.compile("\"lengthText\"\\s*:\\s*\\{[^\\}]{0,180}\"simpleText\"\\s*:\\s*\"(\\d{1,2}:\\d{2}(?::\\d{2})?)\"");

            Matcher m = vrPat.matcher(html);
            String bestVid = null;
            String bestTitle = "";
            int bestScore = Integer.MIN_VALUE;
            int checked = 0;

            while (m.find() && checked < 16) {
                checked++;
                String vid = m.group(1);
                int start = m.end();
                String slice = html.substring(start, Math.min(html.length(), start + 2400));
                String sliceLow = slice.toLowerCase(Locale.ROOT);

                String title = "";
                Matcher tm = titlePat.matcher(slice);
                if (tm.find()) title = tm.group(1).replace("\\u0026", "&").replace("\\\"", "\"");
                String channel = "";
                Matcher om = ownerPat.matcher(slice);
                if (om.find()) channel = om.group(1).replace("\\u0026", "&");
                int durSec = -1;
                Matcher lm = lenPat.matcher(slice);
                if (lm.find()) durSec = parseDurationSeconds(lm.group(1));

                String combinedLow = (title + " " + channel).toLowerCase(Locale.ROOT);
                boolean looksShort = sliceLow.contains("reelwatchendpoint") || sliceLow.contains("/shorts/")
                    || combinedLow.contains("#shorts") || combinedLow.contains("#short") || combinedLow.contains("shorts")
                    || (durSec > 0 && durSec <= 75);

                if (!allowShorts && looksShort) continue;

                int score = 30 - (checked * 2);
                if (durSec >= 1200) score += preferLong ? 55 : 22;
                else if (durSec >= 600) score += preferLong ? 40 : 18;
                else if (durSec >= 210) score += 16;
                else if (durSec > 0 && durSec < 110 && !allowShorts) score -= 45;

                int hits = 0;
                for (String tok : qTokens) {
                    if (combinedLow.contains(tok)) {
                        hits++;
                        score += 32;
                    } else if ("pw".equals(tok) && combinedLow.contains("physics wallah")) {
                        hits++;
                        score += 36;
                    } else if ("physics".equals(tok) && combinedLow.contains("pw")) {
                        hits++;
                        score += 24;
                    }
                }
                if (!qTokens.isEmpty() && hits == 0) score -= 35;

                if (score > bestScore) {
                    bestScore = score;
                    bestVid = vid;
                    bestTitle = title;
                }
            }

            if (bestVid != null && bestScore >= 10) {
                AbuzarBus.log("sys", "▶️ Smart YouTube matched (score=" + bestScore + "): " + (bestTitle.isEmpty() ? query : bestTitle) + " [" + bestVid + "]");
                return new String[]{bestVid, bestTitle};
            }
            return null;
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) {
                try { conn.disconnect(); } catch (Exception ignored) {}
            }
        }
    }

    private static int parseDurationSeconds(String dur) {
        if (dur == null || dur.isBlank()) return -1;
        try {
            String[] p = dur.trim().split(":");
            if (p.length == 2) return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
            if (p.length == 3) return Integer.parseInt(p[0]) * 3600 + Integer.parseInt(p[1]) * 60 + Integer.parseInt(p[2]);
        } catch (Exception ignored) {}
        return -1;
    }

    String openGoogleSearchDirect(String query) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            if (launchPkg("com.google.android.googlequicksearchbox")) {
                return "Google app khol diya hai, " + vault.activeSpeakerName() + ".";
            }
            if (tryStartActionView(Uri.parse("https://www.google.com"), "com.android.chrome")
                || tryStartActionView(Uri.parse("https://www.google.com"), null)) {
                return "Google khol diya hai, " + vault.activeSpeakerName() + ".";
            }
            return "Google open nahi ho paaya.";
        }
        try {
            String enc = URLEncoder.encode(q, StandardCharsets.UTF_8.name());
            Uri gUri = Uri.parse("https://www.google.com/search?q=" + enc);
            if (tryStartActionView(gUri, "com.android.chrome")
                || tryStartActionView(gUri, "com.google.android.googlequicksearchbox")
                || tryStartActionView(gUri, null)) {
                return "Google par '" + q + "' search khol diya hai, " + vault.activeSpeakerName() + ".";
            }
        } catch (Exception ignored) {}
        return "Google search open nahi ho paaya.";
    }

    @SuppressLint("MissingPermission")
    boolean isAnyPhoneCallActive() {
        try {
            android.media.AudioManager am = (android.media.AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                int mode = am.getMode();
                if (mode == android.media.AudioManager.MODE_IN_CALL || mode == android.media.AudioManager.MODE_RINGTONE) {
                    return true;
                }
            }
            if (ctx.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                TelecomManager tm = (TelecomManager) ctx.getSystemService(Context.TELECOM_SERVICE);
                if (tm != null && tm.isInCall()) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    String callTargetDirect(String nameOrNumber) {
        String cleanTarget = cleanRecipientName(nameOrNumber);
        if (cleanTarget.isEmpty()) return "Kisko call lagana hai, " + vault.activeSpeakerName() + "?";
        String resolved = resolvePhoneNumber(cleanTarget);
        long nowDial = android.os.SystemClock.elapsedRealtime();
        if (isAnyPhoneCallActive()) {
            return "CALL_ALREADY_ACTIVE: Phone call pehle se connected ya ringing hai, isliye dobara dial nahi kiya (no hold / no Call not sent).";
        }
        if (resolved != null && !resolved.isBlank() && resolved.equals(lastCallPlacedNumber) && (nowDial - lastCallPlacedMs) < 15_000L) {
            return "CALL_ALREADY_ACTIVE: " + cleanTarget + " ko abhi call lagayi ja chuki hai, dobara dial block kar diya gaya hai.";
        }
        if (resolved == null || resolved.isBlank()) {
            if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                return vault.activeSpeakerName() + ", Contacts permission OFF hai. Settings mein jakar Contacts, SMS & Call permission allow karein, ya seedha phone number bolein.";
            }
            return vault.activeSpeakerName() + ", '" + cleanTarget + "' ka number contacts mein nahi mila. Sahi contact naam ya phone number bolein.";
        }
        boolean canDirectCall = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
        if (canDirectCall) {
            try {
                TelecomManager tm = (TelecomManager) ctx.getSystemService(Context.TELECOM_SERVICE);
                if (tm != null) {
                    Uri uri = Uri.fromParts("tel", resolved, null);
                    Bundle extras = new Bundle();
                    lastCallPlacedMs = android.os.SystemClock.elapsedRealtime();
                    lastCallPlacedNumber = resolved;
                    tm.placeCall(uri, extras);
                    String disp = lastResolvedContactName.isEmpty() ? cleanTarget : lastResolvedContactName;
                    AbuzarBus.log("sys", "📞 Direct call placed to " + disp + " (" + resolved + ")");
                    return cleanTarget + " ko seedha phone call laga diya hai, " + vault.activeSpeakerName() + ".";
                }
            } catch (Exception ignored) {}
        }
        String action = canDirectCall ? Intent.ACTION_CALL : Intent.ACTION_DIAL;
        Intent intent = new Intent(action, Uri.parse("tel:" + Uri.encode(resolved)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            lastCallPlacedMs = android.os.SystemClock.elapsedRealtime();
            lastCallPlacedNumber = resolved;
            ctx.startActivity(intent);
            return canDirectCall
                ? (cleanTarget + " ko seedha call laga diya hai, " + vault.activeSpeakerName() + ".")
                : (cleanTarget + " ka number dialer mein khol diya hai. Direct call ke liye Settings se Call permission allow karein.");
        } catch (Exception e) {
            try {
                ctx.startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(resolved))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return cleanTarget + " ka number dialer mein khol diya hai.";
            } catch (Exception ignored) {
                return "Background se call start karne ke liye Settings mein Overlay aur Call permission allow karein.";
            }
        }
    }

    String makeWhatsAppCallDirect(String nameOrNumber, boolean videoCall) {
        String cleanTarget = cleanRecipientName(nameOrNumber);
        if (cleanTarget.isEmpty()) return "Kisko WhatsApp call karna hai, " + vault.activeSpeakerName() + "?";
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return vault.activeSpeakerName() + ", WhatsApp call ke liye pehle Settings mein Contacts & Call permission allow kar dijiye.";
        }
        String resolved = resolvePhoneNumber(cleanTarget);
        String digits = resolved == null ? "" : normalizeWhatsAppDigits(resolved);
        String mime = videoCall
            ? "vnd.android.cursor.item/vnd.com.whatsapp.video.call"
            : "vnd.android.cursor.item/vnd.com.whatsapp.voip.call";

        Long dataId = findWhatsAppCallDataId(cleanTarget, digits, mime);
        if (dataId != null) {
            Uri callUri = Uri.parse("content://com.android.contacts/data/" + dataId);
            if (tryStartActionView(callUri, "com.whatsapp") || tryStartActionView(callUri, "com.whatsapp.w4b") || tryStartActionView(callUri, null)) {
                String label = videoCall ? "WhatsApp video call" : "WhatsApp voice call";
                AbuzarBus.log("sys", "📞 " + label + " started for " + cleanTarget);
                return cleanTarget + " ko " + label + " laga diya hai, " + vault.activeSpeakerName() + ".";
            }
        }

        if (!digits.isEmpty()) {
            String apiUrl = "https://api.whatsapp.com/send?phone=" + digits;
            if (tryStartWhatsAppIntent(apiUrl, "com.whatsapp") || tryStartWhatsAppIntent(apiUrl, "com.whatsapp.w4b")) {
                return cleanTarget + " ki WhatsApp chat khol di hai, upar call icon par tap kar dijiye.";
            }
        }
        return vault.activeSpeakerName() + ", '" + cleanTarget + "' ka WhatsApp number contacts mein nahi mila ya WhatsApp installed nahi hai.";
    }

    private Long findWhatsAppCallDataId(String queryName, String targetDigits, String mimeType) {
        String[] proj = {
            ContactsContract.Data._ID,
            ContactsContract.Data.DISPLAY_NAME,
            ContactsContract.Data.DATA1,
            ContactsContract.Data.DATA3
        };
        String lowName = queryName.toLowerCase(Locale.ROOT);
        String tail10 = targetDigits.length() >= 10 ? targetDigits.substring(targetDigits.length() - 10) : targetDigits;
        try (Cursor c = ctx.getContentResolver().query(
            ContactsContract.Data.CONTENT_URI,
            proj,
            ContactsContract.Data.MIMETYPE + "=?",
            new String[]{mimeType},
            null
        )) {
            if (c == null) return null;
            Long nameMatchId = null;
            while (c.moveToNext()) {
                long id = c.getLong(0);
                String dn = c.getString(1);
                String d1 = c.getString(2);
                String d1Digits = d1 == null ? "" : d1.replaceAll("[^0-9]", "");
                if (!tail10.isEmpty() && d1Digits.endsWith(tail10)) return id;
                if (dn != null && !dn.isBlank()) {
                    String lowDn = dn.trim().toLowerCase(Locale.ROOT);
                    if (lowDn.equals(lowName)) return id;
                    if (nameMatchId == null && (lowDn.contains(lowName) || lowName.contains(lowDn))) nameMatchId = id;
                }
            }
            return nameMatchId;
        } catch (Exception e) {
            return null;
        }
    }

    String sendWhatsAppDirect(String nameOrNumber, String message) {
        String cleanTarget = cleanRecipientName(nameOrNumber);
        String msgText = message == null ? "" : message.trim();
        if (cleanTarget.isEmpty()) {
            return openAppDirect("whatsapp");
        }
        String resolved = resolvePhoneNumber(cleanTarget);
        if (resolved == null || resolved.isBlank()) {
            if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                return vault.activeSpeakerName() + ", Contacts permission OFF hai. Settings mein 'Allow Contacts, SMS & Call Permissions' dabakar allow karein, ya seedha 10-digit number bolein.";
            }
            return vault.activeSpeakerName() + ", WhatsApp ke liye '" + cleanTarget + "' ka number contacts mein nahi mila. Sahi contact naam ya number bolein.";
        }
        String digits = normalizeWhatsAppDigits(resolved);
        try {
            String encoded = URLEncoder.encode(msgText, StandardCharsets.UTF_8.name());
            String apiUrl = "https://api.whatsapp.com/send?phone=" + digits + (encoded.isEmpty() ? "" : ("&text=" + encoded));
            boolean autoReady = ZoyaAccessibilityService.isConnected() && !msgText.isEmpty();
            if (autoReady) {
                ZoyaAccessibilityService.armWhatsAppAutoSend(12_000L);
            }
            if (tryStartWhatsAppIntent(apiUrl, "com.whatsapp") || tryStartWhatsAppIntent(apiUrl, "com.whatsapp.w4b")) {
                if (autoReady) {
                    return "WhatsApp par " + cleanTarget + " ki chat khol kar message automatically send kar rahi hoon, " + vault.activeSpeakerName() + ".";
                }
                return "WhatsApp par " + cleanTarget + " ki chat message ke saath khol di hai, " + vault.activeSpeakerName() + ". Automatic Send ke liye Settings mein Android Control (Accessibility) ON kar dijiye.";
            }
            String webUrl = "https://wa.me/" + digits + (encoded.isEmpty() ? "" : ("?text=" + encoded));
            Intent fallback = new Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(fallback);
            return autoReady
                ? ("WhatsApp par " + cleanTarget + " ko message auto-send ho raha hai, " + vault.activeSpeakerName() + ".")
                : ("WhatsApp par " + cleanTarget + " ke liye message ready kar diya hai, bas Send tap kar dijiye.");
        } catch (Exception e) {
            ZoyaAccessibilityService.disarmWhatsAppAutoSend();
            return "WhatsApp open nahi ho paaya: " + e.getMessage();
        }
    }

    private boolean tryStartWhatsAppIntent(String url, String pkg) {
        return tryStartActionView(Uri.parse(url), pkg);
    }

    private boolean tryStartActionView(Uri uri, String pkg) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, uri);
            if (pkg != null) i.setPackage(pkg);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean tryStartActivity(Intent intent) {
        try {
            ctx.startActivity(intent);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @SuppressLint("MissingPermission")
    @SuppressWarnings("deprecation")
    String sendSmsDirect(String nameOrNumber, String message) {
        String cleanTarget = cleanRecipientName(nameOrNumber);
        String msgText = message == null ? "" : message.trim();
        if (cleanTarget.isEmpty() || msgText.isEmpty()) {
            return vault.activeSpeakerName() + ", SMS bhejne ke liye contact naam aur message dono bataiye.";
        }
        String resolved = resolvePhoneNumber(cleanTarget);
        if (resolved == null || resolved.isBlank()) {
            if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                return vault.activeSpeakerName() + ", Contacts permission OFF hai. Settings mein jakar Contacts & SMS permission allow kar dijiye.";
            }
            return vault.activeSpeakerName() + ", '" + cleanTarget + "' ka number contacts mein nahi mila.";
        }
        if (ctx.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
            try {
                SmsManager sm = Build.VERSION.SDK_INT >= 31
                    ? ctx.getSystemService(SmsManager.class)
                    : SmsManager.getDefault();
                if (sm != null) {
                    ArrayList<String> parts = sm.divideMessage(msgText);
                    if (parts != null && parts.size() > 1) {
                        sm.sendMultipartTextMessage(resolved, null, parts, null, null);
                    } else {
                        sm.sendTextMessage(resolved, null, msgText, null, null);
                    }
                    AbuzarBus.log("sys", "📩 SMS sent directly to " + cleanTarget + " (" + resolved + ")");
                    return "Done " + vault.activeSpeakerName() + "! " + cleanTarget + " ko text SMS directly bhej diya hai.";
                }
            } catch (Exception ignored) {}
        }
        try {
            Intent smsIntent = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(resolved)));
            smsIntent.putExtra("sms_body", msgText);
            smsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(smsIntent);
            return cleanTarget + " ke liye SMS app mein message type kar diya hai, " + vault.activeSpeakerName() + ". Direct background SMS ke liye Settings se SMS permission allow kar lein.";
        } catch (Exception e) {
            return "SMS app open nahi ho paaya.";
        }
    }

    String openAppDirect(String rawAppName) {
        String low = rawAppName == null ? "" : rawAppName.trim().toLowerCase(Locale.ROOT);
        if (low.contains("my file") || low.contains("file manager") || low.equals("files") || low.contains("files app")) {
            return openMyFilesDirect(low.contains("music") || low.contains("audio"));
        }
        if (low.equals("music") || low.equals("local music") || low.equals("phone music") || low.contains("music player")) {
            return playLocalPhoneMusicDirect("", false);
        }
        if (low.contains("youtube music") || low.contains("yt music")) {
            if (launchPkg("com.google.android.apps.youtube.music")) {
                return "YouTube Music khol diya hai, " + vault.activeSpeakerName() + ".";
            }
            return "Phone mein YouTube Music app nahi mila.";
        }
        if (low.contains("youtube") || low.equals("yt")) {
            return launchPkg("com.google.android.youtube") ? ("YouTube khol diya hai, " + vault.activeSpeakerName() + ".") : "YouTube app nahi mila.";
        }
        if (low.contains("whatsapp") || low.equals("wa")) {
            if (launchPkg("com.whatsapp") || launchPkg("com.whatsapp.w4b")) {
                return "WhatsApp khol diya hai, " + vault.activeSpeakerName() + ".";
            }
            return "Phone mein WhatsApp app nahi mila.";
        }
        if (low.equals("google") || low.contains("google app") || low.contains("google search")) {
            return openGoogleSearchDirect("");
        }
        if (low.contains("gmail") || low.equals("mail")) {
            return launchPkg("com.google.android.gm") ? ("Gmail khol diya hai, " + vault.activeSpeakerName() + ".") : "Gmail app installed nahi hai.";
        }
        if (low.contains("calculator") || low.contains("calc")) {
            Intent calc = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR);
            calc.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return tryStartActivity(calc) ? "Calculator khol diya hai." : "Calculator app nahi mila.";
        }
        if (low.equals("clock") || low.contains("alarm app")) {
            Intent clk = new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return tryStartActivity(clk) ? "Clock / Alarms khol diya hai." : "Clock app nahi mila.";
        }
        if (low.equals("contacts") || low.contains("contact app")) {
            Intent ct = new Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return tryStartActivity(ct) ? "Contacts khol diya hai." : "Contacts app nahi mila.";
        }
        if (low.equals("phone") || low.equals("dialer")) {
            Intent ph = new Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return tryStartActivity(ph) ? "Phone dialer khol diya hai." : "Phone app nahi mila.";
        }
        if (low.equals("camera") || low.contains("open camera") || low.contains("camera kholo")) {
            Intent cam = new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return tryStartActivity(cam) ? "Camera khol diya hai." : "Camera app nahi mila.";
        }
        if (low.contains("chrome") || low.contains("browser")) {
            return launchPkg("com.android.chrome") ? "Chrome khol diya hai." : openGoogleSearchDirect("");
        }
        if (low.contains("photo") || low.contains("gallery") || low.contains("album") || low.contains("tasveer")) {
            String[] galleryPkgs = {
                "com.google.android.apps.photos",
                "com.oneplus.gallery",
                "com.coloros.gallery3d",
                "com.sec.android.gallery3d",
                "com.miui.gallery",
                "com.vivo.gallery",
                "com.android.gallery3d"
            };
            for (String p : galleryPkgs) {
                if (launchPkg(p)) return "Photos / Gallery khol di hai, " + vault.activeSpeakerName() + ".";
            }
            Intent g = new Intent(Intent.ACTION_VIEW);
            g.setType("image/*");
            g.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (tryStartActivity(g)) return "Gallery khol di hai, " + vault.activeSpeakerName() + ".";
            return "Gallery / Photos app nahi mila.";
        }
        if (low.contains("chatgpt") || low.contains("chat gpt") || low.contains("openai")) {
            return launchPkg("com.openai.chatgpt") ? ("ChatGPT khol diya hai, " + vault.activeSpeakerName() + ".") : "Phone mein ChatGPT app installed nahi hai.";
        }
        if (low.contains("claude")) {
            return launchPkg("com.anthropic.claude") ? ("Claude AI khol diya hai, " + vault.activeSpeakerName() + ".") : "Phone mein Claude app installed nahi hai.";
        }
        if (low.contains("perplexity")) {
            return launchPkg("ai.perplexity.app.android") ? ("Perplexity AI khol diya hai, " + vault.activeSpeakerName() + ".") : "Phone mein Perplexity app installed nahi hai.";
        }
        if (low.contains("gemini")) {
            return launchPkg("com.google.android.apps.bard") ? ("Gemini app khol diya hai, " + vault.activeSpeakerName() + ".") : "Phone mein Gemini app installed nahi hai.";
        }
        if (low.contains("deepseek")) {
            return launchPkg("com.deepseek.chat") ? ("DeepSeek AI khol diya hai, " + vault.activeSpeakerName() + ".") : "Phone mein DeepSeek app installed nahi hai.";
        }
        if (low.contains("grok")) {
            return launchPkg("ai.x.grok") ? ("Grok AI khol diya hai, " + vault.activeSpeakerName() + ".") : "Phone mein Grok app installed nahi hai.";
        }
        if (low.contains("google home") || low.contains("smart home")) {
            return launchPkg("com.google.android.apps.chromecast.app") ? ("Google Home khol diya hai, " + vault.activeSpeakerName() + ".") : "Google Home app installed nahi hai.";
        }
        if (low.contains("smartthings") || low.contains("samsung tv")) {
            return launchPkg("com.samsung.android.oneconnect") ? "SmartThings khol diya hai." : "SmartThings app nahi mila.";
        }
        if (low.contains("mi home") || low.contains("xiaomi home")) {
            return launchPkg("com.xiaomi.smarthome") ? "Mi Home khol diya hai." : "Mi Home app nahi mila.";
        }
        if (low.contains("clock") || low.contains("alarm")) {
            Intent clk = new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return tryStartActivity(clk) ? "Clock / Alarms app khol diya hai." : "Clock app nahi mila.";
        }
        if (low.contains("spotify")) {
            return launchPkg("com.spotify.music") ? "Spotify khol diya hai." : "Spotify app nahi mila.";
        }
        if (low.contains("instagram") || low.equals("insta")) {
            return launchPkg("com.instagram.android") ? "Instagram khol diya hai." : "Instagram app nahi mila.";
        }
        if (low.contains("telegram")) {
            return launchPkg("org.telegram.messenger") ? "Telegram khol diya hai." : "Telegram app nahi mila.";
        }
        if (low.contains("facebook") || low.equals("fb")) {
            return launchPkg("com.facebook.katana") ? "Facebook khol diya hai." : "Facebook app nahi mila.";
        }
        if (low.contains("gmail") || low.contains("mail")) {
            return launchPkg("com.google.android.gm") ? "Gmail khol diya hai." : "Gmail app nahi mila.";
        }
        if (low.contains("play store") || low.contains("playstore")) {
            return launchPkg("com.android.vending") ? "Play Store khol diya hai." : "Play Store nahi mila.";
        }
        if (low.contains("camera")) {
            Intent cam = new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return tryStartActivity(cam) ? "Camera khol diya hai." : "Camera open nahi ho paaya.";
        }
        if (low.contains("setting")) {
            Intent st = new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return tryStartActivity(st) ? "Phone Settings khol di hain." : "Settings open nahi ho paayi.";
        }
        if (low.contains("map")) {
            ZoyaNavSosEngine.openMapDirect(ctx, "", false);
            return "Google Maps khol diya hai.";
        }
        if (low.contains("sms") || low.contains("message")) {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return tryStartActivity(i) ? "Messages app khol diya hai." : "Messages app open nahi ho paaya.";
        }
        if (low.contains("dialer") || low.contains("phone")) {
            Intent i = new Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return tryStartActivity(i) ? "Phone dialer khol diya hai." : "Dialer open nahi ho paaya.";
        }
        String dynamicPkg = findInstalledPackageByName(low);
        if (dynamicPkg != null && launchPkg(dynamicPkg)) {
            return rawAppName + " khol diya hai, " + vault.activeSpeakerName() + ".";
        }
        return "App '" + rawAppName + "' phone mein nahi mila.";
    }

    String manageAppStateDirect(String rawAppName, String rawAction) {
        String appQ = rawAppName == null ? "" : rawAppName.trim();
        String act = rawAction == null ? "enable" : rawAction.trim().toLowerCase(Locale.ROOT);
        if (appQ.isEmpty()) return "Kis app ko manage karna hai (jaise Google Play Store)?";

        String pkg = resolveAnyPackageIncludingDisabled(appQ);
        if (pkg == null || pkg.isEmpty()) {
            return "Phone mein '" + appQ + "' app package nahi mila.";
        }

        if (ZoyaShizukuBridge.isReady()) {
            if (act.contains("enable")) {
                ZoyaShizukuBridge.ExecResult r = ZoyaShizukuBridge.execShell("pm enable " + pkg, 4000L);
                if (r.ok) {
                    String ok = "⚡ Shizuku se '" + appQ + "' (" + pkg + ") ko directly ENABLE kar diya hai, " + vault.activeSpeakerName() + "!";
                    AbuzarBus.log("sys", ok);
                    return ok;
                }
            } else if (act.contains("disable")) {
                ZoyaShizukuBridge.ExecResult r = ZoyaShizukuBridge.execShell("pm disable-user --user 0 " + pkg, 4000L);
                if (r.ok) {
                    String ok = "⚡ Shizuku se '" + appQ + "' (" + pkg + ") ko directly DISABLE kar diya hai.";
                    AbuzarBus.log("sys", ok);
                    return ok;
                }
            } else if (act.contains("force") || act.contains("stop")) {
                ZoyaShizukuBridge.ExecResult r = ZoyaShizukuBridge.execShell("am force-stop " + pkg, 4000L);
                if (r.ok) {
                    String ok = "⚡ Shizuku se '" + appQ + "' ko Force Stop kar diya hai.";
                    AbuzarBus.log("sys", ok);
                    return ok;
                }
            }
        }

        boolean autoAct = ZoyaAccessibilityService.isConnected() && (act.contains("enable") || act.contains("disable") || act.contains("force") || act.contains("stop"));
        if (autoAct) {
            String want = act.contains("enable") ? "enable" : (act.contains("disable") ? "disable" : "force stop");
            ZoyaAccessibilityService.armAppInfoAutoAction(want, 10_000L);
        }
        try {
            Intent info = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
            info.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(info);
            String msg = autoAct
                ? ("⚙️ '" + appQ + "' ka App Info page khol kar automatically '" + act + "' button tap kar rahi hoon, " + vault.activeSpeakerName() + ".")
                : ("⚙️ '" + appQ + "' ka App Info page directly khol diya hai, " + vault.activeSpeakerName() + ".");
            AbuzarBus.log("sys", msg);
            return msg;
        } catch (Exception e) {
            return "App Info page open nahi ho paaya: " + e.getMessage();
        }
    }

    private String resolveAnyPackageIncludingDisabled(String rawName) {
        String low = rawName == null ? "" : rawName.trim().toLowerCase(Locale.ROOT);
        if (low.contains("play store") || low.contains("playstore") || low.contains("google play")) return "com.android.vending";
        if (low.contains("youtube music") || low.contains("yt music")) return "com.google.android.apps.youtube.music";
        if (low.contains("youtube")) return "com.google.android.youtube";
        if (low.contains("whatsapp")) return "com.whatsapp";
        if (low.contains("chrome")) return "com.android.chrome";
        if (low.contains("instagram") || low.equals("insta")) return "com.instagram.android";
        if (low.contains("navi")) return "com.naviapp";
        if (low.contains("phonepe")) return "com.phonepe.app";
        if (low.contains("gpay") || low.contains("google pay")) return "com.google.android.apps.nbu.paisa.user";
        if (low.contains("paytm")) return "net.one97.paytm";
        if (low.contains("gmail")) return "com.google.android.gm";
        if (low.contains("maps")) return "com.google.android.apps.maps";
        if (low.contains("spotify")) return "com.spotify.music";
        if (low.contains("telegram")) return "org.telegram.messenger";
        if (low.contains("shizuku")) return "moe.shizuku.privileged.api";
        if (low.contains(".") && !low.contains(" ")) return low;

        try {
            PackageManager pm = ctx.getPackageManager();
            int flags = PackageManager.MATCH_DISABLED_COMPONENTS | PackageManager.MATCH_UNINSTALLED_PACKAGES;
            List<android.content.pm.ApplicationInfo> apps = pm.getInstalledApplications(flags);
            String partial = null;
            for (android.content.pm.ApplicationInfo ai : apps) {
                CharSequence cs = pm.getApplicationLabel(ai);
                String lbl = cs == null ? "" : cs.toString().trim().toLowerCase(Locale.ROOT);
                if (lbl.equals(low)) return ai.packageName;
                if (partial == null && !lbl.isEmpty() && (lbl.contains(low) || low.contains(lbl))) {
                    partial = ai.packageName;
                }
            }
            if (partial != null) return partial;
        } catch (Exception ignored) {}
        return findInstalledPackageByName(low);
    }

    private String findInstalledPackageByName(String queryLower) {
        if (queryLower == null || queryLower.length() < 2) return null;
        try {
            PackageManager pm = ctx.getPackageManager();
            Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
            mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> apps = pm.queryIntentActivities(mainIntent, 0);
            String partial = null;
            for (ResolveInfo ri : apps) {
                CharSequence cs = ri.loadLabel(pm);
                if (cs == null) continue;
                String lbl = cs.toString().trim().toLowerCase(Locale.ROOT);
                String pkg = ri.activityInfo == null ? null : ri.activityInfo.packageName;
                if (pkg == null) continue;
                if (lbl.equals(queryLower)) return pkg;
                if (partial == null && (lbl.contains(queryLower) || queryLower.contains(lbl))) {
                    partial = pkg;
                }
            }
            return partial;
        } catch (Exception e) {
            return null;
        }
    }

    private boolean launchPkg(String pkg) {
        try {
            Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch == null) return false;
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(launch);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private String lastResolvedContactName = "";

    private static String cleanRecipientName(String raw) {
        if (raw == null) return "";
        return raw.trim()
            .replaceAll("(?i)^(?:hey\\s+|ok\\s+)?(?:zoya|jarvis|please|plz)\\s+", "")
            .replaceAll("(?i)^(?:call\\s+lagao|call\\s+karo|phone\\s+lagao|phone\\s+karo|call|dial|ring)\\s+", "")
            .replaceAll("(?i)^(?:mere\\s+|mera\\s+|my\\s+|contact\\s+|us\\s+|to\\s+)?", "")
            .replaceAll("(?i)\\s+(?:ko|par|pe|ka\\s+number|ko\\s+call\\s+lagao|ko\\s+call\\s+karo|ko\\s+phone\\s+lagao)$", "")
            .replaceAll("[?!.,]+$", "")
            .replaceAll("\\s+", " ")
            .trim();
    }

    String resolvePhoneNumber(String query) {
        lastResolvedContactName = "";
        if (query == null || query.isBlank()) return null;
        String stripped = query.replaceAll("[^0-9+]", "");
        if (stripped.length() >= 7) {
            lastResolvedContactName = stripped;
            return stripped;
        }
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null;
        }
        String cleanName = cleanRecipientName(query).toLowerCase(Locale.ROOT);
        if (cleanName.length() < 2) return null;
        String[] queryWords = cleanName.split("\\s+");
        String[] proj = {
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        };
        try (Cursor c = ctx.getContentResolver().query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI, proj, null, null, null
        )) {
            if (c == null) return null;
            int bestScore = 0;
            String bestNum = null;
            String bestName = "";
            boolean ambiguous = false;
            while (c.moveToNext()) {
                String dn = c.getString(0);
                String num = c.getString(1);
                if (dn == null || num == null || num.isBlank()) continue;
                String trimmedDn = dn.trim();
                String lowDn = trimmedDn.toLowerCase(Locale.ROOT);
                String trimmedNum = num.trim();
                int score = 0;
                if (lowDn.equals(cleanName)) {
                    score = 100;
                } else if (lowDn.startsWith(cleanName + " ") || lowDn.endsWith(" " + cleanName) || lowDn.contains(" " + cleanName + " ")) {
                    score = 90;
                } else if (queryWords.length >= 2) {
                    boolean allFound = true;
                    for (String qw : queryWords) {
                        if (qw.length() < 2) continue;
                        if (!lowDn.contains(qw)) { allFound = false; break; }
                    }
                    if (allFound) score = 85;
                } else if (cleanName.length() >= 3 && lowDn.startsWith(cleanName)) {
                    score = 78;
                } else if (cleanName.length() >= 4 && lowDn.contains(cleanName)) {
                    score = 68;
                }
                if (score > bestScore) {
                    bestScore = score;
                    bestNum = trimmedNum;
                    bestName = trimmedDn;
                    ambiguous = false;
                } else if (score > 0 && score == bestScore && bestNum != null) {
                    String d1 = bestNum.replaceAll("[^0-9]", "");
                    String d2 = trimmedNum.replaceAll("[^0-9]", "");
                    if (!d1.equals(d2) && !bestName.equalsIgnoreCase(trimmedDn) && score < 100) {
                        ambiguous = true;
                    }
                }
            }
            if (bestScore < 68 || ambiguous || bestNum == null) {
                return null;
            }
            lastResolvedContactName = bestName;
            return bestNum;
        } catch (Exception e) {
            return null;
        }
    }

    private String normalizeWhatsAppDigits(String raw) {
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.length() == 10) return "91" + digits;
        if (digits.startsWith("0") && digits.length() == 11) return "91" + digits.substring(1);
        return digits;
    }
}
