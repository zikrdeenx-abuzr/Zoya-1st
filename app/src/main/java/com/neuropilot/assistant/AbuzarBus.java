package com.neuropilot.assistant;

import android.content.Context;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

final class AbuzarBus {
    enum OrbState { IDLE, LISTEN, THINK, SPEAK, WATCH, GESTURE }
    record ChatItem(String role, String text) {}

    static volatile OrbState state = OrbState.IDLE;
    static volatile String statusText = "Ready";
    static volatile String gestureInfo = "Gestures: off";
    static volatile boolean serviceRunning = false;
    static volatile boolean liveActive = false;
    static volatile boolean cameraActive = false;
    static volatile boolean screenVisionActive = false;
    static volatile boolean researchModeActive = false;
    static volatile boolean touchGuardActive = false;
    static volatile boolean faceSentryActive = false;
    static volatile boolean faceEnrolling = false;
    static volatile String liveExpressionLabel = "";
    static volatile boolean watchActive = false;
    static volatile boolean handGestureActive = false;
    static volatile boolean eyeGestureActive = false;
    static volatile boolean sensorActive = false;
    static volatile boolean orbActive = false;
    static volatile boolean enrollingVoice = false;
    static volatile int enrollStep = 0;
    static volatile int enrollTotal = 4;
    static volatile boolean enrollRecording = false;
    static volatile String enrollMessage = "";
    static volatile float voiceLevel = 0f;
    static volatile float voiceLow = 0f;
    static volatile float voiceMid = 0f;
    static volatile float voiceHigh = 0f;
    static volatile long voiceLevelTs = 0L;
    static volatile float userVoiceLevel = 0f;
    static volatile long userVoiceLevelTs = 0L;
    static volatile String liveLocationLabel = "";
    static volatile String voicePreviewStatus = "";
    static volatile boolean voicePreviewPlaying = false;
    static volatile String zoyaMoodLabel = "💫 Mood: Calm & Lovely";
    static volatile String activeEmotionClip = "";
    static volatile long emotionClipUntilMs = 0L;
    static volatile boolean ttsSpeaking = false;
    static volatile long ttsSilentAfterMs = 0L;
    static volatile long lastBossManualVerifyMs = 0L;
    static volatile boolean hubVisible = false;
    static volatile long lastHubHiddenMs = 0L;
    static volatile boolean requireNameWakeMode = false;
    static volatile boolean socialAwarenessActive = true;
    static volatile String lastIncomingMsgSender = "";
    static volatile String lastIncomingMsgApp = "";
    static volatile boolean preferSirAddress = false;
    static volatile boolean coolModeActive = false;
    static volatile boolean silentModeActive = false;
    static volatile String lastPdfUri = "";
    static volatile String lastPdfName = "";
    static volatile String controlStatusState = "idle";
    static volatile String controlStatusDetail = "Single-Command Controller ready.";
    static volatile long controlStatusSeq = 0L;
    static volatile boolean tvConnected = false;
    static volatile String tvConnectedName = "";
    static volatile String tvConnectedIp = "";
    static volatile long tvLastCheckMs = 0L;

    static void setTvConnectionState(boolean connected, String name, String ip) {
        tvConnected = connected;
        tvConnectedName = name == null ? "" : name.trim();
        tvConnectedIp = ip == null ? "" : ip.trim();
        tvLastCheckMs = SystemClock.elapsedRealtime();
        notifyListeners();
    }

