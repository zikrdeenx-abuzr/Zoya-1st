package com.neuropilot.assistant;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;
import org.json.JSONArray;
import org.json.JSONObject;

final class AbuzarLiveSession {
    private final Context ctx;
    private final AbuzarVault vault;
    private final Supplier<String> frameProvider;
    private final Function<Boolean, String> onFlashlight;
    private final BiConsumer<Integer, String> onSetTimer;
    private final Consumer<Boolean> onToggleWatch;
    private final Consumer<Boolean> onToggleGestures;
    private final Supplier<String> onGetLocation;
    private final Function<String, String> onFindNearby;
    private final BiConsumer<Boolean, Boolean> onToggleCamera;
    private final ZoyaCommController commCtrl;
    private volatile ZoyaCompoundCommandEngine compoundEngine;
    private volatile ZoyaAutonomousWebAgent webAgent;
    private volatile AbuzarBrainApi cachedBrainApi;
    private final ZoyaCallAssistant callAssistant;
    private final ZoyaDeviceController deviceCtrl;
    private final ZoyaDeepResearch deepResearch;
    private final Function<short[], ZoyaVoiceLockEngine.VerifyResult> onVerifySpeaker;
    private final Runnable onUnauthorizedSpeaker;
    private final Runnable onStopExternalTts;
    private final Consumer<String> onSwitchPersona;
    private final Consumer<String> onElevenLabsSpeak;
    private final Function<String, String> onRunMacro;
    private final Function<Boolean, String> onToggleTouchGuard;
    private final Function<String, String> onPcGenerateCode;
    private final Function<String, String> onDeepKnowledge;
    private final Function<Boolean, String> onToggleFaceSentry;
    private final Function<String, String> onV12BrainTool;
    private final boolean startPreVerified;
    private final Runnable onEnd;
    private volatile int reconnectCount = 0;
    private volatile String sessionResumptionHandle = "";
    private volatile boolean resetSpeakerGate = false;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinkedBlockingQueue<byte[]> q = new LinkedBlockingQueue<>();
    private final ExecutorService toolExec = Executors.newSingleThreadExecutor();
    private final ExecutorService wsSendExec = Executors.newSingleThreadExecutor();
    private final AtomicBoolean stopped = new AtomicBoolean(false);
    private final String[] models;
    private final long startedAt = System.currentTimeMillis();

    private volatile WebSocket ws;
    private final Object trackLock = new Object();
    private final Object recLock = new Object();
    private final ZoyaLoopGuard loopGuard = new ZoyaLoopGuard();
    private volatile boolean aecActive = false;
    private volatile AudioRecord rec;
    private volatile AcousticEchoCanceler aec;
    private volatile NoiseSuppressor ns;
    private volatile AutomaticGainControl agc;
    private volatile AudioTrack track;
    private volatile boolean ok = false;
    private volatile boolean micAllowed = false;
    private volatile boolean greetByModel = false;
    private volatile String customGreetingInstruction = "";
    private volatile int variant = 0;
    private volatile int keySlot = 0;
    private volatile long lastActivity = System.currentTimeMillis();
    // End time (ms) of the audio we have queued for playback. While Zoya is speaking
    // (plus a short tail) the mic is replaced by silence, so she never hears herself.
    private volatile long audioEndMs = 0L;
    private volatile long playbackEndMs = 0L;
    private volatile boolean trackWriting = false;
    private volatile boolean toolRunning = false;
    private volatile long toolMuteUntilMs = 0L;
    private volatile boolean waitingForUserReply = false;
    private volatile long lastModelTurnEndMs = 0L;
    private volatile int silenceFollowUpCount = 0;
    private volatile boolean nameGateOpenForTurn = true;
    private volatile long nameGateGraceUntilMs = 0L;
    private volatile long lastInputChunkMs = 0L;
    private final com.neuropilot.assistant.repair.RepairCore.AudioQueue outboundAudioQueue = new com.neuropilot.assistant.repair.RepairCore.AudioQueue(48);
    private volatile long audioGeneration = 0L;
    private final com.neuropilot.assistant.repair.RepairCore.Transcript liveTranscript = new com.neuropilot.assistant.repair.RepairCore.Transcript();
    private volatile long turnCounter = 0L;
    private final Runnable flushUserInputRunnable = this::flushUserInputNow;
    private final ZoyaClapWakeEngine liveClapEngine = new ZoyaClapWakeEngine();
    private volatile long liveStartedMs = 0L;
    private volatile long suppressModelUntilMs = 0L;
    private volatile long headsetCheckedAt = 0L;
    private volatile boolean headsetOn = false;
    private volatile ZoyaAudioRouter.FocusHandle audioFocusHandle;
    private volatile boolean audioFocusYielded = false;
    private final StringBuilder inBuf = new StringBuilder();
    private final StringBuilder outBuf = new StringBuilder();

    AbuzarLiveSession(
        Context ctx,
        AbuzarVault vault,
        Supplier<String> frameProvider,
        Function<Boolean, String> onFlashlight,
        BiConsumer<Integer, String> onSetTimer,
        Consumer<Boolean> onToggleWatch,
        Consumer<Boolean> onToggleGestures,
        Supplier<String> onGetLocation,
        Function<String, String> onFindNearby,
        BiConsumer<Boolean, Boolean> onToggleCamera,
        ZoyaCommController commCtrl,
        ZoyaCallAssistant callAssistant,
        ZoyaDeviceController deviceCtrl,
        ZoyaDeepResearch deepResearch,
        Function<short[], ZoyaVoiceLockEngine.VerifyResult> onVerifySpeaker,
        Runnable onUnauthorizedSpeaker,
        Runnable onStopExternalTts,
        Consumer<String> onSwitchPersona,
        Consumer<String> onElevenLabsSpeak,
        Function<String, String> onRunMacro,
        Function<Boolean, String> onToggleTouchGuard,
        Function<String, String> onPcGenerateCode,
        Function<String, String> onDeepKnowledge,
        Function<Boolean, String> onToggleFaceSentry,
        Function<String, String> onV12BrainTool,
        boolean startPreVerified,
        Runnable onEnd
    ) {
        this.ctx = ctx.getApplicationContext();
        this.vault = vault;
        this.frameProvider = frameProvider;
        this.onFlashlight = onFlashlight;
        this.onSetTimer = onSetTimer;
        this.onToggleWatch = onToggleWatch;
        this.onToggleGestures = onToggleGestures;
        this.onGetLocation = onGetLocation;
        this.onFindNearby = onFindNearby;
        this.onToggleCamera = onToggleCamera;
        this.commCtrl = commCtrl;
        this.callAssistant = callAssistant;
        this.deviceCtrl = deviceCtrl;
        this.deepResearch = deepResearch;
        this.onVerifySpeaker = onVerifySpeaker;
        this.onUnauthorizedSpeaker = onUnauthorizedSpeaker;
        this.onStopExternalTts = onStopExternalTts;
        this.onSwitchPersona = onSwitchPersona;
        this.onElevenLabsSpeak = onElevenLabsSpeak;
        this.onRunMacro = onRunMacro;
        this.onToggleTouchGuard = onToggleTouchGuard;
        this.onPcGenerateCode = onPcGenerateCode;
        this.onDeepKnowledge = onDeepKnowledge;
        this.onToggleFaceSentry = onToggleFaceSentry;
        this.onV12BrainTool = onV12BrainTool;
        this.startPreVerified = startPreVerified;
        this.onEnd = onEnd;
        this.models = new String[]{vault.liveModel(), "gemini-2.5-flash-native-audio-preview-12-2025", "gemini-2.5-flash-live-preview"};
    }

    void setCompoundEngine(ZoyaCompoundCommandEngine engine) {
        this.compoundEngine = engine;
    }

    void setWebAgent(ZoyaAutonomousWebAgent agent) {
        this.webAgent = agent;
    }

    private AbuzarBrainApi sharedBrainApi() {
        if (cachedBrainApi == null) cachedBrainApi = new AbuzarBrainApi(ctx, vault);
        return cachedBrainApi;
    }

