package com.neuropilot.assistant;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import com.neuropilot.assistant.repair.RepairCore;
import java.util.List;
import java.util.Locale;

final class ZoyaCallDelegateEngine {
    private static volatile boolean active = false;
    private static volatile boolean incomingCall = false;
    private static volatile String targetName = "";
    private static volatile String callPurpose = "";
    private static volatile boolean messageSpoken = false;
    private static volatile long startedMs = 0L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private ZoyaCallDelegateEngine() {}

    static boolean isActive() { return active; }
    static boolean isIncomingCall() { return active && incomingCall; }
    static String targetName() { return targetName; }
    static String callPurpose() { return callPurpose; }
    static boolean wasMessageSpoken() { return messageSpoken; }
    static void markMessageSpoken() { messageSpoken = true; }

    static void clear() {
        active = false;
        incomingCall = false;
        targetName = "";
        callPurpose = "";
        messageSpoken = false;
        startedMs = 0L;
        MAIN.removeCallbacksAndMessages(null);
    }

    static RepairCore.Result verifyTwoWayCallCapability(boolean configuredGateway, boolean userConsent) {
        return RepairCore.callCapability(configuredGateway, userConsent);
    }

    static String buildDirectSpokenScript(AbuzarVault vault) {
        String owner = (vault == null || vault.bossName().isBlank()) ? "Boss" : vault.bossName().trim();
        String persona = (vault == null || vault.activePersonaName().isBlank()) ? "Zoya" : vault.activePersonaName().trim();
        String msg = (callPurpose == null || callPurpose.isBlank()) ? "haal-chaal puchhna tha" : callPurpose.trim();
        String low = msg.toLowerCase(Locale.ROOT);
        if (low.startsWith("hello") || low.startsWith("hi ") || low.startsWith("namaste") || low.startsWith("assalam") || low.startsWith("salam")) {
            return msg + ". Main " + owner + " ki AI assistant " + persona + " bol rahi hoon.";
        }
        return "Hello namaste ji, main " + owner + " ki AI assistant " + persona + " bol rahi hoon. " + msg + ".";
    }

    static String activeDelegatePrompt(AbuzarVault vault) {
        if (!active) return "";
        String owner = vault == null ? "Boss" : vault.bossName();
        String persona = vault == null ? "Zoya" : vault.activePersonaName();
        if (incomingCall) {
            return "\n[ACTIVE INCOMING CALL HANDSFREE AI MODE]: You already answered an INCOMING phone call on loudspeaker from ("
                + targetName + "). DO NOT call make_call or start_call_delegate again. Mission: " + callPurpose + ".";
        }
        return "\n[ACTIVE HUMAN PHONE CALL DELEGATE MODE]: Call to (" + targetName
            + ") is ALREADY DIALED and active on loudspeaker. NEVER call make_call or start_call_delegate again. Deliver message: " + callPurpose + ".";
    }

    @SuppressWarnings("deprecation")
    static void boostLoudspeaker(Context ctx) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            if (Build.VERSION.SDK_INT >= 31) {
                List<AudioDeviceInfo> devs = am.getAvailableCommunicationDevices();
                for (AudioDeviceInfo d : devs) {
                    if (d.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                        am.setCommunicationDevice(d);
                        break;
                    }
                }
            }
            am.setSpeakerphoneOn(true);
            int maxM = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int maxV = am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL);
            am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(1, (int) (maxM * 0.90)), 0);
            am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, Math.max(1, (int) (maxV * 0.88)), 0);
        } catch (Exception ignored) {}
    }

    static void scheduleLoudspeakerLocks(Context ctx) {
        Context app = ctx.getApplicationContext();
        long[] delays = {1400L, 3200L, 5500L};
        for (long d : delays) {
            MAIN.postDelayed(() -> {
                if (active) boostLoudspeaker(app);
            }, d);
        }
    }

    static String activateIncomingDelegate(Context ctx, AbuzarVault vault, String callerName, String purpose) {
        String who = (callerName == null || callerName.isBlank()) ? "Caller" : callerName.trim();
        String what = (purpose == null || purpose.isBlank())
            ? "Caller ki baat dhyan se suno, politely jawab do, aur pucho unhe kya kaam hai"
            : purpose.trim();
        active = true;
        incomingCall = true;
        targetName = who;
        callPurpose = what;
        messageSpoken = false;
        startedMs = System.currentTimeMillis();
        boostLoudspeaker(ctx);
        scheduleLoudspeakerLocks(ctx);

        String out = "📞 Hands-Free Incoming Call Loudspeaker ON (" + who + ").";
        AbuzarBus.log("sys", out);
        return out;
    }

    static String startCallDelegate(Context ctx, AbuzarVault vault, ZoyaCommController commCtrl, String recipient, String purpose) {
        String who = (recipient == null || recipient.isBlank()) ? "Contact" : recipient.trim();
        String what = (purpose == null || purpose.isBlank())
            ? "Unse baat karke haal-chaal aur confirmation puchhna"
            : purpose.trim();

        if (active && (System.currentTimeMillis() - startedMs) < 20_000L) {
            return "CALL_ALREADY_ACTIVE: " + targetName + " ko call pehle se chal rahi hai, dobara dial nahi kiya.";
        }

        RepairCore.Result cap = verifyTwoWayCallCapability(false, true);
        String callRes = commCtrl != null
            ? commCtrl.callTargetDirect(who)
            : ("Call dial screen ready for " + who);
        String lowRes = callRes == null ? "" : callRes.toLowerCase(Locale.ROOT);
        boolean failed = lowRes.contains("permission off")
            || lowRes.contains("nahi mila")
            || lowRes.contains("kisko")
            || lowRes.contains("allow karein")
            || lowRes.contains("unavailable");
        if (failed) {
            clear();
            AbuzarBus.log("sys", "📞 Call could not start: " + callRes);
            return callRes;
        }
        if (callRes != null && callRes.startsWith("CALL_ALREADY_ACTIVE:")) {
            return callRes;
        }

        active = true;
        incomingCall = false;
        targetName = who;
        callPurpose = what;
        messageSpoken = false;
        startedMs = System.currentTimeMillis();
        boostLoudspeaker(ctx);
        scheduleLoudspeakerLocks(ctx);

        final Context app = ctx.getApplicationContext();
        MAIN.postDelayed(() -> {
            if (!active) return;
            try {
                AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
                boolean inCall = am != null && (am.getMode() == AudioManager.MODE_IN_CALL || am.getMode() == AudioManager.MODE_RINGTONE);
                if (!inCall) clear();
            } catch (Exception ignored) {
                clear();
            }
        }, 45_000L);

        String out = "📞 Call Dialed ONCE (" + who + "): " + callRes
            + " [Loudspeaker ON — call connect hote hi Zoya saaf Hindi mein message bol degi].";
        AbuzarBus.log("sys", out);
        return out;
    }
}