    private static final Pattern STUDY_SERIOUS_P = Pattern.compile(
        "(padhai|padhna|study|studies|exam|exams|lecture|lectures|series|course|courses|syllabus|notes|knowledge|science|history|coding|programming|algorithm|dsa|project|assignment|important\\s+instruction|important\\s+rule|rules|सवाल|पढ़ाई|स्टडी|सीरीज|नॉलेज|इंस्ट्रक्शन|پڑھائی|سٹڈی|سیریز)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern FUNNY_CASUAL_P = Pattern.compile(
        "(funny|masti|mazak|mazaak|joke|jokes|chutkula|bakwas|gossip|timepass|hanso|haso|मस्ती|मज़ाक|मजाक|चुटकुला|مستي|مذاق|لطیفہ)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern LOWER_HAND_P = Pattern.compile(
        "(lower\\s+(?:your\\s+)?hands?|lower\\s+it|put\\s+(?:your\\s+)?hands?\\s+down|hands?\\s+down|arm\\s+down|hath\\s+niche|haath\\s+niche|neeche\\s+karo|niche\\s+karo|ہاتھ\\s+نیچے|نیچے\\s+کرو|हाथ\\s+नीचे)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern HEAD_TOUCH_P = Pattern.compile(
        "(head\\s+touch|touch\\s+head|baal|hair\\s+touch|sir\\s+chuo|bal\\s+chuo)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern HANDS_CHEER_P = Pattern.compile(
        "(raise\\s+both\\s+hands?|hands?\\s+cheer|cheer|dono\\s+hath\\s+upar|hath\\s+upar|haath\\s+upar)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern FIST_GESTURE_P = Pattern.compile(
        "(\\bfist\\b|mutthi|fist\\s+up)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern CHEST_WARM_P = Pattern.compile(
        "(chest|dil\\s+par|seene\\s+par|heart|warm)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern PALM_OFFER_P = Pattern.compile(
        "(palm|offer|hatheli|aage\\s+karo)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern SURPRISED_P = Pattern.compile(
        "(surprised|shocked|chaunk|hairan|चौंक|حیران)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern SAD_P = Pattern.compile(
        "(\\bsad\\b|udaas|dukh|dukhi|उदास|दुखी|اداس|دکھی|😢|😔)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern CHIN_SMILE_P = Pattern.compile(
        "(chin|smile|muskurao|muskuraiye|sharma|मुस्कुराओ|🙂)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern ANGRY_P = Pattern.compile(
        "(\\bangry\\b|gussa|ghussa|mad|गुस्सा|غصہ|😠|😡)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern POINT_P = Pattern.compile(
        "(point\\s+finger|point|ungli|ishara|warning|इशारा|اشارہ|☝️|👉)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern WAVE_HELLO_P = Pattern.compile(
        "^(?:hey\\s+zoya[,\\s!]*)?(hello|hi|hii|helo|namaste|namaskar|salam|assalam|good\\s+morning|good\\s+afternoon|good\\s+evening|wave|हेलो|नमस्ते|सलाम|ہیلو|السلام)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern ROTATE_360_P = Pattern.compile(
        "(rotate\\s*360|360\\s*degree|360\\s*rotate|full\\s*rotate|spin\\s*360|turn\\s*around|ghoom\\s*jao|ghumo|poora\\s*ghoom|گھوم\\s*جاؤ|چکر\\s*لگاؤ|घूम\\s+जाओ)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern LAUGH_P = Pattern.compile(
        "(hanso|haso|hansna|hasna|hasi|laugh|joke|chutkula|haha|hehe|lol|हंसो|चुटकुला|ہنسو|لطیفہ|😂|🤣)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern ROMANTIC_P = Pattern.compile(
        "(romantic|pyar|pyaar|ishq|mohabbat|love\\s+you|kiss|रोमांटिक|प्यार|इश्क|😍|😘|❤️)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern THINKING_P = Pattern.compile(
        "(socho|soch\\s+kar|thinking|think\\s+about|vichar|सोचो|सोच|🤔)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern NECK_P = Pattern.compile(
        "(gardan|neck|nod|sir\\s+hila|गर्दन|सिर\\s+हिला)",
        Pattern.CASE_INSENSITIVE
    );

