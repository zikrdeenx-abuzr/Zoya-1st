package com.neuropilot.assistant;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
import android.telecom.TelecomManager;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

final class ZoyaCallAssistant {
    private final Context ctx;
    private final AbuzarVault vault;
    private final BiConsumer<String, Runnable> speakWithDone;
    private final Consumer<String> onAskBossDecision;
    private final Consumer<String> onStartIncomingDelegate;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean callRinging = false;
    private volatile long lastRingAnnounceMs = 0L;
    private volatile String lastCallerName = "";

    ZoyaCallAssistant(
        Context ctx,
        AbuzarVault vault,
        BiConsumer<String, Runnable> speakWithDone,
        Consumer<String> onAskBossDecision,
        Consumer<String> onStartIncomingDelegate
    ) {
        this.ctx = ctx.getApplicationContext();
        this.vault = vault;
        this.speakWithDone = speakWithDone;
        this.onAskBossDecision = onAskBossDecision;
        this.onStartIncomingDelegate = onStartIncomingDelegate;
    }

    private void speak(String text, Runnable onDone) {
        if (speakWithDone != null) speakWithDone.accept(text, onDone);
    }

    private void reply(String text) {
        AbuzarBus.log("ai", text);
        speak(text, null);
    }

    boolean isRinging() {
        return callRinging;
    }

    String lastCallerName() {
        return lastCallerName;
    }

    void onCallStateEnded(String state) {
        callRinging = false;
        main.removeCallbacksAndMessages(null);
    }

    boolean handle(String raw) {
        if (raw == null) return false;
        String low = raw.trim().toLowerCase(Locale.ROOT);
        if ((low.contains("call") || low.contains("phone") || low.contains("receive"))
            && (low.contains("baat kar") || low.contains("jawab") || low.contains("reply") || low.contains("talk"))) {
            AbuzarBus.log("me", raw);
            answerAndDelegateCall(raw);
            return true;
        }
        if (low.contains("call uthao") || low.contains("phone uthao") || low.contains("answer call") || low.contains("receive call") || low.contains("call receive") || low.contains("call utha")) {
            AbuzarBus.log("me", raw);
            answerIncomingCall(false);
            return true;
        }
        if (low.contains("call cut") || low.contains("call kato") || low.contains("phone kato") || low.contains("end call") || low.contains("reject call") || low.contains("call kaat")) {
            AbuzarBus.log("me", raw);
            endActiveCall();
            return true;
        }
        if (low.contains("auto answer on") || low.contains("auto call on") || low.contains("auto receive on")) {
            AbuzarBus.log("me", raw);
            vault.setAutoAnswerCalls(true);
            reply("Auto Call Receive ON kar diya hai, " + vault.activeSpeakerName() + ". Ab koi bhi call aane par main 3 second mein receive kar lungi.");
            return true;
        }
        if (low.contains("auto answer off") || low.contains("auto call off") || low.contains("auto receive off")) {
            AbuzarBus.log("me", raw);
            vault.setAutoAnswerCalls(false);
            reply("Auto Call Receive OFF kar diya hai. Ab call aane par main naam bol kar aapse puchungi ki receive karoon, cut karoon, ya baat kar loon.");
            return true;
        }
        return false;
    }

    void toggleAutoAnswer() {
        boolean next = !vault.autoAnswerCalls();
        vault.setAutoAnswerCalls(next);
        reply(next
            ? "Auto Call Receive ON ho gaya hai, " + vault.activeSpeakerName() + ". Incoming call aate hi main receive kar lungi."
            : "Auto Call Receive OFF kar diya hai. Ab main caller ka naam bata kar aapse puchungi.");
    }

