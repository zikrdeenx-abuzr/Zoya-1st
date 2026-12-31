package com.neuropilot.assistant;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AbuzarLocalCommands {
    private static final Pattern STOP_P = Pattern.compile("^(?:(?:hey|ok|please|zoya|jarvis)[\\s,]+)*(stop|quiet|silent|silent\\s+ho\\s*jao|silent\\s+mode|mute|shut\\s+up|chup|chup\\s+raho|chup\\s+ho\\s*jao|shant\\s+ho\\s*jao|band\\s+karo|ruk\\s+jao)[\\s.!]*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern MY_NAME_P = Pattern.compile("(mera\\s+naam\\s+kya|mera\\s+name\\s+kya|मेरा\\s+नाम\\s+क्या|میرا\\s+نام\\s+کیا|what\\s+is\\s+my\\s+name|what's\\s+my\\s+name|who\\s+am\\s+i|main\\s+kaun\\s+hoon)", Pattern.CASE_INSENSITIVE);
    private static final Pattern REM_P = Pattern.compile("^(?:please\\s+)?(?:remember|note)(?:\\s+that)?[\\s:,.-]*(.+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern FORGET_P = Pattern.compile("(forget (everything|all)|clear (my )?notes|clear all notes)", Pattern.CASE_INSENSITIVE);
    private static final Pattern TIME_P = Pattern.compile("(what time|current time|time now|kitne baje|time kya hua)", Pattern.CASE_INSENSITIVE);
    private static final Pattern TIMER_P = Pattern.compile("(\\d+)\\s*(seconds?|secs?|minutes?|mins?|hours?)", Pattern.CASE_INSENSITIVE);

    private final AbuzarVault vault;
    private final Consumer<String> speaker;
    private final Runnable stopper;
    private final BiConsumer<Integer, String> timerScheduler;
    private final ZoyaDeviceController deviceCtrl;
    private final ZoyaSmartMemory smartMemory;
    private final ZoyaScreenSecretary secretary;
    private final ZoyaDeepResearch deepResearch;
    private final ZoyaCommController commCtrl;
    private final ZoyaBriefingEngine briefing;
    private final ZoyaVisionAssistant visionAssistant;
    private final ZoyaNavSosEngine navSos;
    private final ZoyaShortcutStore shortcuts;
    private final ZoyaCallAssistant callAssistant;
    private final ZoyaLocationEngine locationEngine;
    private ZoyaCompoundCommandEngine compoundEngine;
    private android.content.Context paymentCtx;

    AbuzarLocalCommands(
        AbuzarVault vault,
        Consumer<String> speaker,
        Runnable stopper,
        BiConsumer<Integer, String> timerScheduler,
        ZoyaDeviceController deviceCtrl,
        ZoyaSmartMemory smartMemory,
        ZoyaScreenSecretary secretary,
        ZoyaDeepResearch deepResearch,
        ZoyaCommController commCtrl,
        ZoyaBriefingEngine briefing,
        ZoyaVisionAssistant visionAssistant,
        ZoyaNavSosEngine navSos,
        ZoyaShortcutStore shortcuts,
        ZoyaCallAssistant callAssistant,
        ZoyaLocationEngine locationEngine
    ) {
        this.vault = vault;
        this.speaker = speaker;
        this.stopper = stopper;
        this.timerScheduler = timerScheduler;
        this.deviceCtrl = deviceCtrl;
        this.smartMemory = smartMemory;
        this.secretary = secretary;
        this.deepResearch = deepResearch;
        this.commCtrl = commCtrl;
        this.briefing = briefing;
        this.visionAssistant = visionAssistant;
        this.navSos = navSos;
        this.shortcuts = shortcuts;
        this.callAssistant = callAssistant;
        this.locationEngine = locationEngine;
    }

    void setCompoundEngine(ZoyaCompoundCommandEngine engine) {
        this.compoundEngine = engine;
    }

    void setPaymentContext(android.content.Context ctx) {
        this.paymentCtx = ctx == null ? null : ctx.getApplicationContext();
    }

    boolean handle(String raw) {
        if (raw == null) return false;
        String t = raw.trim();
        String gateReply = ZoyaSafetyGate.tryHandleResponse(t);
        if (gateReply != null) {
            AbuzarBus.log("me", t);
            AbuzarBus.log("ai", gateReply);
            speaker.accept(gateReply);
            return true;
        }
        if (STOP_P.matcher(t).matches()) {
            AbuzarBus.log("me", t);
            ZoyaAutonomousWebAgent.cancelActiveTask();
            ZoyaSafetyGate.cancelNow();
            stopper.run();
            return true;
        }
        String lowFast = t.toLowerCase(Locale.ROOT);
        if (lowFast.contains("focus mode") || lowFast.contains("focus guard") || lowFast.equals("focus band karo") || lowFast.equals("stop focus")) {
            AbuzarBus.log("me", t);
            String ans;
            if (lowFast.contains("stop") || lowFast.contains("band") || lowFast.contains("off")) {
                ans = ZoyaFocusGuardian.stop();
            } else {
                Matcher tm = TIMER_P.matcher(lowFast);
                int mins = 25;
                if (tm.find()) {
                    int val = ZoyaSafeUtil.parseIntClamped(tm.group(1), 25, 1, 240);
                    String u = tm.group(2) == null ? "m" : tm.group(2).toLowerCase(Locale.ROOT);
                    mins = u.startsWith("h") ? Math.min(240, val * 60) : val;
                }
                ans = ZoyaFocusGuardian.start(mins, "Focus Session", speaker);
            }
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        if (paymentCtx != null && (lowFast.contains("credit status") || lowFast.contains("api credit")
            || lowFast.contains("kitna credit") || lowFast.contains("usage report") || lowFast.contains("credit report"))) {
            AbuzarBus.log("me", t);
            String detailed = ZoyaCreditLedger.buildDetailedReport(paymentCtx, vault);
            String spoken = ZoyaCreditLedger.buildVoiceSummary(paymentCtx, vault);
            AbuzarBus.log("ai", detailed);
            speaker.accept(spoken);
            return true;
        }
        if (paymentCtx != null && (lowFast.contains("instant beat") || lowFast.contains("filler beat"))) {
            AbuzarBus.log("me", t);
            boolean turnOff = lowFast.contains("off") || lowFast.contains("band");
            ZoyaInstantBeats.setEnabled(paymentCtx, !turnOff);
            String ans = "⚡ 0ms Instant Filler Beats " + (turnOff ? "OFF kar diye hain." : "ON kar diye hain — ab har heavy sawaal par 0ms response milega.");
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        if (paymentCtx != null && (lowFast.contains("whatsapp messages") || lowFast.contains("instagram messages")
            || lowFast.contains("naya message aaya") || lowFast.contains("recent messages"))) {
            AbuzarBus.log("me", t);
            String filt = lowFast.contains("instagram") ? "Instagram" : (lowFast.contains("whatsapp") ? "WhatsApp" : "");
            String res = ZoyaSocialAutoPilot.summarizeRecentMessages(filt);
            AbuzarBus.log("ai", res);
            speaker.accept(res);
            return true;
        }
        String specId = ZoyaSubagentCrew.detectSpecialistTrigger(t);
        if (specId != null && paymentCtx != null) {
            AbuzarBus.log("me", t);
            String res = ZoyaSubagentCrew.dispatchAsync(paymentCtx, vault, specId, t, speaker);
            AbuzarBus.log("ai", res);
            speaker.accept(res);
            return true;
        }
        if (ZoyaSnoozeParser.isSnoozeCommand(t)) {
            int secs = ZoyaSnoozeParser.parseSnoozeDelaySeconds(t);
            if (secs > 0) {
                AbuzarBus.log("me", t);
                timerScheduler.accept(secs, "Snoozed Reminder");
                String label = secs >= 3600 ? ((secs / 3600) + " hour") : ((Math.max(1, secs / 60)) + " min");
                String ans = "⏰ Reminder " + label + " ke liye snooze kar diya hai, " + vault.bossTitle() + ".";
                AbuzarBus.log("ai", ans);
                speaker.accept(ans);
                return true;
            }
        }
        if (MY_NAME_P.matcher(t).find()) {
            AbuzarBus.log("me", t);
            String ans = "Aapka naam " + vault.bossName() + " hai, " + vault.bossTitle() + ".";
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        String lowCmd = t.toLowerCase(Locale.ROOT);
        if (lowCmd.contains("lower your hand") || lowCmd.contains("lower hand") || lowCmd.equals("lower it")
            || lowCmd.contains("hand down") || lowCmd.contains("hath niche") || lowCmd.contains("haath niche")) {
            AbuzarBus.log("me", t);
            AbuzarBus.triggerEmotionClip("", 0L);
            String ans = "Ji " + vault.bossTitle() + ", haath niche kar liya hai.";
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        if (lowCmd.contains("left hand") || lowCmd.contains("baya hath") || lowCmd.contains("baaya haath")) {
            AbuzarBus.log("me", t);
            String ans = "Ji " + vault.bossTitle() + ", baaya haath upar kar liya hai.";
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        if (lowCmd.contains("right hand") || lowCmd.contains("daya hath") || lowCmd.contains("daaya haath")
            || lowCmd.contains("raise your hand") || lowCmd.contains("raise hand") || lowCmd.contains("hath upar") || lowCmd.contains("haath upar")) {
            AbuzarBus.log("me", t);
            String ans = "Ji " + vault.bossTitle() + ", haath upar utha liya hai.";
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        if (lowCmd.contains("count") || lowCmd.contains("123") || lowCmd.contains("1 2 3") || lowCmd.contains("ginti")) {
            AbuzarBus.log("me", t);
            String ans = "One, two, three — bilkul " + vault.bossTitle() + "!";
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        if (lowCmd.contains("thumbs up") || lowCmd.contains("shabash")) {
            AbuzarBus.log("me", t);
            String ans = "Shabash " + vault.bossTitle() + ", bilkul perfect!";
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        if (lowCmd.contains("wink") || lowCmd.contains("aankh mar")) {
            AbuzarBus.log("me", t);
            String ans = "Dekhiye " + vault.bossTitle() + "!";
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        if (lowCmd.contains("sad") || lowCmd.contains("udaas")) {
            AbuzarBus.log("me", t);
            String ans = "Kya hua " + vault.bossTitle() + "? Main aapke saath hoon.";
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        if (lowCmd.contains("angry") || lowCmd.contains("gussa")) {
            AbuzarBus.log("me", t);
            String ans = "Gussa mat kijiye " + vault.bossTitle() + ", sab thik ho jayega.";
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        if (lowCmd.contains("rotate 360") || lowCmd.contains("360 degree") || lowCmd.contains("360 rotate") || lowCmd.contains("ghoom jao")) {
            AbuzarBus.log("me", t);
            String ans = "Dekhiye " + vault.bossTitle() + ", 360 degree rotate kar rahi hoon.";
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        if (lowCmd.contains("laugh") || lowCmd.contains("hanso") || lowCmd.contains("haso")) {
            AbuzarBus.log("me", t);
            String ans = "Haha, zaroor " + vault.bossTitle() + "!";
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        if (paymentCtx != null) {
            String lowCos = t.toLowerCase(Locale.ROOT);
            boolean wantsCosmic = lowCos.contains("cosmic scanner") || lowCos.contains("ask the globe")
                || lowCos.contains("hologram earth") || lowCos.contains("satellite earth")
                || lowCos.contains("duniya mein kya chal raha") || lowCos.contains("duniya me kya chal raha")
                || lowCos.contains("दुनिया में क्या चल रहा") || lowCos.contains("पूरी दुनिया")
                || lowCos.contains("solar system dikhao") || lowCos.contains("सोलर सिस्टम दिखाओ")
                || lowCos.contains("black hole dikhao") || lowCos.contains("ब्लैक होल दिखाओ")
                || lowCos.contains("galaxy dikhao") || lowCos.contains("गैलेक्सी दिखाओ")
                || lowCos.contains("multiverse dikhao") || lowCos.contains("मल्टीवर्स दिखाओ")
                || lowCos.contains("universe dikhao") || lowCos.contains("यूनिवर्स दिखाओ");
            if (wantsCosmic) {
                String cMode = "earth";
                String cQuery = "";
                if (lowCos.contains("black hole") || lowCos.contains("ब्लैक होल")) cMode = "blackhole";
                else if (lowCos.contains("multiverse") || lowCos.contains("मल्टीवर्स")) cMode = "multiverse";
                else if (lowCos.contains("universe") || lowCos.contains("यूनिवर्स")) cMode = "universe";
                else if (lowCos.contains("galaxy") || lowCos.contains("गैलेक्सी")) cMode = "galaxy";
                else if (lowCos.contains("solar") || lowCos.contains("सोलर")) cMode = "solar";
                else if (lowCos.contains("duniya") || lowCos.contains("दुनिया")) cQuery = "Global Intel";
                try {
                    android.content.Intent ci = new android.content.Intent(paymentCtx, AgentHqHudActivity.class);
                    ci.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                    ci.putExtra(AgentHqHudActivity.EXTRA_START_TAB, "globe");
                    ci.putExtra(AgentHqHudActivity.EXTRA_GLOBE_MODE, cMode);
                    if (!cQuery.isEmpty()) ci.putExtra(AgentHqHudActivity.EXTRA_GLOBE_QUERY, cQuery);
                    paymentCtx.startActivity(ci);
                    String ans = "3D Cosmic Scanner (" + cMode + ") open kar diya hai, " + vault.bossTitle() + ".";
                    AbuzarBus.log("me", t);
                    AbuzarBus.log("ai", ans);
                    speaker.accept(ans);
                    return true;
                } catch (Throwable ignored) {}
            }
            String payRes = ZoyaPaymentEngine.handleVoicePaymentCommand(paymentCtx, vault, commCtrl, t);
            if (payRes != null) {
                AbuzarBus.log("me", t);
                AbuzarBus.log("ai", payRes);
                speaker.accept(payRes);
                return true;
            }
        }
        if (compoundEngine != null && compoundEngine.handle(t)) return true;
        if (locationEngine != null && locationEngine.handle(t)) return true;
        if (navSos != null && navSos.handle(t)) return true;
        if (shortcuts != null && shortcuts.handle(t)) return true;
        if (deepResearch != null && deepResearch.handle(t)) return true;
        if (briefing != null && briefing.handle(t)) return true;
        if (visionAssistant != null && visionAssistant.handle(t)) return true;
        if (callAssistant != null && callAssistant.handle(t)) return true;
        if (commCtrl != null && commCtrl.handle(t)) return true;
        if (deviceCtrl != null && deviceCtrl.handle(t)) return true;
        if (secretary != null && secretary.handle(t)) return true;
        if (smartMemory != null && smartMemory.handle(t)) return true;

        Matcher rm = REM_P.matcher(t);
        if (rm.find()) {
            AbuzarBus.log("me", t);
            vault.addNote(rm.group(1));
            String ans = "Okay " + vault.bossTitle() + ", maine secure memory mein save kar liya hai.";
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        if (FORGET_P.matcher(t).find()) {
            AbuzarBus.log("me", t);
            String ans;
            if (vault.safetyGateEnabled()) {
                ans = ZoyaSafetyGate.arm("Clear all saved notes & memories", () -> {
                    vault.clearActiveNotes();
                    return "Saare saved notes clear kar diye hain.";
                });
            } else {
                vault.clearActiveNotes();
                ans = "Saare saved notes clear kar diye hain.";
            }
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        if (TIME_P.matcher(t).find()) {
            AbuzarBus.log("me", t);
            String now = new SimpleDateFormat("h:mm a", new Locale("en", "IN")).format(new Date());
            String ans = "Abhi time " + now + " ho raha hai, " + vault.bossTitle() + ".";
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        if (t.toLowerCase(Locale.ROOT).contains("timer")) {
            Matcher tm = TIMER_P.matcher(t);
            if (tm.find()) {
                int n = ZoyaSafeUtil.parseIntClamped(tm.group(1), 1, 1, 86400);
                String u = tm.group(2).toLowerCase(Locale.ROOT);
                int sec = (u.startsWith("sec")) ? n
                    : (u.startsWith("hour")) ? n * 3600
                    : n * 60;
                sec = Math.max(1, Math.min(86400, sec));
                String label = tm.group(0);
                AbuzarBus.log("me", t);
                String ans = label + " ka timer start kar diya hai.";
                AbuzarBus.log("ai", ans);
                speaker.accept(ans);
                timerScheduler.accept(sec, label);
                return true;
            }
        }
        return false;
    }
}