    static void updateContextTitleMode(String text) {
        if (text == null || text.isBlank()) return;
        if (FUNNY_CASUAL_P.matcher(text).find()) {
            preferSirAddress = false;
        } else if (STUDY_SERIOUS_P.matcher(text).find()) {
            preferSirAddress = true;
        }
    }

    static String currentDynamicHonorific(AbuzarVault vault) {
        if (preferSirAddress) return "Sir";
        if (vault != null) {
            String bt = vault.bossTitle();
            if (bt != null && !bt.isBlank()) return bt.trim();
        }
        return "Boss";
    }

    static boolean isTtsBusy() {
        return ttsSpeaking || SystemClock.elapsedRealtime() < ttsSilentAfterMs;
    }

    static boolean canBackgroundWake() {
        if (silentModeActive || hubVisible || liveActive || isTtsBusy()) return false;
        long hidden = lastHubHiddenMs;
        if (hidden > 0L && (SystemClock.elapsedRealtime() - hidden) < 3000L) return false;
        return true;
    }

    static boolean canVoiceWake() {
        return !silentModeActive && !liveActive && !isTtsBusy();
    }

    static boolean isHoldEmotion(String clip) {
        return false;
    }

    static void setSilentMode(boolean silent) {
        silentModeActive = silent;
        if (silent) {
            state = OrbState.IDLE;
            statusText = "🔇 SILENT MODE · No Listen / No Reply";
        } else if (statusText != null && statusText.contains("SILENT MODE")) {
            statusText = "▶ PLAY MODE · Zoya Ready";
        }
        notifyListeners();
    }

    static void setRequireNameWakeMode(boolean enable) {
        requireNameWakeMode = enable;
        notifyListeners();
    }

    static void setSocialAwarenessActive(boolean enable) {
        socialAwarenessActive = enable;
        notifyListeners();
    }

    /**
     * Logs a sleek collapsed quiet-awareness pill ("Stayed quiet · you were talking to someone else ×N").
     * Collapses consecutive quiet observations into a single pill with incremented count!
     */
    static void logQuietObservation(String reason) {
        String cleanReason = (reason == null || reason.isBlank()) ? "you were talking to someone else" : reason.trim();
        if (!logs.isEmpty()) {
            int lastIdx = logs.size() - 1;
            ChatItem last = logs.get(lastIdx);
            if (last != null && "quiet".equals(last.role())) {
                String[] parts = last.text().split("\\|\\|\\|", 2);
                int prevCnt = 1;
                if (parts.length == 2) {
                    try { prevCnt = Integer.parseInt(parts[1].trim()); } catch (Exception ignored) {}
                }
                logs.set(lastIdx, new ChatItem("quiet", cleanReason + "|||" + (prevCnt + 1)));
                logSeq.incrementAndGet();
                notifyListeners();
                return;
            }
        }
        log("quiet", cleanReason + "|||1");
    }

    /**
     * Logs a live green-checkmark executable task step card with execution latency (e.g. "0.3s").
     */
    static void logTaskStep(String title, long elapsedMs, boolean ok) {
        String secStr = String.format(Locale.US, "%.1fs", Math.max(0.1, elapsedMs / 1000.0));
        String statusFlag = ok ? "OK" : "FAIL";
        log("task_step", statusFlag + "|||" + secStr + "|||" + (title == null ? "Task completed" : title.trim()));
    }

    static void triggerEmotionClip(String clip, long durationMs) {
        if (clip == null || clip.isBlank()) {
            activeEmotionClip = "";
            emotionClipUntilMs = 0L;
        } else {
            activeEmotionClip = clip.trim().toLowerCase(Locale.ROOT);
            emotionClipUntilMs = SystemClock.elapsedRealtime() + Math.max(1000L, durationMs);
        }
        notifyListeners();
    }

    static String currentEmotionClip() {
        String c = activeEmotionClip;
        if (c == null || c.isEmpty()) return "";
        if (SystemClock.elapsedRealtime() > emotionClipUntilMs) {
            activeEmotionClip = "";
            return "";
        }
        return c;
    }