    private String resolveContactName(String number) {
        if (number == null || number.isBlank()) return "";
        String trimmed = number.trim();
        String digits = trimmed.replaceAll("[^0-9+]", "");
        if (digits.length() < 5) return trimmed;
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return trimmed;
        }
        try {
            Uri uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(digits));
            try (Cursor c = ctx.getContentResolver().query(uri, new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    String name = c.getString(0);
                    if (name != null && !name.isBlank()) return name.trim();
                }
            }
        } catch (Exception ignored) {}
        return trimmed;
    }

    private static boolean isGenericCaller(String s) {
        if (s == null || s.isBlank()) return true;
        String low = s.trim().toLowerCase(Locale.ROOT);
        return low.equals("unknown") || low.equals("unknown number") || low.equals("private number")
            || low.equals("incoming call") || low.equals("incoming voice call") || low.equals("phone")
            || low.equals("truecaller") || low.equals("call") || low.equals("calling");
    }

    private String resolveBestCallerName(String rawNumber) {
        String byNum = resolveContactName(rawNumber);
        if (!isGenericCaller(byNum) && !byNum.matches("^[+0-9\\s\\-()]+$")) {
            return byNum;
        }
        String fromNotif = MessageListener.readActiveIncomingCallerName();
        if (!isGenericCaller(fromNotif)) {
            String looked = resolveContactName(fromNotif);
            return looked.isEmpty() ? fromNotif : looked;
        }
        String fromScreen = ZoyaAccessibilityService.readIncomingCallerFromScreen();
        if (!isGenericCaller(fromScreen)) {
            String looked = resolveContactName(fromScreen);
            return looked.isEmpty() ? fromScreen : looked;
        }
        if (!isGenericCaller(byNum)) return byNum;
        return "Unknown number";
    }

    void onIncomingRing(String callerNumber) {
        long now = System.currentTimeMillis();
        if (callRinging && (now - lastRingAnnounceMs) < 9000L) return;
        callRinging = true;
        lastRingAnnounceMs = now;
        main.removeCallbacksAndMessages(null);
        main.postDelayed(() -> announceResolvedCaller(callerNumber), 100L);
    }

    private void announceResolvedCaller(String rawNumber) {
        if (!callRinging) return;
        String who = resolveBestCallerName(rawNumber);
        lastCallerName = who;
        AbuzarBus.log("sys", "📞 Incoming call: " + who + " (Auto-Receive OFF — sirf aapke command par uthegi)");
        String speakerName = vault.activeSpeakerName();
        String alert = speakerName + ", " + who + " ki call aa rahi hai. Bolo call receive kar lo ya cut kar lo.";
        if (vault.proactiveAlerts()) {
            speak(alert, () -> {
                if (callRinging && onAskBossDecision != null) {
                    onAskBossDecision.accept(who);
                }
            });
        }
    }

    static int classifyVoiceDecision(String spokenText) {
        if (spokenText == null || spokenText.isBlank()) return 0;
        String low = " " + spokenText.trim().toLowerCase(Locale.ROOT) + " ";
        String[] rejectKeys = {
            " call cut", " call kaat", " call kato", " cut kar", " kaat do", " phone cut", " phone kato",
            " reject call", " decline call", " end call", " कॉल काट", " कॉल कट", " काट दो"
        };
        for (String k : rejectKeys) {
            if (low.contains(k)) return -1;
        }
        String[] talkKeys = {
            " tum baat karo", " aap baat karo", " zoya baat karo", " jarvis baat karo",
            " call par baat karo", " receive karke baat"
        };
        for (String k : talkKeys) {
            if (low.contains(k)) return 2;
        }
        String[] acceptKeys = {
            " call uthao", " call utha lo", " utha lo", " call receive", " receive kar lo", " receive call",
            " phone uthao", " answer call", " pickup call", " कॉल उठाओ", " कॉल रिसीव", " रिसीव कर लो"
        };
        for (String k : acceptKeys) {
            if (low.contains(k)) return 1;
        }
        return 0;
    }

    String handleLiveAction(String action) {
        String low = action == null ? "" : action.trim().toLowerCase(Locale.ROOT);
        if (low.contains("auto_on") || low.contains("enable_auto")) {
            vault.setAutoAnswerCalls(true);
            AbuzarBus.notifyListeners();
            return "Auto Call Receive turned ON. Incoming calls will be answered automatically.";
        }
        if (low.contains("auto_off") || low.contains("disable_auto")) {
            vault.setAutoAnswerCalls(false);
            AbuzarBus.notifyListeners();
            return "Auto Call Receive turned OFF. Incoming calls will announce caller name and ask Boss.";
        }
        if (low.contains("end") || low.contains("cut") || low.contains("reject") || low.contains("decline")) {
            endActiveCall();
            return "Call cut/rejected.";
        }
        if (low.contains("talk") || low.contains("delegate") || low.contains("reply") || low.contains("speak")) {
            answerAndDelegateCall("Boss permission: receive call and talk politely on loudspeaker");
            return "Call received on loudspeaker and Hands-Free AI Talk mode activated.";
        }
        answerIncomingCall(false);
        return "Call answered.";
    }

    void answerAndDelegateCall(String bossInstruction) {
        String caller = (lastCallerName == null || lastCallerName.isBlank()) ? "Caller" : lastCallerName;
        boolean ok = answerIncomingCallInternal(false, true);
        if (!ok) return;
        ZoyaCallDelegateEngine.activateIncomingDelegate(ctx, vault, caller, bossInstruction);
        main.postDelayed(() -> {
            ZoyaCallDelegateEngine.boostLoudspeaker(ctx);
            if (onStartIncomingDelegate != null) {
                onStartIncomingDelegate.accept(caller);
            }
        }, 1250L);
    }

    void answerIncomingCall(boolean fromAuto) {
        answerIncomingCallInternal(fromAuto, false);
    }

    @SuppressLint("MissingPermission")
    @SuppressWarnings("deprecation")
    private boolean answerIncomingCallInternal(boolean fromAuto, boolean forAiDelegate) {
        callRinging = false;
        boolean answered = false;
        if (ctx.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED) {
            try {
                TelecomManager tm = (TelecomManager) ctx.getSystemService(Context.TELECOM_SERVICE);
                if (tm != null) {
                    tm.acceptRingingCall();
                    answered = true;
                }
            } catch (Exception ignored) {}
        }
        if (!answered && ZoyaShizukuBridge.isReady()) {
            answered = ZoyaShizukuBridge.execShell("input keyevent 5", 2200L).ok;
        }
        if (!answered && ZoyaAccessibilityService.isConnected()) {
            answered = ZoyaAccessibilityService.answerCallViaScreen();
        }
        if (answered) {
            main.postDelayed(() -> {
                AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    try {
                        if (forAiDelegate || !vault.isEarbudsCallMode()) {
                            am.setSpeakerphoneOn(true);
                        } else {
                            ZoyaAudioRouter.applyMode(ctx, true);
                        }
                    } catch (Exception ignored) {}
                }
                if (fromAuto) {
                    String greet = vault.busyGreeting();
                    if (!greet.isEmpty()) speak(greet, null);
                }
            }, 850L);
            AbuzarBus.log("sys", forAiDelegate ? "📞 Call received on loudspeaker for AI Talk!" : "📞 Call received!");
            if (!fromAuto && !forAiDelegate) {
                reply("Call receive kar li hai, " + vault.activeSpeakerName() + ".");
            }
            return true;
        }
        reply("Call receive nahi ho paayi — Settings mein Phone permission ya Accessibility ON karein.");
        return false;
    }

    @SuppressLint("MissingPermission")
    @SuppressWarnings("deprecation")
    void endActiveCall() {
        callRinging = false;
        boolean ended = false;
        if (ctx.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED) {
            try {
                TelecomManager tm = (TelecomManager) ctx.getSystemService(Context.TELECOM_SERVICE);
                if (tm != null) {
                    ended = tm.endCall();
                }
            } catch (Exception ignored) {}
        }
        if (!ended && ZoyaShizukuBridge.isReady()) {
            ended = ZoyaShizukuBridge.execShell("input keyevent 6", 2200L).ok;
        }
        if (!ended && ZoyaAccessibilityService.isConnected()) {
            ended = ZoyaAccessibilityService.endOrRejectCallViaScreen();
        }
        if (ended) {
            AbuzarBus.log("sys", "📵 Call cut / rejected!");
            reply("Call cut kar di hai, " + vault.activeSpeakerName() + ".");
        } else {
            reply("Call cut nahi ho paayi — Phone permission ya Accessibility check karein.");
        }
    }
}