    void start() {
        if (!AbuzarNet.isOnline(ctx)) {
            AbuzarBus.log("sys", "No internet connection. Offline mode active.");
            stop();
            return;
        }
        if (ZoyaCallDelegateEngine.isActive()) {
            ZoyaCallDelegateEngine.boostLoudspeaker(ctx);
        } else {
            ZoyaAudioRouter.applyMode(ctx, vault.isEarbudsCallMode());
        }
        int usage = vault.isEarbudsCallMode() ? AudioAttributes.USAGE_VOICE_COMMUNICATION : AudioAttributes.USAGE_MEDIA;
        int minBuf = AudioTrack.getMinBufferSize(24000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        synchronized (trackLock) {
            track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build())
                .setAudioFormat(new AudioFormat.Builder()
                    .setSampleRate(24000)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build())
                .setBufferSizeInBytes(Math.max(minBuf * 4, 24000))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build();
            try { track.setVolume(AudioTrack.getMaxVolume()); } catch (Throwable ignored) {}
        }
        audioFocusYielded = false;
        audioFocusHandle = ZoyaAudioRouter.requestSpeechFocus(ctx, vault.isEarbudsCallMode(), change -> {
            if (change == android.media.AudioManager.AUDIOFOCUS_LOSS
                || change == android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                audioFocusYielded = true;
                q.clear();
                if (onStopExternalTts != null) onStopExternalTts.run();
                try { if (track != null) { track.pause(); track.flush(); } } catch (Throwable ignored) {}
                AbuzarBus.clearVoiceLevel();
                AbuzarBus.log("sys", "🔇 AudioFocus yielded (call / voice media active)");
            } else if (change == android.media.AudioManager.AUDIOFOCUS_GAIN) {
                audioFocusYielded = false;
                try { if (track != null && !stopped.get()) track.play(); } catch (Throwable ignored) {}
            }
        });
        track.play();

        Thread playThread = new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO);
            while (!stopped.get()) {
                try {
                    byte[] b = q.take();
                    if (b.length > 0 && !stopped.get() && !audioFocusYielded && track != null) {
                        trackWriting = true;
                        try {
                            int off = 0;
                            while (off < b.length && !stopped.get()) {
                                int len = Math.min(1920, b.length - off);
                                long nowW = System.currentTimeMillis();
                                playbackEndMs = Math.max(nowW, playbackEndMs) + Math.max(18L, len / 48L);
                                byte[] loudChunk = AbuzarTtsEngine.boostPcmLoudness(b, off, len, 1.65f);
                                AbuzarBus.publishVoiceLevel(loudChunk, 0, loudChunk.length);
                                synchronized (trackLock) {
                                    if (track == null || stopped.get()) break;
                                    ZoyaRoboFace.cue(track, loudChunk);
                                    track.write(loudChunk, 0, loudChunk.length);
                                }
                                off += len;
                            }
                            playbackEndMs = Math.max(playbackEndMs, System.currentTimeMillis() + 120L);
                        } finally {
                            trackWriting = false;
                        }
                    }
                } catch (Exception ignored) {
                    trackWriting = false;
                }
            }
        }, "zoya-live-play");
        playThread.setDaemon(true);
        playThread.start();

        new Thread(() -> {
            while (!stopped.get()) {
                try { Thread.sleep(1000); } catch (Exception e) { break; }
                long now = System.currentTimeMillis();
                if (now < audioEndMs + 2000L) {
                    lastActivity = now;
                    if (waitingForUserReply) lastModelTurnEndMs = Math.max(lastModelTurnEndMs, audioEndMs);
                }
                waitingForUserReply = false;
                if (ok && (now - lastActivity > 300_000L || now - startedAt > 2_700_000L)) {
                    stop();
                    break;
                }
            }
        }).start();

        new Thread(() -> {
            while (!stopped.get()) {
                try { Thread.sleep(1000); } catch (Exception e) { break; }
                if (ok && AbuzarBus.cameraActive) {
                    String f = frameProvider.get();
                    if (f != null && !f.isEmpty() && ws != null) {
                        try {
                            JSONObject msg = new JSONObject().put("realtimeInput",
                                new JSONObject().put("video", new JSONObject().put("data", f).put("mimeType", "image/jpeg")));
                            ws.send(msg.toString());
                        } catch (Exception ignored) {}
                    }
                }
            }
        }).start();

        main.postDelayed(this::micReady, 2500L);
        connect();
    }

    void micReady() {
        micAllowed = true;
        maybeStartMic();
    }

    void enableModelGreeting() {
        greetByModel = false;
        micAllowed = true;
        maybeStartMic();
    }

    void enableCustomTimeGreeting(String instruction) {
        customGreetingInstruction = instruction == null ? "" : instruction.trim();
        greetByModel = true;
        micAllowed = true;
        maybeStartMic();
    }

    private synchronized void maybeStartMic() {
        if (ok && micAllowed && rec == null && !stopped.get()) startMic();
    }

    private void sendInternalNudge(String instruction) {
        WebSocket w = ws;
        if (!ok || stopped.get() || w == null || instruction == null || instruction.isBlank()) return;
        try {
            w.send(new JSONObject().put("realtimeInput", new JSONObject().put("text", instruction)).toString());
        } catch (Exception ignored) {}
    }

    private synchronized void flushUserInputNow() {
        if (inBuf.length() == 0) return;
        String spokenTxt = inBuf.toString().trim();
        inBuf.setLength(0);
        if (spokenTxt.isEmpty()) return;
        String turnId = "u_" + startedAt + "_" + (++turnCounter);
        String finalized = liveTranscript.update(turnId, spokenTxt, false, true);
        String outText = (finalized == null || finalized.isBlank()) ? spokenTxt : finalized;
        AbuzarBus.log("me", outText);
        ZoyaEmotionCore.observeUserMessage(vault, outText);
        ZoyaInfiniteMemoryDb.get(ctx).autoObserve(vault, outText);
        ZoyaDailyLearner.observeDaily(ctx, vault, outText);
    }

    private boolean isBlockedByNameGuardNow() {
        if (ZoyaCallDelegateEngine.isActive()) return false;
        long now = System.currentTimeMillis();
        if (now < suppressModelUntilMs) return true;
        if (!AbuzarBus.requireNameWakeMode) return false;
        return !nameGateOpenForTurn && now > nameGateGraceUntilMs;
    }

    void sendText(String text) {
        if (!ok || stopped.get() || ws == null) return;
        lastActivity = System.currentTimeMillis();
        waitingForUserReply = false;
        silenceFollowUpCount = 0;
        nameGateOpenForTurn = true;
        suppressModelUntilMs = 0L;
        AbuzarBus.log("me", text);
        try {
            ws.send(new JSONObject().put("realtimeInput", new JSONObject().put("text", text)).toString());
        } catch (Exception ignored) {}
    }

    void sendImageAndText(String imageB64, String text) {
        if (!ok || stopped.get() || ws == null) return;
        lastActivity = System.currentTimeMillis();
        nameGateOpenForTurn = true;
        suppressModelUntilMs = 0L;
        try {
            if (imageB64 != null && !imageB64.isEmpty()) {
                JSONObject imgMsg = new JSONObject().put("realtimeInput",
                    new JSONObject().put("mediaChunks", new JSONArray().put(
                        new JSONObject().put("mimeType", "image/jpeg").put("data", imageB64)
                    )));
                ws.send(imgMsg.toString());
            }
            if (text != null && !text.isBlank()) {
                ws.send(new JSONObject().put("realtimeInput", new JSONObject().put("text", text)).toString());
            }
        } catch (Exception ignored) {}
    }

    private JSONObject ty(String t) throws Exception { return new JSONObject().put("type", t); }

    private JSONObject fn(String name, String desc, JSONObject props, JSONArray req) throws Exception {
        JSONObject o = new JSONObject().put("name", name).put("description", desc);
        if (props != null) {
            JSONObject p = new JSONObject().put("type", "OBJECT").put("properties", props);
            if (req != null) p.put("required", req);
            o.put("parameters", p);
        }
        return o;
    }

    private JSONArray tools(boolean includeSearch) throws Exception {
        JSONArray f = new JSONArray()
            .put(fn("remember", "Save note to vault", new JSONObject().put("note", ty("STRING")), new JSONArray().put("note")))
            .put(fn("get_time", "Current date and time", null, null))
            .put(fn("set_timer", "Set timer in seconds", new JSONObject().put("seconds", ty("NUMBER")).put("label", ty("STRING")), new JSONArray().put("seconds")))
            .put(fn("get_battery", "Battery percent and charging", null, null))
            .put(fn("flashlight", "Torch on/off", new JSONObject().put("on", ty("BOOLEAN")), new JSONArray().put("on")))
            .put(fn("set_volume", "Set volume 0-100", new JSONObject().put("percent", ty("NUMBER")), new JSONArray().put("percent")))
            .put(fn("toggle_watch", "Camera watch mode on/off", new JSONObject().put("enable", ty("BOOLEAN")), new JSONArray().put("enable")))
            .put(fn("toggle_gestures", "Hand/eye gestures on/off", new JSONObject().put("enable", ty("BOOLEAN")), new JSONArray().put("enable")))
            .put(fn("open_map", "Google Maps place or route", new JSONObject().put("query", ty("STRING")).put("navigate", ty("BOOLEAN")), new JSONArray().put("query")))
            .put(fn("set_audio_mode", "Audio: earbuds or speaker", new JSONObject().put("mode", ty("STRING")), new JSONArray().put("mode")))
            .put(fn("get_live_location", "Live GPS address", null, null))
            .put(fn("find_nearby_places", "Nearby shops/hotels/hospitals", new JSONObject().put("category", ty("STRING")).put("open_map", ty("BOOLEAN")), new JSONArray().put("category")))
            .put(fn("toggle_camera", "Live back/front camera on/off", new JSONObject().put("enable", ty("BOOLEAN")).put("facing", ty("STRING")), new JSONArray().put("enable")))
            .put(fn("set_guest_permission", "Allow/revoke guest talk", new JSONObject().put("allow", ty("BOOLEAN")).put("minutes", ty("NUMBER")), new JSONArray().put("allow")))
            .put(fn("send_whatsapp", "Send WhatsApp message", new JSONObject().put("recipient", ty("STRING")).put("message", ty("STRING")), new JSONArray().put("recipient").put("message")))
            .put(fn("make_whatsapp_call", "WhatsApp voice/video call", new JSONObject().put("recipient", ty("STRING")).put("video", ty("BOOLEAN")), new JSONArray().put("recipient")))
            .put(fn("send_sms", "Send SMS message", new JSONObject().put("recipient", ty("STRING")).put("message", ty("STRING")), new JSONArray().put("recipient").put("message")))
            .put(fn("make_call", "Place a normal phone call to any contact name or phone number. ALWAYS use make_call for normal calling.", new JSONObject().put("recipient", ty("STRING")), new JSONArray().put("recipient")))
            .put(fn("manage_call", "Call: answer|answer_and_talk|end|auto_on|auto_off", new JSONObject().put("action", ty("STRING")), new JSONArray().put("action")))
            .put(fn("open_app", "Open any installed app", new JSONObject().put("app_name", ty("STRING")), new JSONArray().put("app_name")))
            .put(fn("play_music", "Play song/video/trailer directly with optional exact timestamp jump! platform=local_phone|my_files|youtube|youtube_music|spotify, start_seconds=optional number (e.g. 49 for 49s, 80 for 1:20). For ANY YouTube video/song/trailer ALWAYS call play_music(platform=youtube, start_seconds=N) directly — NEVER use run_ui_sequence for YouTube. For phone/local/My Files audio use platform=local_phone with start_seconds.", new JSONObject().put("query", ty("STRING")).put("platform", ty("STRING")).put("start_seconds", ty("NUMBER")), new JSONArray().put("query")))
            .put(fn("run_compound_command", "Execute ANY single or multi-step phone control command atomically in one shot (e.g. YouTube play + 49 sec skip, local phone music + seek, Wi-Fi/Bluetooth/Torch/Brightness/Volume/Dark Mode/Settings chains).", new JSONObject().put("command", ty("STRING")), new JSONArray().put("command")))
            .put(fn("control_media", "Control active local background music OR YouTube/Spotify playback: action=pause|stop|resume|play|next|previous|seek|skip_ad, seconds=optional seek seconds, is_relative=optional boolean. ALWAYS call this to pause/stop/resume/seek local or YouTube music!", new JSONObject().put("action", ty("STRING")).put("seconds", ty("NUMBER")).put("is_relative", ty("BOOLEAN")), new JSONArray().put("action")))
            .put(fn("learn_and_save_skill", "Permanently save a newly learned skill, app UI tip, user correction, or habit into SQLite memory so you remember it forever.", new JSONObject().put("topic", ty("STRING")).put("lesson", ty("STRING")).put("app_name", ty("STRING")), new JSONArray().put("topic").put("lesson")))
            .put(fn("google_research", "3-Stage Claude/ChatGPT-level Deep Research with Comparison Table, Warnings, Copyable Master Prompt card & Executive Styled PDF.", new JSONObject().put("topic", ty("STRING")).put("open_google", ty("BOOLEAN")), new JSONArray().put("topic")))
            .put(fn("set_research_mode", "Deep Research mode on/off", new JSONObject().put("enable", ty("BOOLEAN")), new JSONArray().put("enable")))
            .put(fn("run_ui_sequence", "Chain UI steps: click:X|select_date:tomorrow|dismiss_popup|wait:600|wait_text:X|scroll_find:X|type:Y|type_send:Y|swipe:up|tap_xy:x,y|nav:back (max 10 steps). If any step returns MISS, NEVER tell Boss it succeeded.", new JSONObject().put("steps", ty("STRING")), new JSONArray().put("steps")))
            .put(fn("read_screen", "Read visible screen + 9-zone x,y", null, null))
            .put(fn("control_phone", "action=unlock_phone|lock_screen|reboot|shutdown|power_dialog|wifi_on|wifi_off|bluetooth_on|bluetooth_off|data_on|data_off|click|tap_xy|double_tap|type_text|slide_up|slide_down|slide_left|slide_right|back|home|recents|notifications|quick_settings|screenshot", new JSONObject().put("action", ty("STRING")).put("target", ty("STRING")).put("submit", ty("BOOLEAN")), new JSONArray().put("action")))
            .put(fn("phone_settings", "Complete OnePlus 11R 5G (OxygenOS) A-to-Z Settings Brain (73+ settings) WITHOUT Shizuku: wifi|wifi_assistant|bluetooth|mobile_data|sim1|sim2|preferred_5g|preferred_4g|wifi_calling|data_roaming|hotspot|usb_tethering|airplane|vpn|private_dns|nfc|quick_share|screencast|dark_mode|light_mode|auto_brightness|eye_comfort|refresh_rate|120hz|60hz|screen_color_vivid|video_color_boost|auto_rotate|auto_screen_off|font_size|wallpaper|aod|edge_lighting|double_tap_wake|raise_to_wake|pocket_mistouch|dolby_atmos|o_haptics|live_caption|dnd|real_time_net_speed|battery_percentage|notification_history|battery_saver|super_power_saving|high_perf_mode|stop_charging_80|app_cloner|app_lock|auto_launch|smart_sidebar|zen_space|system_nav_gestures|system_nav_buttons|one_handed|otg|gestures_motions|ram_expansion|language|keyboard|date_time|accessibility|developer_options|storage|about_device. desired_state=on|off|toggle|open|select.", new JSONObject().put("setting", ty("STRING")).put("desired_state", ty("STRING")).put("toggle", ty("BOOLEAN")), new JSONArray().put("setting")))
            .put(fn("set_alarm", "Set alarm hour(0-23), minute", new JSONObject().put("hour", ty("NUMBER")).put("minute", ty("NUMBER")).put("label", ty("STRING")), new JSONArray().put("hour")))
            .put(fn("verify_boss_secret", "Verify Boss security question 1-5", new JSONObject().put("question_index", ty("NUMBER")).put("user_answer", ty("STRING")), new JSONArray().put("question_index").put("user_answer")))
            .put(fn("save_emotional_memory", "Save heartfelt Boss memory", new JSONObject().put("emotion", ty("STRING")).put("detail", ty("STRING")), new JSONArray().put("emotion").put("detail")))
            .put(fn("set_zoya_mood", "Mood: DEEP_ROMANTIC|CALM_LOVELY|EXCITED_HAPPY|SOFT_CARING|HURT_SULKING|LATE_NIGHT_TENDER|FOCUSED_SMART", new JSONObject().put("mood", ty("STRING")).put("reason", ty("STRING")), new JSONArray().put("mood")))
            .put(fn("switch_persona", "Switch AI: zoya|jarvis|friday|ultron", new JSONObject().put("persona", ty("STRING")), new JSONArray().put("persona")))
            .put(fn("switch_voice_engine", "Switch TTS voice provider: gemini|elevenlabs|maya|sarvam|cartesia|azure|gcloud", new JSONObject().put("provider", ty("STRING")), new JSONArray().put("provider")))
            .put(fn("youtube_channel_stats", "YouTube channel subs & views", new JSONObject().put("channel_handle", ty("STRING")), null))
            .put(fn("manage_calendar", "Calendar: list or create", new JSONObject().put("action", ty("STRING")).put("title", ty("STRING")).put("hour", ty("NUMBER")).put("minute", ty("NUMBER")).put("days_ahead", ty("NUMBER")), new JSONArray().put("action")))
            .put(fn("book_movie_tickets", "Autonomously open BookMyShow and book movie tickets (selects movie, day/date, and showtimes automatically; stops before payment).", new JSONObject().put("movie", ty("STRING")).put("city", ty("STRING")).put("date", ty("STRING")).put("time", ty("STRING")), new JSONArray().put("movie")))
            .put(fn("autonomous_web_agent", "Human-like Deep-Thinking Autonomous Web Agent for ANY website or direct paper/PYQ/PDF download! mode=download (finds & downloads real PDFs like NEET PYQs into Downloads) | browse (autonomously opens/navigates ANY website, dismisses popups, selects dates/days, clicks links) | current_screen (takes over & completes task on the website currently open on screen, e.g. selecting a day/date/button) | movie | stop.", new JSONObject().put("goal", ty("STRING")).put("url", ty("STRING")).put("mode", ty("STRING")), new JSONArray().put("goal")))
            .put(fn("run_macro", "Macro: night_mode|focus_mode|gaming_mode|battery_emergency|morning_brief|sos_full", new JSONObject().put("macro", ty("STRING")), new JSONArray().put("macro")))
            .put(fn("see_screen_visual", "Inspect live screen pixels + 9-zone", new JSONObject().put("question", ty("STRING")), new JSONArray().put("question")))
            .put(fn("save_infinite_memory", "Save to SQLite long-term memory", new JSONObject().put("category", ty("STRING")).put("detail", ty("STRING")), new JSONArray().put("detail")))
            .put(fn("search_infinite_memory", "Search SQLite long-term memory", new JSONObject().put("query", ty("STRING")), new JSONArray().put("query")))
            .put(fn("read_gmail_summary", "Summarize latest Gmail inbox", new JSONObject().put("unread_only", ty("BOOLEAN")), null))
            .put(fn("draft_gmail_reply", "Draft Gmail reply for email #1-5", new JSONObject().put("email_number", ty("NUMBER")).put("reply_body", ty("STRING")), new JSONArray().put("email_number").put("reply_body")))
            .put(fn("control_pc", "Full Windows PC Control: stats|open_app|create_folder|write_file|organize_folder|mouse_click|keyboard_type|hotkey|brightness|set_volume|ambient_hud|media|screenshot|find_file|move_file|lock|sleep|shutdown", new JSONObject().put("action", ty("STRING")).put("target", ty("STRING")), new JSONArray().put("action")))
            .put(fn("control_tv", "TV: discover|cast_screen|cast_youtube|open_remote|power|vol_up|vol_down|mute|up|down|left|right|ok|back|home|play|pause|youtube|netflix", new JSONObject().put("action", ty("STRING")).put("target", ty("STRING")), new JSONArray().put("action")))
            .put(fn("read_tv_screen", "Read Home TV via back camera", new JSONObject().put("question", ty("STRING")), new JSONArray().put("question")))
            .put(fn("toggle_touch_guard", "Anti-theft Touch Guard on/off", new JSONObject().put("enable", ty("BOOLEAN")), new JSONArray().put("enable")))
            .put(fn("start_call_delegate", "ONLY if Boss explicitly asks you to talk to someone ON THEIR BEHALF on loudspeaker. For normal calls ALWAYS use make_call instead.", new JSONObject().put("recipient", ty("STRING")).put("purpose", ty("STRING")), new JSONArray().put("recipient").put("purpose")))
            .put(fn("scan_food_calories", "Camera scan food calories", new JSONObject().put("food_hint", ty("STRING")), null))
            .put(fn("log_calories", "Log food kcal to daily total", new JSONObject().put("food_name", ty("STRING")).put("kcal", ty("NUMBER")), new JSONArray().put("food_name").put("kcal")))
            .put(fn("schedule_daily_research", "Schedule daily auto research", new JSONObject().put("topic", ty("STRING")).put("hour", ty("NUMBER")), new JSONArray().put("topic")))
            .put(fn("pc_generate_code", "Generate & open code on PC", new JSONObject().put("filename", ty("STRING")).put("description", ty("STRING")), new JSONArray().put("filename").put("description")))
            .put(fn("set_clap_wake", "Double-Clap wake on/off + sensitivity", new JSONObject().put("enable", ty("BOOLEAN")).put("sensitivity", ty("STRING")), new JSONArray().put("enable")))
            .put(fn("deep_knowledge_query", "domain=quran_hadith|space_universe|quran_and_science", new JSONObject().put("domain", ty("STRING")).put("question", ty("STRING")), new JSONArray().put("domain").put("question")))
            .put(fn("toggle_face_sentry", "Boss Face-Lock Sentry on/off", new JSONObject().put("enable", ty("BOOLEAN")), new JSONArray().put("enable")))
                    .put(fn("toggle_orb", "Show or hide Zoya Floating Orb bubble over other apps", new JSONObject().put("enable", ty("BOOLEAN")), new JSONArray().put("enable")))
                    .put(fn("set_name_only_guard", "Mute background voices and reply ONLY when user says Zoya, JARVIS, FRIDAY, or ULTRON by name", new JSONObject().put("enable", ty("BOOLEAN")), new JSONArray().put("enable")))
                    .put(fn("control_zoya_avatar", "Control Zoya 3D body/hand/face movement: raise_left_hand|raise_right_hand|raise_both_hands|lower_hand|count_123|thank_you_bow|thumbs_up|wink|sad|angry|serious|shy|look_left|look_right|explain|point_finger|nod|rotate_360|laugh|smile|kiss|greet_wave", new JSONObject().put("action", ty("STRING")), new JSONArray().put("action")))
            .put(fn("toggle_double_security", "Double Security silent ignore on/off", new JSONObject().put("enable", ty("BOOLEAN")), new JSONArray().put("enable")))
            .put(fn("get_prayer_times", "GPS Namaz times & Qibla angle", null, null))
            .put(fn("read_masnoon_azkaar", "Morning/Evening verified Azkaar", new JSONObject().put("period", ty("STRING")), null))
            .put(fn("log_expense", "Log daily expense in INR", new JSONObject().put("amount", ty("NUMBER")).put("category", ty("STRING")).put("note", ty("STRING")), new JSONArray().put("amount")))
            .put(fn("expense_summary", "Expense summary: today|week|month", new JSONObject().put("period", ty("STRING")), null))
            .put(fn("track_habit", "Habit: checkin or list", new JSONObject().put("action", ty("STRING")).put("habit_name", ty("STRING")), new JSONArray().put("action")))
            .put(fn("translate_text", "Real-time text translation", new JSONObject().put("text", ty("STRING")).put("target_language", ty("STRING")), new JSONArray().put("text").put("target_language")))
            .put(fn("creator_script_studio", "Viral YouTube/Reels script + prompts", new JSONObject().put("topic", ty("STRING")).put("format", ty("STRING")), new JSONArray().put("topic")))
            .put(fn("ask_loaded_document", "Ask loaded PDF/code document", new JSONObject().put("question", ty("STRING")), new JSONArray().put("question")))
            .put(fn("copy_screen_or_pdf_text", "Copy text from the currently open PDF viewer, active phone screen (uses on-device OCR even for Drive PDF Viewer), loaded PDF, or custom_text directly to Android Clipboard. ALWAYS call this when Boss asks to copy PDF text or screen text!", new JSONObject().put("source", ty("STRING")).put("custom_text", ty("STRING")), null))
            .put(fn("send_prompt_to_chat", "Deliver a complete, copyable prompt, script, notes, or text directly into the chat box (and optionally create a verified PDF card). ALWAYS call this before claiming you sent a prompt.", new JSONObject().put("title", ty("STRING")).put("content", ty("STRING")).put("also_create_pdf", ty("BOOLEAN")), new JSONArray().put("title").put("content")))
            .put(fn("find_and_send_phone_file", "Find ANY file (PDF, photo, screenshot, document, ZIP, video, audio) from phone storage (Downloads/Documents/Gallery/Zoya_PDFs) and attach/send it on WhatsApp, Gmail, Share, Open, or List recent files. action=send_whatsapp|list|open|share|gmail.", new JSONObject().put("action", ty("STRING")).put("file_query", ty("STRING")).put("file_type", ty("STRING")).put("recipient", ty("STRING")).put("caption", ty("STRING")), new JSONArray().put("action")))
            .put(fn("create_or_share_pdf", "Create verified PDF card in chat & storage or share PDF via WhatsApp/Gmail/Open. action: create|whatsapp|gmail|share|open", new JSONObject().put("action", ty("STRING")).put("topic", ty("STRING")).put("content", ty("STRING")), new JSONArray().put("action")))
            .put(fn("neet_2027_master", "NEET 2027 Coach: create custom-count (10,20,30,40,50..180) interactive MCQ quiz card, flashcards deck, full study guide, 2014-2027 NTA pattern analysis, formula sheet, or strategy PDF. action: quiz|flashcards|study_guide|era_pattern|formula|strategy|alarm_pack", new JSONObject().put("action", ty("STRING")).put("topic", ty("STRING")).put("difficulty", ty("STRING")).put("count", ty("NUMBER")), new JSONArray().put("action")))
            .put(fn("start_upi_payment", "Navi/UPI payment: recipient, amount, upi_id, app_name", new JSONObject().put("recipient", ty("STRING")).put("amount", ty("NUMBER")).put("upi_id", ty("STRING")).put("app_name", ty("STRING")).put("note", ty("STRING")), new JSONArray().put("recipient").put("amount")))
            .put(fn("shizuku_hardware_control", "Shizuku: status|unlock_phone|sleep|reboot|shutdown|wifi_on|wifi_off|bluetooth_on|bluetooth_off|data_on|data_off|tap_xy|type_text|shell", new JSONObject().put("action", ty("STRING")).put("target", ty("STRING")), new JSONArray().put("action")))
            .put(fn("manage_app_state", "Directly open App Info or enable/disable/force_stop ANY app (even disabled apps like Google Play Store) in 1 step. action=enable|disable|force_stop|open_info.", new JSONObject().put("app_name", ty("STRING")).put("action", ty("STRING")), new JSONArray().put("app_name").put("action")))
            .put(fn("stay_quiet_social", "Call silently with NO spoken reply whenever Boss is talking to someone else in the room (family/friend/bystander) so Zoya stays politely quiet and logs a subtle awareness pill.", new JSONObject().put("reason", ty("STRING")), null))
            .put(fn("set_social_awareness", "Turn Human-Like Social Awareness Mode ON or OFF (understands whether user is talking to Zoya or another person).", new JSONObject().put("enable", ty("BOOLEAN")), new JSONArray().put("enable")))
            .put(fn("forge_or_run_skill", "Create, save, RUN, list, or delete permanent reusable custom skills. action=save|run|list|delete, target_device=phone|pc.", new JSONObject().put("action", ty("STRING")).put("name", ty("STRING")).put("trigger_phrase", ty("STRING")).put("steps", ty("STRING")).put("target_device", ty("STRING")), new JSONArray().put("action")))
            .put(fn("execute_workspace_task", "Execute multi-step workspace tasks on Phone or PC with live green-checkmark progress cards: create folder, generate & save pending task lists/reports (.txt/.pdf), or organize files by category. target_device=phone|pc.", new JSONObject().put("goal", ty("STRING")).put("folder_name", ty("STRING")).put("filename", ty("STRING")).put("content", ty("STRING")).put("target_device", ty("STRING")), new JSONArray().put("goal")))
            .put(fn("open_ai_app_or_website", "Launch, search, or auto-paste a prompt into 14 top AI apps (ChatGPT, Claude, Gemini, Perplexity, DeepSeek, Grok, Copilot, Meta AI, Canva, CapCut, ElevenLabs, NotebookLM, Gamma, Notion) or 32 major websites (Amazon, Flipkart, Myntra, Zomato, Swiggy, BookMyShow, IRCTC, PW, Unacademy, NTA, NCERT, SelfStudys, GitHub, Wikipedia, etc.) in 1 command.", new JSONObject().put("site_or_app", ty("STRING")).put("query_or_prompt", ty("STRING")).put("auto_interact", ty("BOOLEAN")), new JSONArray().put("site_or_app")))
            .put(fn("human_mind_recall_suggest", "Human-Mind Second Brain: action=recall (finds exact date-stamped past conversations/ideas/plans Boss forgot, e.g. 'us din maine kya kaha tha') | suggest (thinks proactively like a human partner using saved memories & goals to suggest smart next steps) | list_oneplus_settings.", new JSONObject().put("action", ty("STRING")).put("query", ty("STRING")), new JSONArray().put("action")))
            .put(fn("check_intruder_vault", "Owner-Aware Dual-Camera Intruder Shield & Vault: action=report|arm_stealth|arm_siren|disarm|test_capture|clear. Checks who touched Boss's phone, captures Front+Back photos, or arms stealth anti-theft guard.", new JSONObject().put("action", ty("STRING")), new JSONArray().put("action")))
            .put(fn("confirm_pending_action", "Confirm or cancel a destructive action waiting in ZoyaSafetyGate (e.g. PC shutdown, clear memory, delete skill). action=confirm|cancel.", new JSONObject().put("action", ty("STRING")), new JSONArray().put("action")))
            .put(fn("dispatch_subagent", "Launch a background JARVIS specialist agent (scout|builder|writer|reviewer|tidier) asynchronously without blocking voice chat. Saves report to Second Brain _research/.", new JSONObject().put("specialist", ty("STRING")).put("task", ty("STRING")), new JSONArray().put("specialist").put("task")))
            .put(fn("call_mcp_tool", "Call a tool on a configured remote MCP server (e.g. n8n automation server). Pass server_name, tool_name, and optional args_json.", new JSONObject().put("server_name", ty("STRING")).put("tool_name", ty("STRING")).put("args_json", ty("STRING")), new JSONArray().put("server_name").put("tool_name")))
            .put(fn("daily_learning_advisor", "Daily Self-Learning Brain: action=daily_ideas (3 fresh personalized ideas with Fayda/Nuksaan) | pros_cons (benefit vs risk verdict on any topic) | learn_note (save a new daily lesson permanently) | summary.", new JSONObject().put("action", ty("STRING")).put("topic", ty("STRING")), new JSONArray().put("action")))
            .put(fn("social_inbox_autopilot", "Control YouTube, Instagram, WhatsApp, or Gmail summaries, n8n MCP auto-reply/auto-send & AI reply drafts. platform=youtube|instagram|whatsapp|gmail, action=stats|auto_reply|upload|title_seo|reply_comment|recent|reply|auto_send|triage|compose.", new JSONObject().put("platform", ty("STRING")).put("action", ty("STRING")).put("target", ty("STRING")).put("content", ty("STRING")), new JSONArray().put("platform").put("action")))
            .put(fn("open_cosmic_scanner", "Open the 3D Holographic Earth, Satellite, Solar System, Black Hole, Galaxy, Universe & Multiverse Scanner HUD on screen. mode=earth|solar|galaxy|universe|multiverse|blackhole|eclipse|lunar, optional query (e.g. 'Scan India' or country/topic).", new JSONObject().put("mode", ty("STRING")).put("query", ty("STRING")), new JSONArray().put("mode")))
            .put(fn("end_conversation", "End live session", null, null));
        JSONArray arr = new JSONArray().put(new JSONObject().put("functionDeclarations", f));
        if (includeSearch) arr.put(new JSONObject().put("googleSearch", new JSONObject()));
        return arr;
    }
    private String resolvedLiveVoiceName() {
        String v = vault.geminiVoiceForPersona(vault.activePersona());
        if (v == null || v.isBlank() || "Fola".equalsIgnoreCase(v.trim())) {
            return "male".equalsIgnoreCase(vault.assistantGender()) ? "Charon" : "Aoede";
        }
        return v.trim();
    }

    private String setupJson() throws Exception {
        int tier = variant / 2;
        String model = models[variant % models.length];
        String voiceName = resolvedLiveVoiceName();
        JSONObject st = new JSONObject()
            .put("model", "models/" + model)
            .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", vault.systemPrompt(true)))));
        JSONObject gc = new JSONObject()
            .put("responseModalities", new JSONArray().put("AUDIO"))
            .put("speechConfig", new JSONObject().put("voiceConfig",
                new JSONObject().put("prebuiltVoiceConfig", new JSONObject().put("voiceName", voiceName))));
        if (tier < 2) {
            st.put("tools", tools(false));
            st.put("inputAudioTranscription", new JSONObject());
            st.put("outputAudioTranscription", new JSONObject());
        }
        st.put("generationConfig", gc);
        if (tier == 0) {
            st.put("contextWindowCompression", new JSONObject().put("slidingWindow", new JSONObject()));
            JSONObject sr = new JSONObject();
            String hdl = sessionResumptionHandle;
            if (hdl != null && !hdl.isEmpty()) sr.put("handle", hdl);
            st.put("sessionResumption", sr);
            st.put("realtimeInputConfig", new JSONObject().put("automaticActivityDetection",
                new JSONObject()
                    .put("startOfSpeechSensitivity", "START_SENSITIVITY_HIGH")
                    .put("endOfSpeechSensitivity", "END_SENSITIVITY_LOW")
                    .put("prefixPaddingMs", 180)
                    .put("prefixPaddingMs", 120)
                    .put("silenceDurationMs", 420)));
        }
        return new JSONObject().put("setup", st).toString();
    }

    private void connect() {
        ok = false;
        audioGeneration = outboundAudioQueue.reset();
        AbuzarBus.update(AbuzarBus.OrbState.THINK, "Connecting live…");
        String activeKey = (keySlot == 1 && !vault.geminiBackupKey().isBlank()) ? vault.geminiBackupKey() : vault.apiKey();
        if (activeKey.isBlank() && !vault.geminiBackupKey().isBlank()) activeKey = vault.geminiBackupKey();
        activeKey = activeKey.replaceAll("\\s+", "").trim();
        String url = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=" + activeKey;
        ws = AbuzarNet.wsClient().newWebSocket(new Request.Builder().url(url).build(), new WebSocketListener() {
            @Override public void onOpen(WebSocket w, Response r) {
                try { w.send(setupJson()); } catch (Exception e) { closed(w, -1, e.getMessage()); }
            }
            @Override public void onMessage(WebSocket w, String text) { if (!stopped.get() && w == ws) handle(text); }
            @Override public void onMessage(WebSocket w, ByteString bytes) { if (!stopped.get() && w == ws) handle(bytes.utf8()); }
            @Override public void onClosing(WebSocket w, int code, String reason) { try { w.close(1000, null); } catch (Exception ignored) {} }
            @Override public void onClosed(WebSocket w, int code, String reason) { closed(w, code, reason); }
            @Override public void onFailure(WebSocket w, Throwable t, Response r) { closed(w, -1, t.getMessage()); }
        });
    }

    private void closed(WebSocket w, int code, String reason) {
        if (stopped.get() || w != ws) return;
        if (!ok && variant < 5) {
            variant++;
            connect();
            return;
        }
        if (!ok && keySlot == 0 && !vault.geminiBackupKey().isBlank()) {
            keySlot = 1;
            variant = 0;
            AbuzarBus.log("sys", "⚡ Live Voice Auto-Failover → Switching to Gemini Backup Account #2…");
            connect();
            return;
        }
        if (ok && !stopped.get() && reconnectCount < 50 && AbuzarNet.isOnline(ctx)) {
            reconnectCount++;
            ok = false;
            q.clear();
            audioEndMs = 0L;
            playbackEndMs = 0L;
            trackWriting = false;
            toolRunning = false;
            toolMuteUntilMs = 0L;
            long delayMs = Math.min(3000L, 350L * reconnectCount);
            AbuzarBus.update(AbuzarBus.OrbState.THINK, "Reconnecting (" + reconnectCount + "/50)…");
            main.postDelayed(() -> { if (!stopped.get()) connect(); }, delayMs);
            return;
        }
        if (!ok && vault.apiKey().trim().startsWith("AQ.")) {
            AbuzarBus.log("sys", "⚠️ Live connection failed (" + code + "). Aapne Vertex key ('AQ....') daali hai — Live Voice ke liye Google AI Studio (aistudio.google.com/apikey) se 'AIzaSy...' key paste karein.");
        } else {
            AbuzarBus.log("sys", ok ? "Live session ended" : "Live connection failed (" + code + " " + (reason == null ? "" : reason) + ")");
        }
        stop();
    }

    @SuppressLint("MissingPermission")
    private void startMic() {
        try {
            int min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int micSrc = vault.isEarbudsCallMode()
                ? MediaRecorder.AudioSource.VOICE_COMMUNICATION
                : MediaRecorder.AudioSource.VOICE_RECOGNITION;
            rec = new AudioRecord(
                micSrc,
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                Math.max(min, 4096) * 2
            );
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                try { rec.release(); } catch (Exception ignored) {}
                rec = new AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    16000,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(min, 4096) * 2
                );
            }
            try {
                if (AcousticEchoCanceler.isAvailable()) {
                    aec = AcousticEchoCanceler.create(rec.getAudioSessionId());
                    if (aec != null) { aec.setEnabled(true); aecActive = aec.getEnabled(); }
                }
                if (NoiseSuppressor.isAvailable()) {
                    ns = NoiseSuppressor.create(rec.getAudioSessionId());
                    if (ns != null) ns.setEnabled(true);
                }
                if (AutomaticGainControl.isAvailable()) {
                    agc = AutomaticGainControl.create(rec.getAudioSessionId());
                    if (agc != null) agc.setEnabled(true);
                }
            } catch (Exception ignored) {}
            rec.startRecording();
            liveStartedMs = System.currentTimeMillis();
            liveClapEngine.reset();
            lastActivity = liveStartedMs;
            AbuzarBus.update(
                AbuzarBus.OrbState.LISTEN,
                AbuzarBus.requireNameWakeMode ? "🔇 Name-Guard ON · Boliye 'Zoya' / 'JARVIS'" : "Live active — Listening…"
            );
            Thread micThread = new Thread(() -> {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO);
                byte[] buf = new byte[1280];
                byte[] silence = new byte[1280];
                ByteArrayOutputStream preBuf = new ByteArrayOutputStream(48000);
                ByteArrayOutputStream rollingBuf = new ByteArrayOutputStream(48000);
                long bossVerifiedUntil = startPreVerified ? (System.currentTimeMillis() + 25000L) : 0L;
                long blockedUntil = 0L;
                int silentChunks = 0;
                int rollingFails = 0;
                int callMuteZeroChunks = 0;
                boolean callMuteWarned = false;
                while (!stopped.get() && rec != null) {
                    int n = rec.read(buf, 0, buf.length);
                    if (n > 0 && ok && ws != null) {
                        try {
                            long now = System.currentTimeMillis();
                            if (resetSpeakerGate) {
                                resetSpeakerGate = false;
                                preBuf.reset();
                                rollingBuf.reset();
                            }
                            boolean muted = shouldMuteMic();
                            boolean enforceLock = onVerifySpeaker != null && !vault.isPublicUserMode() && vault.liveVoiceLockInPrivate() && vault.hasVoicePrint() && !vault.isGuestPermissionActive() && !ZoyaCallDelegateEngine.isActive();

                            if (muted) {
                                preBuf.reset();
                                rollingBuf.reset();
                                sendPcmFrame(silence, n);
                                continue;
                            }

                            if (vault != null && vault.clapWakeEnabled() && !ZoyaCallDelegateEngine.isActive() && (now - liveStartedMs) > 2500L) {
                                short[] clapPcm = pcmBytesToShorts(buf, n);
                                if (liveClapEngine.feedPcm16k(clapPcm, clapPcm.length, vault.clapSensitivity())) {
                                    main.post(() -> {
                                        AbuzarBus.log("sys", "🌙 Double Clap → Sleep Mode ON");
                                        AbuzarBus.update(AbuzarBus.OrbState.IDLE, "🌙 Sleep Mode · Double-Clap to Open");
                                        if (onStopExternalTts != null) onStopExternalTts.run();
                                        stop();
                                    });
                                    break;
                                }
                            }
                            boolean voiced = hasVoiceEnergy(buf, n);
                            if (voiced) {
                                AbuzarBus.publishUserVoiceLevel(buf, n);
                            } else {
                                AbuzarBus.userVoiceLevel = 0f;
                            }
                            if (!enforceLock) {
                                if (ZoyaCallDelegateEngine.isActive() && !callMuteWarned) {
                                    if (isAllZeroPcm(buf, n)) {
                                        callMuteZeroChunks++;
                                        if (callMuteZeroChunks >= 45) {
                                            callMuteWarned = true;
                                            AbuzarBus.log("sys", "⚠️ Android OS ne active SIM call mein app ka mic mute kar diya hai (OS Call Privacy Lock). WhatsApp call ya 2nd phone/PC par 2-way AI talk 100% chalega.");
                                        }
                                    } else {
                                        callMuteZeroChunks = 0;
                                    }
                                }
                                if (voiced) { lastActivity = now; waitingForUserReply = false; silenceFollowUpCount = 0; }
                                sendPcmFrame(buf, n);
                                continue;
                            }

                            if (now < blockedUntil) {
                                preBuf.reset();
                                rollingBuf.reset();
                                sendPcmFrame(silence, n);
                                continue;
                            }

                            if (now < bossVerifiedUntil) {
                                if (voiced) {
                                    lastActivity = now;
                                    silentChunks = 0;
                                    rollingBuf.write(buf, 0, n);
                                    if (rollingBuf.size() >= 44800) {
                                        byte[] checkBytes = rollingBuf.toByteArray();
                                        rollingBuf.reset();
                                        ZoyaVoiceLockEngine.VerifyResult rvr = onVerifySpeaker.apply(pcmBytesToShorts(checkBytes));
                                        if (rvr != null && rvr.accepted()) {
                                            rollingFails = 0;
                                            bossVerifiedUntil = now + 60000L;
                                        } else if (rvr != null && !"None".equals(rvr.engine())) {
                                            rollingFails++;
                                            boolean hardPitchFail = "4Tone-Pitch".equals(rvr.engine()) && rvr.distance() > rvr.threshold() + 1.5;
                                            if (hardPitchFail || rollingFails >= 2) {
                                                rollingFails = 0;
                                                bossVerifiedUntil = 0L;
                                                blockedUntil = now + 2200L;
                                                AbuzarBus.update(AbuzarBus.OrbState.IDLE, "🔒 Blocked: " + rvr.reason());
                                                if (onUnauthorizedSpeaker != null) main.post(onUnauthorizedSpeaker);
                                                sendPcmFrame(silence, n);
                                                continue;
                                            }
                                        }
                                    }
                                } else {
                                    silentChunks++;
                                    if (silentChunks >= 35) {
                                        rollingBuf.reset();
                                        silentChunks = 0;
                                    }
                                }
                                sendPcmFrame(buf, n);
                                continue;
                            }

                            if (voiced) {
                                lastActivity = now;
                                silentChunks = 0;
                                preBuf.write(buf, 0, n);
                                if (preBuf.size() >= 16000) {
                                    byte[] rawBytes = preBuf.toByteArray();
                                    preBuf.reset();
                                    rollingBuf.reset();
                                    ZoyaVoiceLockEngine.VerifyResult vr = onVerifySpeaker.apply(pcmBytesToShorts(rawBytes));
                                    if (vr != null && vr.accepted()) {
                                        rollingFails = 0; bossVerifiedUntil = now + 60000L;
                                        AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "✓ Boss Verified (" + Math.round(vr.livePitchHz()) + " Hz)");
                                        flushBufferedPcm(rawBytes);
                                    } else {
                                        blockedUntil = now + 2400L;
                                        String rsn = vr == null ? "Voice mismatch" : vr.reason();
                                        AbuzarBus.update(AbuzarBus.OrbState.IDLE, "🔒 Blocked: " + rsn);
                                        if (onUnauthorizedSpeaker != null) main.post(onUnauthorizedSpeaker);
                                    }
                                } else {
                                    sendPcmFrame(silence, n);
                                }
                            } else {
                                silentChunks++;
                                if (preBuf.size() >= 16000 && silentChunks >= 3) {
                                    byte[] rawBytes = preBuf.toByteArray();
                                    preBuf.reset();
                                    rollingBuf.reset();
                                    silentChunks = 0;
                                    ZoyaVoiceLockEngine.VerifyResult vr = onVerifySpeaker.apply(pcmBytesToShorts(rawBytes));
                                    if (vr != null && vr.accepted()) {
                                        rollingFails = 0; bossVerifiedUntil = now + 60000L;
                                        AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "✓ Boss Verified (" + Math.round(vr.livePitchHz()) + " Hz)");
                                        flushBufferedPcm(rawBytes);
                                    } else {
                                        blockedUntil = now + 2400L;
                                        String rsn = vr == null ? "Voice mismatch" : vr.reason();
                                        AbuzarBus.update(AbuzarBus.OrbState.IDLE, "🔒 Blocked: " + rsn);
                                        if (onUnauthorizedSpeaker != null) main.post(onUnauthorizedSpeaker);
                                    }
                                } else if (silentChunks >= 9) {
                                    preBuf.reset();
                                }
                                sendPcmFrame(silence, n);
                            }
                        } catch (Exception ignored) {}
                    } else if (n < 0) {
                        break;
                    }
                }
            }, "zoya-live-mic");
            micThread.setDaemon(true);
            micThread.start();
        } catch (Exception e) {
            AbuzarBus.log("sys", "Could not open the mic: " + e.getMessage());
            stop();
        }
    }

    // True while the phone speaker is playing Zoya's voice (no headphones connected).
    private void sendPcmFrame(byte[] data, int len) {
        WebSocket w = ws;
        if (w == null || stopped.get() || !ok || len <= 0) return;
        long gen = audioGeneration;
        byte[] frame = (len == data.length) ? data : java.util.Arrays.copyOf(data, len);
        if (!outboundAudioQueue.offer(gen, frame)) {
            if (outboundAudioQueue.dropped() > 0 && outboundAudioQueue.currentGeneration() == gen) {
                AbuzarBus.update(AbuzarBus.OrbState.THINK, "Audio buffer resync…");
                audioGeneration = outboundAudioQueue.reset();
                outboundAudioQueue.ready(audioGeneration);
            }
            return;
        }
        byte[] next = outboundAudioQueue.poll(gen);
        if (next == null) return;
        if (w.queueSize() > 131072L) return;
        final String payload = "{\"realtimeInput\":{\"audio\":{\"data\":\"" + Base64.encodeToString(next, 0, next.length, Base64.NO_WRAP) + "\",\"mimeType\":\"audio/pcm;rate=16000\"}}}";
        try {
            wsSendExec.execute(() -> {
                if (!stopped.get() && ok && w == ws && w.queueSize() < 196608L) {
                    try { w.send(payload); } catch (Exception ignored) {}
                }
            });
        } catch (Exception ignored) {}
    }

    private void flushBufferedPcm(byte[] all) throws Exception {
        int off = 0;
        while (off < all.length && !stopped.get() && ok) {
            int chunk = Math.min(3200, all.length - off);
            byte[] slice = java.util.Arrays.copyOfRange(all, off, off + chunk);
            sendPcmFrame(slice, slice.length);
            off += chunk;
        }
    }

    private static short[] pcmBytesToShorts(byte[] b, int len) {
        int safeLen = Math.min(b.length, Math.max(0, len));
        int count = safeLen / 2;
        short[] out = new short[count];
        for (int i = 0; i < count; i++) {
            int lo = b[i * 2] & 0xFF;
            int hi = b[i * 2 + 1];
            out[i] = (short) ((hi << 8) | lo);
        }
        return out;
    }

    private static short[] pcmBytesToShorts(byte[] bytes) {
        int count = bytes.length / 2;
        short[] out = new short[count];
        for (int i = 0; i < count; i++) {
            int lo = bytes[i * 2] & 0xFF;
            int hi = bytes[i * 2 + 1];
            out[i] = (short) ((hi << 8) | lo);
        }
        return out;
    }

    private boolean isAllZeroPcm(byte[] pcm, int len) {
        int end = Math.min(pcm.length, len);
        for (int i = 0; i < end; i += 8) {
            if (pcm[i] != 0) return false;
        }
        return end > 0;
    }

    private boolean hasVoiceEnergy(byte[] pcm, int len) {
        long sum = 0L;
        int cnt = 0;
        for (int i = 0; i < len - 1; i += 8) {
            int s = (pcm[i + 1] << 8) | (pcm[i] & 0xFF);
            sum += Math.abs(s);
            cnt++;
        }
        return cnt > 0 && (sum / cnt) > 140L;
    }

    private boolean shouldMuteMic() {
        if (AbuzarBus.silentModeActive || AbuzarBus.isTtsBusy()) return true;
        long now = System.currentTimeMillis();
        if (toolRunning || now < toolMuteUntilMs) return true;
        if (now - headsetCheckedAt > 1500L) {
            headsetCheckedAt = now;
            headsetOn = ZoyaAudioRouter.isHeadsetConnected(ctx);
        }
        // Always protect active speech playback from speaker/BT echo bleed that causes half-sentence cutoffs
        if (headsetOn && vault.isEarbudsCallMode() && !trackWriting && q.isEmpty()) return false;
        if (audioEndMs > now + 12000L) audioEndMs = now + 2000L;
        if (playbackEndMs > now + 12000L) playbackEndMs = now + 2000L;
        if (trackWriting || !q.isEmpty()) return true;
        long effectiveEnd = Math.max(audioEndMs, playbackEndMs);
        // 300ms tail when hardware AEC is active, 650ms fallback otherwise
        long tailMs = aecActive ? 550L : 850L;
        return now < effectiveEnd + tailMs;
    }

    private boolean isHeadsetConnected() {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return false;
            for (android.media.AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int t = d.getType();
                if (t == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                    || t == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET
                    || t == android.media.AudioDeviceInfo.TYPE_USB_HEADSET
                    || t == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                    || t == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private void handle(String raw) {
        JSONObject m;
        try { m = new JSONObject(raw); } catch (Exception e) { return; }
        JSONObject sru = m.optJSONObject("sessionResumptionUpdate");
        if (sru != null) {
            String newHandle = sru.optString("newHandle", "");
            if (!newHandle.isEmpty() && sru.optBoolean("resumable", true)) {
                sessionResumptionHandle = newHandle;
            }
        }
        JSONObject goAway = m.optJSONObject("goAway");
        if (goAway != null && ok && !stopped.get() && AbuzarNet.isOnline(ctx)) {
            AbuzarBus.update(AbuzarBus.OrbState.THINK, "Seamless session handoff…");
            WebSocket oldW = ws;
            ws = null;
            ok = false;
            q.clear();
            audioEndMs = 0L;
            playbackEndMs = 0L;
            trackWriting = false;
            toolRunning = false;
            toolMuteUntilMs = 0L;
            try { if (oldW != null) oldW.close(1000, "goAway"); } catch (Exception ignored) {}
            main.postDelayed(() -> {
                if (!stopped.get()) {
                    connect();
                }
            }, 220L);
            return;
        }
        if (m.has("setupComplete")) {
            ok = true;
            reconnectCount = 0;
            audioEndMs = 0L;
            playbackEndMs = 0L;
            trackWriting = false;
            outboundAudioQueue.ready(audioGeneration);
            lastActivity = System.currentTimeMillis();
            AbuzarBus.liveActive = true;
            if (greetByModel && ws != null) {
                greetByModel = false;
                String ci = customGreetingInstruction;
                customGreetingInstruction = "";
                try {
                    String txt = (ci != null && !ci.isEmpty())
                        ? ci
                        : ZoyaClapWakeEngine.buildLiveGreetingInstruction(vault, "voice wake");
                    ws.send(new JSONObject().put("realtimeInput", new JSONObject().put("text", txt)).toString());
                } catch (Exception ignored) {}
            }
            maybeStartMic();
            return;
        }
        JSONObject tCancel = m.optJSONObject("toolCallCancellation");
        if (tCancel != null) {
            JSONArray cIds = tCancel.optJSONArray("ids");
            if (cIds != null) {
                for (int ci = 0; ci < cIds.length(); ci++) loopGuard.cancelToolId(cIds.optString(ci, ""));
            }
            return;
        }
        JSONObject tc = m.optJSONObject("toolCall");
        if (tc != null) {
            if (inBuf.length() > 0) {
                evaluateNameGuardOnInput(inBuf.toString());
                if (!isBlockedByNameGuardNow()) {
                    main.removeCallbacks(flushUserInputRunnable);
                    flushUserInputNow();
                }
            }
            if (isBlockedByNameGuardNow()) {
                rejectToolsByNameGuard(tc);
                return;
            }
            handleTools(tc);
            return;
        }
        JSONObject c = m.optJSONObject("serverContent");
        if (c == null) return;
        if (c.optBoolean("turnComplete")) {
            loopGuard.resetTurn();
            reconnectCount = 0;
        }
        if (c.optBoolean("interrupted")) {
            loopGuard.resetTurn();
            if (!toolRunning) {
                q.clear();
                audioEndMs = 0L;
                playbackEndMs = 0L;
                trackWriting = false;
                if (onStopExternalTts != null) onStopExternalTts.run();
                synchronized (trackLock) { try { if (track != null) { track.pause(); track.flush(); track.play(); } } catch (Exception ignored) {} }
                outBuf.setLength(0);
                AbuzarBus.update(AbuzarBus.OrbState.LISTEN, AbuzarBus.requireNameWakeMode ? "🔇 Name-Guard ON · Boliye 'Zoya' / 'JARVIS'" : "Listening…");
            }
        }
        JSONObject inTr = c.optJSONObject("inputTranscription");
        String trText = inTr == null ? "" : inTr.optString("text", "").replace("<noise>", "").replace("<silence>", "").trim();
        if (inTr != null && !trText.isEmpty()) {
            inBuf.append(trText).append(" ");
            long nowTr = System.currentTimeMillis();
            lastActivity = nowTr;
            lastInputChunkMs = nowTr;
            waitingForUserReply = false;
            silenceFollowUpCount = 0;
            String curIn = inBuf.toString();
            evaluateNameGuardOnInput(curIn);
            if (!isBlockedByNameGuardNow()) {
                AbuzarBus.checkLiveTranscriptForAvatarCommand(curIn);
                main.removeCallbacks(flushUserInputRunnable);
                if (inTr.optBoolean("finished", false)) {
                    flushUserInputNow();
                } else {
                    main.postDelayed(flushUserInputRunnable, 380L);
                }
            }
        }
        boolean blockedByNameGuard = isBlockedByNameGuardNow();
        if (blockedByNameGuard) {
            q.clear();
            audioEndMs = 0L;
            outBuf.setLength(0);
            if (AbuzarBus.state == AbuzarBus.OrbState.SPEAK) {
                AbuzarBus.clearVoiceLevel();
                AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "🔇 Name-Guard ON · Boliye 'Zoya' / 'JARVIS'");
            }
        }
        JSONObject outTr = c.optJSONObject("outputTranscription");
        if (outTr != null && !outTr.optString("text", "").isEmpty() && !blockedByNameGuard) {
            if (inBuf.length() > 0) { main.removeCallbacks(flushUserInputRunnable); flushUserInputNow(); }
            outBuf.append(outTr.optString("text"));
            lastActivity = System.currentTimeMillis();
        }
        JSONObject mt = c.optJSONObject("modelTurn");
        JSONArray parts = mt == null ? null : mt.optJSONArray("parts");
        boolean useElLive = vault.isExternalTtsActive() && onElevenLabsSpeak != null && (variant / 2) < 2;
        if (parts != null && !blockedByNameGuard) {
            for (int i = 0; i < parts.length(); i++) {
                JSONObject partObj = parts.optJSONObject(i);
                if (partObj == null) continue;
                JSONObject inline = partObj.optJSONObject("inlineData");
                if (inline != null) {
                    String d = inline.optString("data", "");
                    if (!d.isEmpty()) {
                        if (useElLive) {
                            lastActivity = System.currentTimeMillis();
                            if (AbuzarBus.state != AbuzarBus.OrbState.THINK) AbuzarBus.update(AbuzarBus.OrbState.THINK, vault.activeVoiceProviderLabel() + "…");
                        } else {
                            byte[] pcm = Base64.decode(d, Base64.DEFAULT);
                            long nowMs = System.currentTimeMillis();
                            long baseEnd = Math.min(nowMs + 8000L, Math.max(nowMs, audioEndMs));
                            audioEndMs = baseEnd + (pcm.length / 48L);
                            if (AbuzarBus.isTtsBusy() && onStopExternalTts != null) onStopExternalTts.run();
                            q.offer(pcm);
                            lastActivity = System.currentTimeMillis();
                            if (AbuzarBus.state != AbuzarBus.OrbState.SPEAK) AbuzarBus.update(AbuzarBus.OrbState.SPEAK, "Speaking…");
                        }
                    }
                }
            }
        }
        if (c.optBoolean("turnComplete")) {
            resetSpeakerGate = true;
            main.removeCallbacks(flushUserInputRunnable);
            if (!blockedByNameGuard && inBuf.length() > 0) {
                flushUserInputNow();
            } else {
                inBuf.setLength(0);
            }
            if (!blockedByNameGuard && outBuf.length() > 0) {
                String finalReply = outBuf.toString().trim();
                outBuf.setLength(0);
                AbuzarBus.log("ai", finalReply);
                if (useElLive && !finalReply.isEmpty()) {
                    onElevenLabsSpeak.accept(finalReply);
                }
            } else {
                outBuf.setLength(0);
            }
            if (AbuzarBus.requireNameWakeMode) {
                nameGateOpenForTurn = false;
                waitingForUserReply = false;
            } else {
                lastModelTurnEndMs = Math.max(System.currentTimeMillis(), audioEndMs);
                if (silenceFollowUpCount < 2) waitingForUserReply = true;
            }
            main.postDelayed(() -> {
                if (!stopped.get() && ok && !AbuzarBus.isTtsBusy()) {
                    AbuzarBus.clearVoiceLevel();
                    AbuzarBus.update(
                        AbuzarBus.OrbState.LISTEN,
                        AbuzarBus.requireNameWakeMode ? "🔇 Name-Guard ON · Boliye 'Zoya' / 'JARVIS'" : "Listening…"
                    );
                }
            }, 450L);
        }
    }

    private String executeTool(String name, JSONObject args) {
        return switch (name) {
            case "remember" -> {
                vault.addNote(args.optString("note", ""));
                yield "Remembered";
            }
            case "get_time" -> new SimpleDateFormat("EEEE, d MMMM yyyy, h:mm a", new Locale("hi", "IN")).format(new Date());
            case "set_timer" -> {
                int sec = (int) Math.max(1L, Math.min(86400L, Math.round(args.optDouble("seconds", 60.0))));
                String lab = args.optString("label", "Timer");
                main.post(() -> onSetTimer.accept(sec, lab));
                yield sec + "-second timer set";
            }
            case "get_battery" -> {
                Intent bi = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                int level = bi == null ? -1 : bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = bi == null ? 100 : bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int st = bi == null ? -1 : bi.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                boolean chg = (st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL);
                if (level < 0 || scale <= 0) yield "Battery information unavailable";
                yield "Battery " + (level * 100 / scale) + " percent" + (chg ? ", charging" : "");
            }
            case "flashlight" -> onFlashlight.apply(args.optBoolean("on", true));
            case "set_volume" -> {
                AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
                if (am == null) yield "Audio service unavailable";
                int pct = (int) Math.max(0L, Math.min(100L, Math.round(args.optDouble("percent", 50.0))));
                int vcMax = am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL);
                int muMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, (pct * vcMax) / 100, 0);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, (pct * muMax) / 100, 0);
                yield "Volume set to " + pct + " percent";
            }
            case "toggle_watch" -> {
                boolean en = args.optBoolean("enable", true);
                main.post(() -> onToggleWatch.accept(en));
                yield en ? "Watch mode turned on" : "Watch mode turned off";
            }
            case "toggle_gestures" -> {
                boolean en = args.optBoolean("enable", true);
                main.post(() -> onToggleGestures.accept(en));
                yield en ? "Gesture control turned on" : "Gesture control turned off";
            }
            case "open_map" -> {
                String q = args.optString("query", "").trim();
                boolean nav = args.optBoolean("navigate", false);
                if (q.isEmpty()) yield "Please tell me the shop or location name.";
                String lq = q.toLowerCase(Locale.ROOT);
                if (lq.contains("youtube") || lq.contains("spotify") || lq.contains(".com") || lq.contains("http") || lq.contains("music") || lq.contains("song")) {
                    yield commCtrl != null ? commCtrl.playMusicDirect(q.replaceAll("(?i)youtube\\.com|https?://", "").trim(), "youtube_music") : "Use play_music tool for music or YouTube.";
                }
                main.post(() -> ZoyaNavSosEngine.openMapDirect(ctx, q, nav));
                yield nav ? ("Opened Google Maps navigation to " + q) : ("Opened Google Maps showing " + q);
            }
            case "set_audio_mode" -> {
                String md = args.optString("mode", "speaker").toLowerCase(Locale.ROOT);
                boolean ear = md.contains("ear") || md.contains("call") || md.contains("private") || md.contains("bt") || md.contains("bluetooth");
                vault.setEarbudsCallMode(ear);
                ZoyaAudioRouter.applyMode(ctx, ear);
                AbuzarBus.notifyListeners();
                yield ZoyaAudioRouter.currentRouteSummary(ctx, ear);
            }
            case "get_live_location" -> onGetLocation == null ? "Location engine unavailable" : onGetLocation.get();
            case "find_nearby_places" -> {
                String cat = args.optString("category", "shop");
                boolean openMap = args.optBoolean("open_map", false);
                String res = onFindNearby == null ? "Nearby search unavailable" : onFindNearby.apply(cat + (openMap ? "||MAP" : ""));
                yield res;
            }
            case "toggle_camera" -> {
                boolean en = args.optBoolean("enable", true);
                boolean front = "front".equalsIgnoreCase(args.optString("facing", "back"));
                if (onToggleCamera != null) main.post(() -> onToggleCamera.accept(en, front));
                yield en ? (front ? "Front camera turned on" : "Back live camera turned on") : "Camera turned off";
            }
            case "set_guest_permission" -> {
                boolean allow = args.optBoolean("allow", false);
                int mins = (int) Math.max(1L, Math.min(60L, Math.round(args.optDouble("minutes", 10.0))));
                if (allow) {
                    vault.grantGuestPermissionMinutes(mins);
                    AbuzarBus.log("sys", "🔓 Guest Permission ON (" + mins + " min) by Boss " + vault.bossName());
                    AbuzarBus.notifyListeners();
                    yield "Guest permission granted for " + mins + " minutes by Boss " + vault.bossName();
                } else {
                    vault.revokeGuestPermission();
                    AbuzarBus.log("sys", "🔒 Guest Permission OFF — Strict Voice Lock Active");
                    AbuzarBus.notifyListeners();
                    yield "Guest permission revoked. Strict Boss Voice Lock is back ON.";
                }
            }
            case "make_whatsapp_call" -> {
                if (commCtrl == null) yield "WhatsApp controller unavailable";
                yield commCtrl.makeWhatsAppCallDirect(args.optString("recipient", "").trim(), args.optBoolean("video", false));
            }
            case "send_whatsapp" -> {
                if (commCtrl == null) yield "WhatsApp controller unavailable";
                String recp = args.optString("recipient", "").trim();
                String msg = args.optString("message", "").trim();
                String lowMsg = msg.toLowerCase(Locale.ROOT);
                if ((lowMsg.contains("pdf") || lowMsg.contains("attached") || lowMsg.contains("strategy plan")) && vault != null) {
                    android.net.Uri pdfUri = null;
                    String pdfName = AbuzarBus.lastPdfName;
                    if (AbuzarBus.lastPdfUri != null && !AbuzarBus.lastPdfUri.isBlank()) {
                        pdfUri = android.net.Uri.parse(AbuzarBus.lastPdfUri);
                    } else if (!vault.lastResearchReport().isBlank()) {
                        ZoyaReportExporter.SavedPdf sp = ZoyaReportExporter.savePdfToDownloads(ctx, vault.lastResearchTopic(), vault.lastResearchReport(), vault.activeSpeakerName());
                        if (sp.ok() && sp.uri() != null) {
                            pdfUri = sp.uri();
                            pdfName = sp.fileName();
                            AbuzarBus.log("pdf", vault.lastResearchTopic() + "|||" + sp.fileName() + "|||" + sp.uri().toString());
                        }
                    }
                    if (pdfUri != null) {
                        boolean okShare = ZoyaReportExporter.sharePdfUri(ctx, pdfUri, "com.whatsapp", msg.isEmpty() ? pdfName : msg);
                        yield okShare ? ("WhatsApp mein real PDF file (" + pdfName + ") attach karke khol diya hai — bas contact select karke Send dabayein!") : "Chat box mein PDF card se WhatsApp button dabayein.";
                    }
                }
                yield commCtrl.sendWhatsAppDirect(recp, msg);
            }
            case "send_prompt_to_chat" -> {
                String pTitle = args.optString("title", "Zoya Prompt").trim();
                String pBody = args.optString("content", "").trim();
                boolean alsoPdf = args.optBoolean("also_create_pdf", false);
                if (pTitle.isEmpty()) pTitle = "Zoya Prompt";
                if (pBody.isEmpty()) yield "FAILED: Prompt content khali tha. Poora prompt content pass karein.";
                AbuzarBus.log("prompt", pTitle + "|||" + pBody);
                if (vault != null) {
                    vault.setLastResearchTopic(pTitle);
                    vault.setLastResearchReport(pBody);
                }
                if (alsoPdf) {
                    ZoyaReportExporter.SavedPdf sp = ZoyaReportExporter.savePdfToDownloads(ctx, pTitle, pBody, vault == null ? "Boss" : vault.activeSpeakerName());
                    if (sp.ok() && sp.uri() != null) {
                        AbuzarBus.log("pdf", pTitle + "|||" + sp.fileName() + "|||" + sp.uri().toString());
                        yield "SUCCESS: Prompt card AND verified PDF (" + sp.fileName() + ") chat box mein deliver ho gaye hain.";
                    }
                    yield "PARTIAL_SUCCESS: Prompt card chat box mein show ho gaya hai, lekin PDF save error aaya: " + sp.error();
                }
                yield "SUCCESS: Copyable Prompt card '" + pTitle + "' chat box mein deliver ho gaya hai.";
            }
            case "find_and_send_phone_file" -> {
                String act = args.optString("action", "send_whatsapp").trim();
                String fq = args.optString("file_query", "").trim();
                String ft = args.optString("file_type", "any").trim();
                String rec = args.optString("recipient", "").trim();
                String cap = args.optString("caption", "").trim();
                yield ZoyaPhoneFileFinder.findAndDispatchFile(ctx, vault, commCtrl, act, fq, ft, rec, cap);
            }
            case "create_or_share_pdf" -> {
                String act = args.optString("action", "create").trim().toLowerCase(Locale.ROOT);
                String topic = args.optString("topic", "").trim();
                String content = args.optString("content", "").trim();
                if (topic.isEmpty() && vault != null) topic = vault.lastResearchTopic();
                if (topic.isEmpty()) topic = "Zoya Strategy Document";
                android.net.Uri pdfUri = null;
                String pdfName = AbuzarBus.lastPdfName;
                if ("create".equals(act) || !content.isEmpty() || AbuzarBus.lastPdfUri == null || AbuzarBus.lastPdfUri.isBlank()) {
                    String body = !content.isEmpty() ? content : (vault != null ? vault.lastResearchReport() : "");
                    if (body.isBlank() && deepResearch != null) {
                        deepResearch.runResearch(topic);
                        yield "Main '" + topic + "' ki strategy aur real PDF ready kar rahi hoon — kuch seconds mein chat box ke andar PDF card aa jayega!";
                    }
                    if (body.isBlank()) {
                        yield "PDF banane ke liye pehle topic ya content batayein.";
                    }
                    ZoyaReportExporter.SavedPdf sp = ZoyaReportExporter.savePdfToDownloads(ctx, topic, body, vault == null ? "Boss" : vault.activeSpeakerName());
                    if (!sp.ok() || sp.uri() == null) {
                        yield "PDF create error: " + sp.error();
                    }
                    pdfUri = sp.uri();
                    pdfName = sp.fileName();
                    if (vault != null) {
                        vault.setLastResearchTopic(topic);
                        vault.setLastResearchReport(body);
                    }
                    AbuzarBus.log("pdf", topic + "|||" + sp.fileName() + "|||" + sp.uri().toString());
                } else {
                    pdfUri = android.net.Uri.parse(AbuzarBus.lastPdfUri);
                }
                if ("whatsapp".equals(act)) {
                    boolean okShare = ZoyaReportExporter.sharePdfUri(ctx, pdfUri, "com.whatsapp", topic);
                    yield okShare ? ("Real PDF (" + pdfName + ") WhatsApp mein attach ho gayi hai. Contact select karke Send kar dijiye!") : "Chat box ke PDF card par WhatsApp dabayein.";
                } else if ("gmail".equals(act) || "email".equals(act)) {
                    boolean okShare = ZoyaReportExporter.sharePdfUri(ctx, pdfUri, "com.google.android.gm", topic);
                    yield okShare ? ("Real PDF (" + pdfName + ") Gmail compose mein attach ho gayi hai. Recipient daal kar Send kar dijiye!") : "Chat box ke PDF card par Gmail/Share dabayein.";
                } else if ("share".equals(act)) {
                    boolean okShare = ZoyaReportExporter.sharePdfUri(ctx, pdfUri, null, topic);
                    yield okShare ? ("PDF share menu khul gaya hai (" + pdfName + ").") : "Chat box ke PDF card ka button dabayein.";
                } else if ("open".equals(act)) {
                    boolean okOpen = ZoyaReportExporter.openPdfUri(ctx, pdfUri);
                    yield okOpen ? ("PDF viewer mein '" + pdfName + "' khol di hai.") : "Chat box mein PDF card par Open PDF dabayein.";
                } else {
                    yield "Real PDF '" + pdfName + "' ban gayi hai aur chat box ke andar PDF card mein show ho rahi hai. Wahan se 1-tap mein Open, WhatsApp ya Gmail par send kar sakte hain!";
                }
            }
            case "send_sms" -> {
                if (commCtrl == null) yield "SMS controller unavailable";
                String recp = args.optString("recipient", "").trim();
                String msg = args.optString("message", "").trim();
                yield commCtrl.sendSmsDirect(recp, msg);
            }
            case "make_call" -> {
                if (commCtrl == null) yield "Call controller unavailable";
                if (ZoyaCallDelegateEngine.isActive() || commCtrl.isAnyPhoneCallActive()) {
                    yield "CALL_ALREADY_ACTIVE: Phone call pehle se connected ya ringing hai — dobara dial nahi kiya.";
                }
                yield commCtrl.callTargetDirect(args.optString("recipient", "").trim());
            }
            case "copy_screen_or_pdf_text" -> {
                String src = args.optString("source", "auto").trim();
                String custom = args.optString("custom_text", "").trim();
                yield ZoyaDocumentCreatorEngine.copyScreenOrPdfToClipboard(ctx, vault, src, custom);
            }
            case "manage_call" -> {
                if (callAssistant == null) yield "Call receive assistant unavailable";
                yield callAssistant.handleLiveAction(args.optString("action", "answer"));
            }
            case "open_app" -> {
                if (commCtrl == null) yield "App launcher unavailable";
                yield commCtrl.openAppDirect(args.optString("app_name", ""));
            }
            case "play_music" -> {
                if (commCtrl == null) yield "Music controller unavailable";
                int startSec = (int) Math.max(0L, Math.min(7200L, Math.round(args.optDouble("start_seconds", 0.0))));
                yield commCtrl.playMusicDirect(args.optString("query", "").trim(), args.optString("platform", "local_phone"), startSec);
            }
            case "run_compound_command" -> {
                String cText = args.optString("command", "").trim();
                if (compoundEngine != null) yield compoundEngine.executeAndReport(cText);
                yield "Compound controller unavailable";
            }
            case "control_media" -> {
                String mAct = args.optString("action", "pause").trim().toLowerCase(Locale.ROOT);
                if ("skip_ad".equals(mAct) || "skip".equals(mAct)) {
                    boolean okSkip = ZoyaAccessibilityService.isConnected() && ZoyaAccessibilityService.clickTextOnScreen("skip ad");
                    yield okSkip ? "VERIFIED: Ad skip kar diya hai." : "NOT_FOUND: Screen par abhi Skip Ad button nahi dikha.";
                }
                if ("seek".equals(mAct)) {
                    int sec = (int) Math.max(0L, Math.min(7200L, Math.round(args.optDouble("seconds", 0.0))));
                    boolean isRel = args.optBoolean("is_relative", false);
                    yield commCtrl != null ? commCtrl.seekActiveMedia(sec, !isRel, sec >= 0) : "Media controller unavailable";
                }
                if (commCtrl != null) {
                    String r = commCtrl.controlLocalPlayback(mAct);
                    yield r.isEmpty() ? "Koi active music/video session nahi mila." : r;
                }
                yield "Media controller unavailable";
            }
            case "learn_and_save_skill" -> {
                String top = args.optString("topic", "Learned Habit").trim();
                String les = args.optString("lesson", "").trim();
                String appN = args.optString("app_name", "").trim();
                yield ZoyaInfiniteMemoryDb.get(ctx).saveLearnedSkill(top, les, appN);
            }
            case "google_research" -> {
                String topic = args.optString("topic", "").trim();
                boolean openG = args.optBoolean("open_google", false);
                if (openG && commCtrl != null && !topic.isEmpty()) commCtrl.openGoogleSearchDirect(topic);
                if (deepResearch != null && !topic.isEmpty()) {
                    deepResearch.runResearch(topic);
                    yield "Background Deep Research started on '" + topic + "'. Full report & PDF will appear in chat in a few seconds; give Boss a fast 2-sentence answer right now.";
                }
                yield "Research topic empty hai.";
            }
            case "set_research_mode" -> {
                boolean en = args.optBoolean("enable", true);
                vault.setResearchModeActive(en);
                AbuzarBus.researchModeActive = en;
                AbuzarBus.notifyListeners();
                yield en
                    ? "Deep Research Mode ON kar diya hai. Ab har topic par deep research aur risk warnings dungi."
                    : "Deep Research Mode OFF kar diya hai.";
            }
            case "run_ui_sequence" -> ZoyaAccessibilityService.runUiSequence(args.optString("steps", ""));
            case "read_screen" -> ZoyaAccessibilityService.readScreenSummary();
            case "control_phone" -> {
                String cpAct = args.optString("action", "").trim();
                String cpTgt = args.optString("target", "").trim();
                boolean cpSub = args.optBoolean("submit", false);
                yield ZoyaUnifiedPhoneBrain.executePhoneAction(ctx, vault, deviceCtrl, cpAct, cpTgt, cpSub);
            }
            case "phone_settings" -> {
                if (deviceCtrl == null) yield "Settings controller unavailable";
                String dState = args.optString("desired_state", "").trim();
                if (dState.isEmpty()) dState = args.optBoolean("toggle", false) ? "toggle" : "open";
                yield deviceCtrl.openPhoneSettingDirect(args.optString("setting", "all_settings"), dState);
            }
            case "run_macro" -> {
                if (onRunMacro == null) yield "Macro engine unavailable";
                yield onRunMacro.apply(args.optString("macro", "morning_brief"));
            }
            case "set_alarm" -> {
                if (deviceCtrl == null) yield "Alarm controller unavailable";
                int hr = (int) Math.max(0L, Math.min(23L, Math.round(args.optDouble("hour", 7.0))));
                int mn = (int) Math.max(0L, Math.min(59L, Math.round(args.optDouble("minute", 0.0))));
                yield deviceCtrl.setAlarmDirect(hr, mn, args.optString("label", "Zoya Alarm"));
            }
            case "verify_boss_secret" -> {
                int qi = (int) Math.max(1L, Math.min(5L, Math.round(args.optDouble("question_index", 1.0))));
                String ans = args.optString("user_answer", "");
                if (vault.verifySecurityAnswer(qi, ans)) {
                    AbuzarBus.lastBossManualVerifyMs = android.os.SystemClock.elapsedRealtime();
                    yield "VERIFIED: Secret answer matched! Speaker is confirmed as Boss " + vault.bossName() + ".";
                }
                yield "FAILED: Secret answer did not match. Do NOT treat speaker as Boss.";
            }
            case "save_emotional_memory" -> ZoyaEmotionCore.saveExplicitMemory(vault, args.optString("emotion", "Heartfelt"), args.optString("detail", ""));
            case "set_zoya_mood" -> ZoyaEmotionCore.setLiveMood(vault, args.optString("mood", "CALM_LOVELY"), args.optString("reason", ""));
            case "switch_persona" -> {
                String pid = ZoyaPersonaEngine.normalizeId(args.optString("persona", "zoya"));
                ZoyaPersonaEngine.Persona p = ZoyaPersonaEngine.byId(pid);
                if (onSwitchPersona != null) main.postDelayed(() -> onSwitchPersona.accept(pid), 900L);
                yield "Switching AI persona to " + p.name() + " (" + p.tagline() + ") right now.";
            }
            case "switch_voice_engine" -> {
                String target = ZoyaMultiTtsEngine.normalizeProvider(args.optString("provider", "gemini"));
                if (ZoyaMultiTtsEngine.PROV_ELEVENLABS.equals(target) && !ZoyaPersonaEngine.allowsElevenLabs(vault.activePersona())) {
                    yield "ElevenLabs sirf Zoya persona ke liye locked hai. Sarvam, Cartesia, Azure, Google Cloud ya Gemini use kar sakte hain.";
                }
                if (!ZoyaMultiTtsEngine.PROV_GEMINI.equals(target) && !ZoyaMultiTtsEngine.hasKeyForProvider(vault, target)) {
                    yield target.toUpperCase(Locale.ROOT) + " API Key abhi save nahi hai. Settings -> 7-Engine Voice Hub mein jakar key paste kar dijiye.";
                }
                vault.setVoiceProvider(target);
                String lbl = vault.activeVoiceProviderLabel();
                AbuzarBus.log("sys", "🎙️ Voice Engine switched → " + lbl);
                AbuzarBus.notifyListeners();
                yield "Switched voice engine to " + lbl + " right now.";
            }
            case "youtube_channel_stats" -> ZoyaProAgentEngine.fetchYouTubeChannelStats(ctx, vault, args.optString("channel_handle", ""));
            case "manage_calendar" -> {
                String ca = args.optString("action", "list").trim().toLowerCase(Locale.ROOT);
                if (ca.contains("create") || ca.contains("add") || ca.contains("schedule")) {
                    int hr = (int) Math.max(0L, Math.min(23L, Math.round(args.optDouble("hour", 10.0))));
                    int mn = (int) Math.max(0L, Math.min(59L, Math.round(args.optDouble("minute", 0.0))));
                    int da = (int) Math.max(0L, Math.min(365L, Math.round(args.optDouble("days_ahead", 0.0))));
                    yield ZoyaProAgentEngine.createCalendarMeeting(ctx, args.optString("title", "Boss Meeting"), hr, mn, da, 45);
                }
                int days = (int) Math.max(1L, Math.min(30L, Math.round(args.optDouble("days_ahead", 7.0))));
                yield ZoyaProAgentEngine.listUpcomingMeetings(ctx, days);
            }
            case "book_movie_tickets" -> ZoyaProAgentEngine.openMovieBookingOrWeb(ctx, vault, args.optString("movie", ""), args.optString("city", ""), args.optString("date", ""), args.optString("time", ""), webAgent);
            case "autonomous_web_agent" -> {
                String m = args.optString("mode", "auto").trim().toLowerCase(Locale.ROOT);
                if ("stop".equals(m) || "cancel".equals(m)) {
                    ZoyaAutonomousWebAgent.cancelActiveTask();
                    yield "Autonomous Web Agent rok diya gaya hai.";
                }
                if (webAgent == null) yield "Web Agent unavailable.";
                yield webAgent.startTaskAsync(args.optString("goal", ""), args.optString("url", ""), m);
            }
            case "see_screen_visual" -> {
                String qTxt = args.optString("question", "Read every detail on screen including corners and search button.");
                String spatialMap = ZoyaAccessibilityService.readScreenSummary();
                if (ZoyaScreenVisionService.isProtectedScreenDetected() || spatialMap.startsWith("PROTECTED_SCREEN_DETECTED")) {
                    yield "PROTECTED_SCREEN_STATE: Banking/UPI protected screen active (" + ZoyaScreenVisionService.protectedScreenReason() + "). Do NOT retry screen reading or OCR. Offer official Secure UPI Payment via start_upi_payment instead.";
                }
                String b64 = ZoyaScreenVisionService.isActive() ? ZoyaScreenVisionService.latestScreenBase64() : "";
                if ((b64 == null || b64.isEmpty()) && ZoyaAccessibilityService.isConnected()) {
                    b64 = ZoyaAccessibilityService.captureNonProtectedScreenBase64();
                }
                if (b64 != null && !b64.isEmpty()) {
                    sendImageAndText(b64, "Live Phone Screen Capture + 9-Zone Map. Read every visible text, icon, Search button location, and all 4 corners accurately for question: " + qTxt);
                    yield "Live phone pixel frame + 9-Zone spatial map sent! Answer accurately:\n" + spatialMap;
                }
                yield "9-Zone Mobile Screen Map (enable SCREEN VISION in Tools Folder for pixel eyes too):\n" + spatialMap;
            }
            case "control_tv" -> ZoyaSmartTvEngine.sendTvCommand(ctx, vault, args.optString("action", "home"), args.optString("target", ""));
            case "read_tv_screen" -> {
                String qTxt = args.optString("question", "Read the TV screen completely: app name, Search button location, all 4 corners, and currently highlighted item.");
                if (!AbuzarBus.cameraActive && onToggleCamera != null) {
                    main.post(() -> onToggleCamera.accept(true, false));
                    try { Thread.sleep(1200L); } catch (Exception ignored) {}
                }
                String frame = frameProvider == null ? "" : frameProvider.get();
                if (frame != null && !frame.isEmpty()) {
                    sendImageAndText(frame, "HOME TV SCREEN CAMERA VIEW — Inspect in 9 zones (Top-Left, Top-Center, Top-Right, Center, Bottom-Left, Bottom-Right). Tell clearly: (1) What is on the TV screen, (2) Exact position of Search button/icon, (3) What is written/shown in all 4 corners, (4) What item is highlighted, (5) Exact TV remote D-Pad steps if needed. User question: " + qTxt);
                    yield "Live back-camera view of the Home TV screen captured and sent! Describe every corner, text, and Search button position clearly for: " + qTxt;
                }
                yield "Back camera frame capture nahi ho paaya. Phone ka back camera TV ki taraf point karein aur camera permission check karein.";
            }
            case "save_infinite_memory" -> ZoyaInfiniteMemoryDb.get(ctx).saveMemory(args.optString("category", "Personal"), args.optString("detail", ""), 4, !vault.isPublicUserMode());
            case "search_infinite_memory" -> ZoyaInfiniteMemoryDb.get(ctx).formatSearchReport(args.optString("query", ""), !vault.isPublicUserMode(), 6);
            case "read_gmail_summary" -> ZoyaGmailVoiceBridge.readInboxSummary(ctx, args.optBoolean("unread_only", false));
            case "draft_gmail_reply" -> ZoyaGmailVoiceBridge.createVoiceDraftReply(ctx, (int) Math.max(1L, Math.round(args.optDouble("email_number", 1.0))), args.optString("reply_body", ""));
            case "control_pc" -> {
                String pcAct = args.optString("action", "stats");
                String pcTgt = args.optString("target", "");
                String pcLow = pcAct.trim().toLowerCase(Locale.ROOT);
                if (vault.safetyGateEnabled() && ("shutdown".equals(pcLow) || "sleep".equals(pcLow))) {
                    yield ZoyaSafetyGate.arm("Windows PC " + pcLow, () -> ZoyaPcBridge.execute(ctx, vault, pcAct, pcTgt).message());
                }
                ZoyaPcBridge.PcResult pr = ZoyaPcBridge.execute(ctx, vault, pcAct, pcTgt);
                if (pr.ok() && pr.screenshotB64() != null && !pr.screenshotB64().isEmpty()) {
                    sendImageAndText(pr.screenshotB64(), "Live Windows Laptop Screenshot captured for Boss. Describe what is visible on the laptop screen.");
                }
                yield pr.message();
            }
            case "toggle_touch_guard" -> {
                if (onToggleTouchGuard == null) yield "Touch Guard unavailable.";
                yield onToggleTouchGuard.apply(args.optBoolean("enable", true));
            }
            case "start_call_delegate" -> {
                if (ZoyaCallDelegateEngine.isActive() || (commCtrl != null && commCtrl.isAnyPhoneCallActive())) {
                    yield "CALL_ALREADY_ACTIVE: Call pehle se active hai, dobara dial nahi kiya.";
                }
                String who = args.optString("recipient", "").trim();
                String purp = args.optString("purpose", "").trim();
                Intent cdi = new Intent(ctx, AbuzarBackgroundService.class)
                    .setAction(AbuzarBackgroundService.ACTION_CALL_DELEGATE)
                    .putExtra(AbuzarBackgroundService.EXTRA_TEXT, who + "||" + purp);
                try {
                    if (android.os.Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(cdi);
                    else ctx.startService(cdi);
                } catch (Exception ignored) {}
                yield "Call Delegate started cleanly for " + who + ". Live mic handover complete so call stays clear without hold or Call not sent.";
            }
            case "scan_food_calories" -> {
                if (!AbuzarBus.cameraActive && onToggleCamera != null) {
                    main.post(() -> onToggleCamera.accept(true, false));
                    try { Thread.sleep(1250L); } catch (Exception ignored) {}
                }
                String frame = frameProvider == null ? "" : frameProvider.get();
                int curTotal = ZoyaCalorieTracker.todayTotal(vault);
                if (frame != null && !frame.isEmpty()) {
                    sendImageAndText(frame, "CALORIE SCANNER MODE: Identify the exact food item shown in this camera frame, estimate its approximate calories (kcal), state the new total if added to today's existing " + curTotal + " kcal, and immediately call log_calories(food_name, kcal) to save it! Hint: " + args.optString("food_hint", ""));
                    yield "Live food camera frame captured! Today's current total is " + curTotal + " kcal. Identify the food, announce calories, and call log_calories.";
                }
                yield "Camera frame capture nahi ho paaya. Food item ko back camera ke saamne rakhein.";
            }
            case "log_calories" -> ZoyaCalorieTracker.logFoodCalories(ctx, vault, args.optString("food_name", "Food"), (int) Math.max(0L, Math.round(args.optDouble("kcal", 0.0))));
            case "schedule_daily_research" -> {
                String tpc = args.optString("topic", "").trim();
                int hr = (int) Math.max(0L, Math.min(23L, Math.round(args.optDouble("hour", 8.0))));
                vault.setDailyResearchTopic(tpc);
                vault.setDailyResearchHour(hr);
                vault.setDailyResearchLastRunDate("");
                yield tpc.isEmpty()
                    ? "Daily scheduled research cleared."
                    : ("Scheduled daily background Deep Research on '" + tpc + "' at " + hr + ":00 every day!");
            }
            case "pc_generate_code" -> {
                if (onPcGenerateCode == null) yield "PC code generator unavailable.";
                yield onPcGenerateCode.apply(args.optString("filename", "index.html") + "|||" + args.optString("description", "premium landing page"));
            }
            case "set_clap_wake" -> {
                boolean en = args.optBoolean("enable", true);
                String sens = args.optString("sensitivity", "");
                vault.setClapWakeEnabled(en);
                if (!sens.isBlank()) vault.setClapSensitivity(sens);
                AbuzarBus.notifyListeners();
                yield en
                    ? ("Double-Clap Sleep Wake ON kar diya hai (Sensitivity: " + vault.clapSensitivity() + "). Band phone par 2 baar taali bajate hi screen khulegi aur main greet karungi!")
                    : "Double-Clap Sleep Wake OFF kar diya hai.";
            }
            case "deep_knowledge_query" -> {
                if (onDeepKnowledge == null) yield ZoyaKnowledgeCore.searchOfflineCatalog(args.optString("domain", "quran_hadith"), args.optString("question", ""));
                yield onDeepKnowledge.apply(args.optString("domain", "quran_hadith") + "|||" + args.optString("question", ""));
            }
            case "toggle_face_sentry" -> {
                boolean en = args.optBoolean("enable", true);
                yield onToggleFaceSentry == null ? "Face Sentry unavailable." : onToggleFaceSentry.apply(en);
            }
            case "toggle_double_security" -> {
                boolean en = args.optBoolean("enable", true);
                vault.setDoubleSecurityEnabled(en);
                vault.setSilentIgnoreStrangers(en);
                AbuzarBus.notifyListeners();
                yield en
                    ? "Double Security & Silent Stranger Ignore ON kar diya hai. Bina aapki permission ke kisi bhi stranger ko koi jawab nahi milega."
                    : "Double Security relaxed — normal mode active.";
            }
            case "get_prayer_times" -> ZoyaDeenIbadahEngine.formatFullSchedule(vault.savedLat(), vault.savedLon(), vault.hanafiAsr());
            case "read_masnoon_azkaar" -> ZoyaDeenIbadahEngine.masnoonAzkaar(args.optString("period", ""));
            case "log_expense" -> ZoyaLifeTrackerDb.get(ctx).logExpense(args.optDouble("amount", 0.0), args.optString("category", "General"), args.optString("note", ""));
            case "expense_summary" -> ZoyaLifeTrackerDb.get(ctx).expenseSummary(args.optString("period", "today"));
            case "track_habit" -> {
                String ha = args.optString("action", "list").trim().toLowerCase(Locale.ROOT);
                yield ha.contains("check") || ha.contains("done") || ha.contains("add")
                    ? ZoyaLifeTrackerDb.get(ctx).checkInHabit(args.optString("habit_name", "Study"))
                    : ZoyaLifeTrackerDb.get(ctx).habitSummary();
            }
            case "translate_text" -> onV12BrainTool == null ? "Translator unavailable." : onV12BrainTool.apply("translate|||" + args.optString("target_language", "English") + "|||" + args.optString("text", ""));
            case "creator_script_studio" -> onV12BrainTool == null ? "Creator Studio unavailable." : onV12BrainTool.apply("creator|||" + args.optString("format", "YouTube Documentary") + "|||" + args.optString("topic", ""));
            case "ask_loaded_document" -> onV12BrainTool == null ? "Document AI unavailable." : onV12BrainTool.apply("doc|||" + args.optString("question", ""));
            case "neet_2027_master" -> onV12BrainTool == null ? "NEET 2027 Engine unavailable." : onV12BrainTool.apply("neet|||" + args.optString("action", "quiz") + "|||" + args.optString("topic", "NEET 2027") + "|||" + args.optString("difficulty", "NTA 2025-2027 Analytical") + "|||" + Math.max(1, Math.min(180, args.optInt("count", 10))));
            case "toggle_orb" -> onV12BrainTool == null ? "Floating Orb control unavailable." : onV12BrainTool.apply("orb|||" + args.optBoolean("enable", true));
            case "set_name_only_guard" -> {
                boolean en = args.optBoolean("enable", true);
                AbuzarBus.setRequireNameWakeMode(en);
                nameGateOpenForTurn = !en;
                yield en ? "Name-Only Guard ON — ab sirf Zoya, JARVIS, FRIDAY ya ULTRON naam lene par hi jawab dungi."
                         : "Name-Only Guard OFF — ab normal baat kar sakte hain.";
            }
            case "control_zoya_avatar" -> {
                String act = args.optString("action", "greet_wave").trim().toLowerCase(Locale.ROOT);
                String mapped = "cmd_wave_hello";
                if (act.contains("lower") || act.contains("down") || act.contains("stop")) {
                    AbuzarBus.triggerEmotionClip("", 0L);
                    yield "Returned to neutral standby pose.";
                } else if (act.contains("look_left")) mapped = "cmd_look_left";
                else if (act.contains("look_right")) mapped = "cmd_look_right";
                else if (act.contains("left")) mapped = "cmd_left_hand_up";
                else if (act.contains("right")) mapped = "cmd_right_hand_up";
                else if (act.contains("both") || act.contains("raise")) mapped = "cmd_friendly_raise";
                else if (act.contains("count") || act.contains("123")) mapped = "cmd_count_123";
                else if (act.contains("bow") || act.contains("thank")) mapped = "cmd_thank_you_bow";
                else if (act.contains("thumb")) mapped = "emotion_thumbs_up";
                else if (act.contains("wink")) mapped = "emotion_wink";
                else if (act.contains("sad")) mapped = "emotion_sad_empathy";
                else if (act.contains("angry")) mapped = "emotion_angry";
                else if (act.contains("serious")) mapped = "emotion_serious";
                else if (act.contains("shy")) mapped = "emotion_shy_down";
                else if (act.contains("explain")) mapped = "interview_explain";
                else if (act.contains("point")) mapped = "cmd_point_finger";
                else if (act.contains("nod")) mapped = "listening_nod";
                else if (act.contains("360") || act.contains("rotate") || act.contains("spin")) mapped = "cmd_turn_360";
                else if (act.contains("laugh")) mapped = "emotion_laugh";
                else if (act.contains("smile")) mapped = "emotion_bright_smile";
                else if (act.contains("kiss")) mapped = "kiss";
                AbuzarBus.triggerEmotionClip(mapped, AbuzarBus.durationForAction(mapped));
                yield "Executed " + mapped + " cleanly.";
            }
            case "start_upi_payment" -> ZoyaPaymentEngine.startUpiPayment(
                ctx, vault, commCtrl,
                args.optString("recipient", ""),
                args.optDouble("amount", 0.0),
                args.optString("upi_id", ""),
                args.optString("app_name", ""),
                args.optString("note", "")
            );
            case "shizuku_hardware_control" -> {
                String shAct = args.optString("action", "status").trim().toLowerCase(Locale.ROOT);
                String shTgt = args.optString("target", "").trim();
                if (!"status".equals(shAct)) {
                    yield ZoyaUnifiedPhoneBrain.executePhoneAction(ctx, vault, deviceCtrl, shAct, shTgt, false);
                }
                yield ZoyaShizukuBridge.executeAction(ctx, vault, shAct, shTgt);
            }
            case "manage_app_state" -> commCtrl == null ? "App manager unavailable." : commCtrl.manageAppStateDirect(args.optString("app_name", ""), args.optString("action", "enable"));
            case "stay_quiet_social" -> {
                String reason = args.optString("reason", "you were talking to someone else").trim();
                suppressModelUntilMs = System.currentTimeMillis() + 2800L;
                q.clear();
                outBuf.setLength(0);
                if (onStopExternalTts != null) onStopExternalTts.run();
                AbuzarBus.logQuietObservation(reason);
                AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "🧠 Aware · Stayed quiet (listening)");
                yield "SILENT_ACK: Stayed quiet politely. Do NOT speak any audio or text for this turn.";
            }
            case "set_social_awareness" -> {
                boolean en = args.optBoolean("enable", true);
                vault.setSocialAwarenessEnabled(en);
                AbuzarBus.setSocialAwarenessActive(en);
                yield en
                    ? "🧠 Human Social Awareness ON kar diya hai. Ab main samajh jaungi ki aap mujhse baat kar rahe hain ya kisi aur se, aur beech mein nahi bolungi."
                    : "Social Awareness OFF kar diya hai.";
            }
            case "forge_or_run_skill" -> {
                String act = args.optString("action", "list").trim().toLowerCase(Locale.ROOT);
                if ("save".equals(act) || "create".equals(act)) {
                    yield ZoyaSkillForgeEngine.saveSkill(
                        ctx,
                        args.optString("name", "Custom Skill"),
                        args.optString("trigger_phrase", ""),
                        args.optString("steps", ""),
                        args.optString("target_device", "phone")
                    );
                }
                if ("run".equals(act) || "execute".equals(act)) {
                    yield ZoyaSkillForgeEngine.runSkillByName(ctx, vault, sharedBrainApi(), compoundEngine, webAgent, args.optString("name", ""));
                }
                if ("delete".equals(act) || "remove".equals(act)) {
                    String skName = args.optString("name", "");
                    if (vault.safetyGateEnabled()) {
                        yield ZoyaSafetyGate.arm("Delete saved skill '" + skName + "'", () -> ZoyaSkillForgeEngine.deleteSkill(ctx, skName));
                    }
                    yield ZoyaSkillForgeEngine.deleteSkill(ctx, skName);
                }
                yield ZoyaSkillForgeEngine.formatSkillsSummary(ctx);
            }
            case "execute_workspace_task" -> ZoyaSkillForgeEngine.executeWorkspaceTask(
                ctx,
                vault,
                sharedBrainApi(),
                args.optString("goal", ""),
                args.optString("folder_name", ""),
                args.optString("filename", ""),
                args.optString("content", ""),
                args.optString("target_device", "")
            );
            case "open_ai_app_or_website" -> {
                String res = ZoyaWebAndAiAppsBrain.openOrQuery(
                    ctx, vault, webAgent,
                    args.optString("site_or_app", ""),
                    args.optString("query_or_prompt", ""),
                    args.optBoolean("auto_interact", false)
                );
                yield (res == null || res.isBlank()) ? "Website ya app nahi mila." : res;
            }
            case "human_mind_recall_suggest" -> {
                String ha = args.optString("action", "recall").trim().toLowerCase(Locale.ROOT);
                String hq = args.optString("query", "").trim();
                if ("list_oneplus_settings".equals(ha)) {
                    yield ZoyaOnePlusSettingsBrain.formatCategoryOverview();
                }
                if ("suggest".equals(ha) || "ideas".equals(ha) || "think".equals(ha)) {
                    yield ZoyaHumanMindMemory.thinkAndSuggest(ctx, vault, sharedBrainApi(), hq);
                }
                yield ZoyaHumanMindMemory.recallLikeHuman(ctx, vault, hq);
            }
            case "check_intruder_vault" -> {
                String ia = args.optString("action", "report").trim().toLowerCase(Locale.ROOT);
                if ("arm_stealth".equals(ia) || "stealth".equals(ia)) {
                    vault.setTouchGuardStealthMode(true);
                    vault.setTouchGuardCameraMode("both");
                    yield onToggleTouchGuard == null ? "Touch Guard unavailable." : onToggleTouchGuard.apply(true);
                }
                if ("arm_siren".equals(ia) || "siren".equals(ia)) {
                    vault.setTouchGuardStealthMode(false);
                    vault.setTouchGuardCameraMode("both");
                    yield onToggleTouchGuard == null ? "Touch Guard unavailable." : onToggleTouchGuard.apply(true);
                }
                if ("disarm".equals(ia) || "off".equals(ia)) {
                    yield onToggleTouchGuard == null ? "Touch Guard unavailable." : onToggleTouchGuard.apply(false);
                }
                if ("test_capture".equals(ia) || "test".equals(ia)) {
                    Intent ti = new Intent(ctx, AbuzarBackgroundService.class).setAction(AbuzarBackgroundService.ACTION_TEST_INTRUDER_CAPTURE);
                    ZoyaSafeUtil.startForegroundServiceSafe(ctx, ti);
                    yield "🧪 Dual-Camera (Front + Back) Intruder Test Capture start kar diya hai — 3 second mein Security Vault aur chat mein photos aa jayengi!";
                }
                if ("clear".equals(ia)) {
                    ZoyaIntruderVault.clearAll(ctx, vault);
                    yield "🗑️ Intruder Security Vault clear kar diya gaya hai.";
                }
                yield ZoyaIntruderVault.formatVoiceReport(ctx, vault);
            }
            case "confirm_pending_action" -> {
                String ca = args.optString("action", "confirm").trim().toLowerCase(Locale.ROOT);
                yield ca.contains("cancel") || ca.contains("undo") ? ZoyaSafetyGate.cancelNow() : ZoyaSafetyGate.confirmNow();
            }
            case "dispatch_subagent" -> {
                String sp = args.optString("specialist", "scout");
                String tsk = args.optString("task", "");
                yield ZoyaSubagentCrew.dispatchAsync(ctx, vault, sp, tsk, null);
            }
            case "call_mcp_tool" -> {
                String srv = args.optString("server_name", "");
                String tn = args.optString("tool_name", "");
                String aj = args.optString("args_json", "{}");
                yield ZoyaMcpClient.callTool(ctx, srv, tn, aj);
            }
            case "daily_learning_advisor" -> {
                String da = args.optString("action", "daily_ideas").trim().toLowerCase(Locale.ROOT);
                String dt = args.optString("topic", "").trim();
                if (da.contains("learn")) yield ZoyaDailyLearner.learnExplicitLesson(ctx, vault, dt);
                if (da.contains("pros") || da.contains("cons") || da.contains("verdict")) yield ZoyaDailyLearner.analyzeIdeaProsCons(ctx, vault, dt);
                if (da.contains("summary")) yield ZoyaDailyLearner.summaryText(ctx);
                yield ZoyaDailyLearner.generateDailyIdeas(ctx, vault, dt);
            }
            case "social_inbox_autopilot" -> {
                String sp = args.optString("platform", "");
                String sa = args.optString("action", "recent");
                String st = args.optString("target", "");
                String sc = args.optString("content", "");
                yield ZoyaSocialAutoPilot.handleToolCommand(ctx, vault, sp, sa, st, sc);
            }
            case "open_cosmic_scanner" -> {
                String cm = args.optString("mode", "earth").trim().toLowerCase(Locale.ROOT);
                String cq = args.optString("query", "").trim();
                try {
                    android.content.Intent ci = new android.content.Intent(ctx, AgentHqHudActivity.class);
                    ci.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                    ci.putExtra(AgentHqHudActivity.EXTRA_START_TAB, "globe");
                    ci.putExtra(AgentHqHudActivity.EXTRA_GLOBE_MODE, cm.isEmpty() ? "earth" : cm);
                    if (!cq.isEmpty()) ci.putExtra(AgentHqHudActivity.EXTRA_GLOBE_QUERY, cq);
                    ctx.startActivity(ci);
                    yield "🌌 3D Cosmic Scanner (" + (cm.isEmpty() ? "earth" : cm) + ") screen par open kar diya hai!";
                } catch (Throwable t) {
                    yield "Cosmic Scanner open error: " + t.getMessage();
                }
            }
            case "end_conversation" -> "Done";
            default -> "This tool is not available";
        };
    }

    private void rejectToolsByNameGuard(JSONObject tc) {
        JSONArray calls = tc.optJSONArray("functionCalls");
        if (calls == null || stopped.get()) return;
        try {
            JSONArray out = new JSONArray();
            for (int i = 0; i < calls.length(); i++) {
                JSONObject f = calls.optJSONObject(i);
                if (f == null) continue;
                out.put(new JSONObject()
                    .put("id", f.optString("id"))
                    .put("name", f.optString("name", ""))
                    .put("response", new JSONObject().put("result", "IGNORED_BY_NAME_GUARD: User did not call Zoya or JARVIS. Ignore this background audio completely, do NOT speak, do NOT answer any call, and do NOT open any app.")));
            }
            WebSocket curWs = ws;
            if (curWs != null) curWs.send(new JSONObject().put("toolResponse", new JSONObject().put("functionResponses", out)).toString());
        } catch (Exception ignored) {}
    }

    private void handleTools(JSONObject tc) {
        JSONArray calls = tc.optJSONArray("functionCalls");
        if (calls == null || stopped.get() || toolExec.isShutdown()) return;
        toolRunning = true;
        resetSpeakerGate = true;
        AbuzarBus.update(AbuzarBus.OrbState.THINK, "Executing action…");
        try {
            toolExec.execute(() -> {
                try {
                    if (stopped.get()) return;
                    JSONArray out = new JSONArray();
                    boolean endAfter = false;
                    for (int i = 0; i < calls.length(); i++) {
                        if (stopped.get()) return;
                        JSONObject f = calls.optJSONObject(i);
                        if (f == null) continue;
                        String name = f.optString("name", "");
                        JSONObject args = f.optJSONObject("args");
                        if (args == null) args = new JSONObject();
                        if ("end_conversation".equals(name)) endAfter = true;
                        long tTool0 = android.os.SystemClock.elapsedRealtime();
                        ZoyaRoboticsCore.setPhase(ZoyaRoboticsCore.CognitivePhase.ACT, name);
                        String callId = f.optString("id", "");
                        String argsStr = args.toString();
                        AbuzarBus.update(AbuzarBus.OrbState.THINK, ZoyaActivityFeed.describeRunning(name, args));
                        String res;
                        boolean toolOk = true;
                        if (loopGuard.isCancelled(callId)) {
                            toolOk = false;
                            res = "Tool cancelled because user spoke.";
                        } else {
                            String loopRefusal = loopGuard.checkBeforeExecute(name, argsStr);
                            if (loopRefusal != null) {
                                toolOk = false;
                                res = loopRefusal;
                                AbuzarBus.log("sys", "🛡️ LoopGuard stopped repeated tool: " + name);
                            } else {
                                try {
                                    res = executeTool(name, args);
                                    String upR = res == null ? "" : res.toUpperCase(Locale.ROOT);
                                    if (upR.startsWith("FAILED:") || upR.startsWith("NOT_FOUND:") || upR.contains("UI_SEQUENCE_INCOMPLETE")) {
                                        toolOk = false;
                                    }
                                } catch (Exception e) {
                                    toolOk = false;
                                    res = "Tool '" + name + "' failed safely: " + e.getClass().getSimpleName();
                                }
                                loopGuard.recordOutcome(name, argsStr, res, toolOk);
                            }
                        }
                        ZoyaRoboticsCore.setPhase(ZoyaRoboticsCore.CognitivePhase.VERIFY_AND_LEARN, name);
                        ZoyaRoboticsCore.recordEvent(ZoyaRoboticsCore.LoopTier.SYSTEM_2_PLANNER, name, android.os.SystemClock.elapsedRealtime() - tTool0, toolOk, res);
                        try {
                            out.put(new JSONObject().put("id", f.optString("id")).put("name", name).put("response", new JSONObject().put("result", res)));
                        } catch (Exception ignored) {}
                    }
                    if (stopped.get()) return;
                    lastActivity = System.currentTimeMillis();
                    try {
                        WebSocket curWs = ws;
                        if (curWs != null) curWs.send(new JSONObject().put("toolResponse", new JSONObject().put("functionResponses", out)).toString());
                    } catch (Exception ignored) {}
                    if (endAfter) main.postDelayed(this::stop, 3500L);
                } finally {
                    ZoyaRoboticsCore.setPhase(ZoyaRoboticsCore.CognitivePhase.IDLE, "Listening");
                    toolMuteUntilMs = System.currentTimeMillis() + 550L;
                    toolRunning = false;
                }
            });
        } catch (Exception ignored) {
            toolRunning = false;
        }
    }

    private static boolean mentionsAnyModelName(String low) {
        return low.contains("wake up zoya") || low.contains("woke up zoya") || low.contains("wakeup zoya") || low.contains("zoya") || low.contains("zoia") || low.contains("joya") || low.contains("soya")
            || low.contains("ज़ोया") || low.contains("जोया") || low.contains("زویا")
            || low.contains("jarvis") || low.contains("javis") || low.contains("जार्विस") || low.contains("جاروس");
    }

    private void evaluateNameGuardOnInput(String rawInput) {
        if (rawInput == null || rawInput.isBlank()) return;
        String low = rawInput.trim().toLowerCase(Locale.ROOT);
        boolean askNormal = low.contains("ab normal baat") || low.contains("chup mode band") || low.contains("free talk")
            || low.contains("sab par bolo") || low.contains("name guard off") || low.contains("normal mode");
        if (askNormal) {
            AbuzarBus.setRequireNameWakeMode(false);
            nameGateOpenForTurn = true;
            suppressModelUntilMs = 0L;
            ZoyaSocialAwarenessEngine.markDirectTurnNow();
            AbuzarBus.log("sys", "🔊 Name-Only Guard OFF — ab normal conversation mode active hai.");
            return;
        }
        if (low.contains("awareness on") || low.contains("social awareness on")) {
            vault.setSocialAwarenessEnabled(true);
            AbuzarBus.setSocialAwarenessActive(true);
            AbuzarBus.log("sys", "🧠 Human Social Awareness ON");
            return;
        }
        if (low.contains("awareness off") || low.contains("social awareness off")) {
            vault.setSocialAwarenessEnabled(false);
            AbuzarBus.setSocialAwarenessActive(false);
            AbuzarBus.log("sys", "🧠 Human Social Awareness OFF");
            return;
        }

        ZoyaSocialAwarenessEngine.Result res = ZoyaSocialAwarenessEngine.evaluate(
            rawInput,
            vault.socialAwarenessEnabled(),
            AbuzarBus.requireNameWakeMode
        );
        if (res.decision() == ZoyaSocialAwarenessEngine.Decision.STAY_QUIET_EXPLICIT) {
            AbuzarBus.setRequireNameWakeMode(true);
            nameGateOpenForTurn = false;
            suppressModelUntilMs = System.currentTimeMillis() + 2800L;
            q.clear();
            audioEndMs = 0L;
            outBuf.setLength(0);
            if (onStopExternalTts != null) onStopExternalTts.run();
            try { if (track != null) { track.pause(); track.flush(); track.play(); } } catch (Exception ignored) {}
            AbuzarBus.clearVoiceLevel();
            AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "🔇 Chup hoon · Naam lekar ('Zoya') bolein");
            AbuzarBus.logQuietObservation(res.reason());
            return;
        }
        if (res.decision() == ZoyaSocialAwarenessEngine.Decision.STAY_QUIET_SOCIAL) {
            nameGateOpenForTurn = false;
            suppressModelUntilMs = System.currentTimeMillis() + 2800L;
            q.clear();
            audioEndMs = 0L;
            outBuf.setLength(0);
            if (onStopExternalTts != null) onStopExternalTts.run();
            AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "🧠 Aware · Stayed quiet (listening)");
            AbuzarBus.logQuietObservation(res.reason());
            return;
        }
        // DIRECT_ADDRESS: open gate immediately!
        nameGateOpenForTurn = true;
        nameGateGraceUntilMs = System.currentTimeMillis() + 22_000L;
        suppressModelUntilMs = 0L;
    }

    void stop() {
        if (!stopped.compareAndSet(false, true)) return;
        ok = false;
        AbuzarBus.liveActive = false;
        main.removeCallbacksAndMessages(null);
        WebSocket oldWs = ws;
        ws = null;
        try { if (oldWs != null) oldWs.cancel(); } catch (Exception ignored) {}
        try { toolExec.shutdownNow(); } catch (Exception ignored) {}
        try { wsSendExec.shutdownNow(); } catch (Exception ignored) {}
        synchronized (recLock) {
            try { if (aec != null) { aec.release(); aec = null; } } catch (Exception ignored) {}
            try { if (ns != null) { ns.release(); ns = null; } } catch (Exception ignored) {}
            try { if (rec != null) { rec.stop(); rec.release(); rec = null; } } catch (Exception ignored) {}
        }
        synchronized (trackLock) {
            try { if (track != null) { track.stop(); track.release(); track = null; } } catch (Exception ignored) {}
        }
        q.clear();
        q.offer(new byte[0]);
        AbuzarBus.clearVoiceLevel();
        ZoyaCallDelegateEngine.clear();
        try { if (audioFocusHandle != null) { audioFocusHandle.release(); audioFocusHandle = null; } } catch (Throwable ignored) {}
        ZoyaAudioRouter.restoreNormal(ctx);
        onEnd.run();
    }
}