    private static boolean isWordCh(char c) {
        if (Character.isLetterOrDigit(c)) return true;
        int t = Character.getType(c);
        return t == Character.NON_SPACING_MARK || t == Character.COMBINING_SPACING_MARK;
    }

    private static boolean hit(Pattern p, String s) {
        java.util.regex.Matcher m = p.matcher(s);
        while (m.find()) {
            int a = m.start();
            int b = m.end();
            boolean okL = a == 0 || !isWordCh(s.charAt(a - 1));
            boolean okR = b >= s.length() || !isWordCh(s.charAt(b));
            if (okL && okR) return true;
        }
        return false;
    }

    private static String matchActionKey(String clean, boolean includeGreet) {
        if (clean == null || clean.trim().isEmpty()) return "";
        if (clean.trim().split("\\s+").length > 7) return "";
        if (hit(LOWER_HAND_P, clean)) return "LOWER";
        if (hit(ROTATE_360_P, clean)) return "turn_360";
        if (hit(LAUGH_P, clean)) return "laugh_open";
        if (hit(ROMANTIC_P, clean)) return "romantic";
        if (hit(THINKING_P, clean)) return "thinking";
        if (hit(NECK_P, clean)) return "neck";
        if (hit(POINT_P, clean)) return "point_finger";
        if (hit(ANGRY_P, clean)) return "angry_frown";
        if (hit(SAD_P, clean)) return "sad_down";
        if (hit(SURPRISED_P, clean)) return "surprised";
        if (hit(CHIN_SMILE_P, clean)) return "chin_smile";
        if (hit(PALM_OFFER_P, clean)) return "palm_offer";
        if (hit(CHEST_WARM_P, clean)) return "chest_warm";
        if (hit(FIST_GESTURE_P, clean)) return "fist_gesture";
        if (hit(HANDS_CHEER_P, clean)) return "hands_cheer";
        if (hit(HEAD_TOUCH_P, clean)) return "head_touch";
        if (includeGreet && hit(WAVE_HELLO_P, clean)) return "wave_hello";
        return "";
    }

    static long durationForAction(String key) {
        return switch (key) {
            case "head_touch" -> 1800L;
            case "hands_cheer" -> 2000L;
            case "fist_gesture" -> 1700L;
            case "chest_warm" -> 2000L;
            case "laugh_open" -> 2800L;
            case "palm_offer" -> 2500L;
            case "surprised" -> 1400L;
            case "sad_down" -> 1700L;
            case "chin_smile" -> 3500L;
            case "angry_frown" -> 1800L;
            case "point_finger" -> 2200L;
            case "wave_hello" -> 1800L;
            case "romantic" -> 4200L;
            case "thinking" -> 3800L;
            case "neck" -> 3600L;
            case "turn_360" -> 7800L;
            default -> 2200L;
        };
    }

    static void checkLiveTranscriptForAvatarCommand(String rawTranscript) {
        if (rawTranscript == null || rawTranscript.isBlank()) return;
        String clean = rawTranscript.trim();
        updateContextTitleMode(clean);
        String key = matchActionKey(clean, false);
        if (key.isEmpty()) return;
        if ("LOWER".equals(key)) {
            if (!activeEmotionClip.isEmpty()) triggerEmotionClip("", 0L);
        } else if (!key.equals(activeEmotionClip)) {
            triggerEmotionClip(key, durationForAction(key));
        }
    }

    private static void detectEmotionClipFromUserCommand(String role, String text) {
        if (!"me".equals(role) || text == null || text.isBlank()) return;
        String clean = text.trim();
        updateContextTitleMode(clean);
        String key = matchActionKey(clean, true);
        if (key.isEmpty()) return;
        if ("LOWER".equals(key)) {
            triggerEmotionClip("", 0L);
        } else {
            triggerEmotionClip(key, durationForAction(key));
        }
    }

    static final CopyOnWriteArrayList<ChatItem> logs = new CopyOnWriteArrayList<>();
    static final AtomicLong logSeq = new AtomicLong(0L);
    private static final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
    private static volatile Context appCtx;
    private static volatile boolean inited = false;
    private static final ExecutorService saver = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean savePending = new AtomicBoolean(false);
    private static volatile com.neuropilot.assistant.repair.ChatStore durableChatStore;

    private AbuzarBus() {}

    static void subscribe(Runnable cb) { listeners.add(cb); }
    static void unsubscribe(Runnable cb) { listeners.remove(cb); }
    static void notifyListeners() {
        for (Runnable r : listeners) {
            try { r.run(); } catch (RuntimeException ignored) {}
        }
    }

    static void update(OrbState s, String msg) {
        if (s != null) state = s;
        if (msg != null) statusText = msg;
        notifyListeners();
    }

    static void publishVoiceLevel(byte[] pcm, int off, int len) {
        if (pcm == null || len < 4) return;
        long sumSq = 0L;
        double lp = 0.0, lpSq = 0.0, hpSq = 0.0;
        int prev = 0;
        int samples = 0;
        int end = Math.min(pcm.length - 1, off + len - 1);
        for (int i = off; i < end; i += 4) {
            int s = (pcm[i + 1] << 8) | (pcm[i] & 0xFF);
            sumSq += (long) s * s;
            lp += (s - lp) * 0.18;
            lpSq += lp * lp;
            double hp = s - prev;
            hpSq += hp * hp;
            prev = s;
            samples++;
        }
        if (samples == 0) return;
        double rms = Math.sqrt(sumSq / (double) samples) / 32768.0;
        double lowRms = Math.sqrt(lpSq / (double) samples) / 32768.0;
        double highRms = Math.sqrt(hpSq / (double) samples) / 32768.0;
        voiceLevel = (float) Math.min(1.0, Math.pow(rms * 6.2, 0.65));
        voiceLow = (float) Math.min(1.0, Math.pow(lowRms * 6.8, 0.68));
        voiceMid = voiceLevel;
        voiceHigh = (float) Math.min(1.0, Math.pow(highRms * 4.6, 0.70));
        voiceLevelTs = SystemClock.elapsedRealtime();
    }

    static void publishUserVoiceLevel(byte[] pcm, int len) {
        if (pcm == null || len < 4) return;
        long sumSq = 0L;
        double lp = 0.0, lpSq = 0.0, hpSq = 0.0;
        int prev = 0;
        int samples = 0;
        int end = Math.min(pcm.length - 1, len - 1);
        for (int i = 0; i < end; i += 4) {
            int s = (pcm[i + 1] << 8) | (pcm[i] & 0xFF);
            sumSq += (long) s * s;
            lp += (s - lp) * 0.18;
            lpSq += lp * lp;
            double hp = s - prev;
            hpSq += hp * hp;
            prev = s;
            samples++;
        }
        if (samples == 0) return;
        double rms = Math.sqrt(sumSq / (double) samples) / 32768.0;
        float lvl = (float) Math.min(1.0, Math.pow(rms * 7.8, 0.62));
        userVoiceLevel = lvl < 0.025f ? 0f : lvl;
        if (!ttsSpeaking && state != OrbState.SPEAK) {
            voiceLow = (float) Math.min(1.0, Math.pow((Math.sqrt(lpSq / (double) samples) / 32768.0) * 7.5, 0.65));
            voiceMid = userVoiceLevel;
            voiceHigh = (float) Math.min(1.0, Math.pow((Math.sqrt(hpSq / (double) samples) / 32768.0) * 5.2, 0.68));
        }
        userVoiceLevelTs = SystemClock.elapsedRealtime();
    }

    static void clearVoiceLevel() {
        ZoyaRoboFace.clear();
        voiceLevel = 0f;
        voiceLow = 0f;
        voiceMid = 0f;
        voiceHigh = 0f;
        voiceLevelTs = 0L;
        userVoiceLevel = 0f;
        userVoiceLevelTs = 0L;
    }

    static void publishControlStatus(String state, String detail) {
        controlStatusState = (state == null || state.isBlank()) ? "idle" : state.trim().toLowerCase(Locale.ROOT);
        controlStatusDetail = detail == null ? "" : detail.trim();
        controlStatusSeq++;
        notifyListeners();
    }

    static void setGestureInfo(String info) {
        gestureInfo = info;
        notifyListeners();
    }

    static synchronized void init(Context c) {
        if (c == null) return;
        appCtx = c.getApplicationContext();
        if (durableChatStore == null) {
            try { durableChatStore = new com.neuropilot.assistant.repair.ChatStore(appCtx); } catch (Throwable ignored) {}
        }
        if (inited) return;
        inited = true;
        reloadForCurrentMode();
    }

    static boolean persistDurableVerified(String id, String role, String body, long revision, boolean isFinal, java.io.File attachment) {
        com.neuropilot.assistant.repair.ChatStore st = durableChatStore;
        if (st == null && appCtx != null) {
            try { st = durableChatStore = new com.neuropilot.assistant.repair.ChatStore(appCtx); } catch (Throwable ignored) {}
        }
        if (st == null) return false;
        try {
            String mappedRole = "me".equals(role) || "user".equals(role) ? "user" : "assistant";
            return st.upsert(id, mappedRole, body, revision, isFinal, attachment);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static synchronized void reloadForCurrentMode() {
        Context c = appCtx;
        if (c == null) return;
        logs.clear();
        try {
            String raw = new AbuzarVault(c).loadModeChatLog();
            if (!raw.isEmpty()) {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String role = o.optString("r", "");
                    String txt = o.optString("t", "");
                    if (!role.isEmpty() && !txt.isEmpty()) {
                        logs.add(new ChatItem(role, txt));
                    }
                }
            }
        } catch (Throwable ignored) {}
        logSeq.incrementAndGet();
        notifyListeners();
    }

    private static void persistAsync() {
        final Context c = appCtx;
        if (c == null || !savePending.compareAndSet(false, true)) return;
        saver.execute(() -> {
            try { Thread.sleep(700L); } catch (Exception ignored) {}
            savePending.set(false);
            try {
                List<ChatItem> snap = new ArrayList<>(logs);
                JSONArray arr = new JSONArray();
                for (int i = Math.max(0, snap.size() - 40); i < snap.size(); i++) {
                    ChatItem it = snap.get(i);
                    if (!"me".equals(it.role()) && !"ai".equals(it.role()) && !"pdf".equals(it.role()) && !"prompt".equals(it.role()) && !"img".equals(it.role()) && !"quiz".equals(it.role()) && !"flashcards".equals(it.role())) continue;
                    String t = ("pdf".equals(it.role()) || "prompt".equals(it.role()) || "img".equals(it.role()) || "quiz".equals(it.role()) || "flashcards".equals(it.role()) || it.text().length() <= 1200) ? it.text() : it.text().substring(0, 1200);
                    arr.put(new JSONObject().put("r", it.role()).put("t", t));
                }
                new AbuzarVault(c).saveModeChatLog(arr.toString());
            } catch (Throwable ignored) {}
        });
    }

    static synchronized void log(String role, String text) {
        if (text == null || text.isBlank()) return;
        String trimmed = text.trim();
        logs.add(new ChatItem(role, trimmed));
        logSeq.incrementAndGet();
        while (logs.size() > 80) logs.remove(0);
        detectEmotionClipFromUserCommand(role, trimmed);
        if ("me".equals(role) || "ai".equals(role) || "prompt".equals(role) || "pdf".equals(role)) {
            final long seqId = logSeq.get();
            saver.execute(() -> persistDurableVerified("msg_" + seqId, role, trimmed, 1L, true, null));
        }
        persistAsync();
        notifyListeners();
    }
}
