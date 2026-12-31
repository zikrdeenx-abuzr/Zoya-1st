package com.neuropilot.assistant;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;
import androidx.lifecycle.LifecycleService;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.LongConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.Enumeration;
import java.util.zip.ZipInputStream;
import org.json.JSONArray;
import org.json.JSONObject;
import org.vosk.LibVosk;
import org.vosk.LogLevel;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.SpeakerModel;

public final class AbuzarBackgroundService extends LifecycleService {
    static final String ACTION_START = "np.v4.START";
    static final String ACTION_STOP = "np.v4.STOP";
    static final String ACTION_ENROLL = "np.v4.ENROLL";
    static final String ACTION_TOGGLE_LIVE = "np.v4.LIVE";
    static final String ACTION_TOGGLE_CAM = "np.v4.CAM";
    static final String ACTION_TOGGLE_WATCH = "np.v4.WATCH";
    static final String ACTION_TOGGLE_HAND = "np.v4.HAND";
    static final String ACTION_TOGGLE_EYE = "np.v4.EYE";
    static final String ACTION_TOGGLE_SENSOR = "np.v4.SENSOR";
    static final String ACTION_TOGGLE_ORB = "np.v4.ORB";
    static final String ACTION_ASK_TEXT = "np.v4.TEXT";
    static final String ACTION_TEST_VOICE = "np.v4.TEST_VOICE";
    static final String ACTION_STUDY_MODE = "np.v5.STUDY";
    static final String ACTION_SLEEP_MODE = "np.v5.SLEEP";
    static final String ACTION_READ_INBOX = "np.v5.INBOX";
    static final String ACTION_SMART_DEVICES = "np.v5.DEVICES";
    static final String ACTION_DEEP_RESEARCH = "np.v6.RESEARCH";
    static final String ACTION_WEB_AGENT = "np.v1576.WEB_AGENT";
    static final String ACTION_MORNING_BRIEF = "np.v6.BRIEF";
    static final String ACTION_SCAN_COPY = "np.v6.SCAN_COPY";
    static final String ACTION_SOS = "np.v6.SOS";
    static final String ACTION_REFRESH_ORB = "np.v6.REFRESH_ORB";
    static final String ACTION_SET_AUDIO_MODE = "np.v7.AUDIO_MODE";
    static final String ACTION_TOGGLE_AUTO_ANSWER = "np.v7.AUTO_ANSWER";
    static final String ACTION_INCOMING_CALL = "np.v7.INCOMING_CALL";
    static final String ACTION_CALL_ENDED = "np.v127.CALL_ENDED";
    static final String ACTION_RECORD_ENROLL_SAMPLE = "np.v72.ENROLL_SAMPLE";
    static final String ACTION_CANCEL_ENROLL = "np.v72.ENROLL_CANCEL";
    static final String ACTION_TEST_VOICE_LOCK = "np.v72.TEST_VOICE_LOCK";
    static final String ACTION_CHECK_LOCATION = "np.v75.CHECK_LOC";
    static final String ACTION_INCOMING_MESSAGE = "np.v75.INCOMING_MSG";
    static final String ACTION_TOGGLE_GUEST_PERM = "np.v76.GUEST_PERM";
    static final String ACTION_PREVIEW_VOICE = "np.v79.PREVIEW_VOICE";
    static final String ACTION_STOP_PREVIEW = "np.v84.STOP_PREVIEW";
    static final String ACTION_MODE_CHANGED = "np.v88.MODE_CHANGED";
    static final String ACTION_SWITCH_PERSONA = "np.v92.SWITCH_PERSONA";
    static final String ACTION_PREVIEW_ELEVENLABS = "np.v93.PREVIEW_EL";
    static final String ACTION_YT_STATS = "np.v97.YT_STATS";
    static final String ACTION_PRO_BRIEF = "np.v97.PRO_BRIEF";
    static final String ACTION_RUN_MACRO = "np.v100.RUN_MACRO";
    static final String ACTION_PC_CMD = "np.v105.PC_CMD";
    static final String ACTION_GMAIL_READ = "np.v105.GMAIL_READ";
    static final String ACTION_TV_CMD = "np.v108.TV_CMD";
    static final String ACTION_READ_TV_CAMERA = "np.v108.READ_TV_CAM";
    static final String ACTION_TOGGLE_TOUCH_GUARD = "np.v110.TOUCH_GUARD";
    static final String ACTION_TEST_INTRUDER_CAPTURE = "np.v1581.TEST_INTRUDER";
    static final String ACTION_CALL_DELEGATE = "np.v110.CALL_DELEGATE";
    static final String ACTION_CALORIE_SCAN = "np.v110.CALORIE_SCAN";
    static final String ACTION_PC_GEN_CODE = "np.v110.PC_GEN_CODE";
    static final String ACTION_TEST_WAKE_GREET = "np.v111.TEST_WAKE_GREET";
    static final String ACTION_DEEP_KNOWLEDGE = "np.v113.DEEP_KNOWLEDGE";
    static final String ACTION_TOGGLE_FACE_SENTRY = "np.v120.FACE_SENTRY";
    static final String ACTION_ENROLL_FACE = "np.v120.ENROLL_FACE";
    static final String ACTION_STARK_SHOCK = "np.v120.STARK_SHOCK";
    static final String ACTION_AR_XRAY = "np.v120.AR_XRAY";
    static final String ACTION_DEEN_PRAYER = "np.v120.DEEN_PRAYER";
    static final String ACTION_DEEN_AZKAAR = "np.v120.DEEN_AZKAAR";
    static final String ACTION_CREATOR_STUDIO = "np.v120.CREATOR";
    static final String ACTION_DOC_ASK = "np.v120.DOC_ASK";
    static final String ACTION_TRANSLATE = "np.v120.TRANSLATE";
    static final String ACTION_LANG_COACH = "np.v120.LANG_COACH";
    static final String ACTION_LECTURE_SUM = "np.v120.LECTURE_SUM";
    static final String ACTION_UPI_PAY = "np.v122.UPI_PAY";
    static final String ACTION_NEET_TASK = "np.v149.NEET_TASK";
    static final String ACTION_TOGGLE_SILENT = "np.v156.TOGGLE_SILENT";
    static final String ACTION_SET_SILENT = "np.v156.SET_SILENT";
    static final String EXTRA_SILENT = "silent";
    static final String EXTRA_START_LIVE = "start_live";
    static final String EXTRA_TEXT = "text";
    static final String EXTRA_IMAGE_B64 = "image_b64";

    private static final int ENROLL_COUNT = 6;
    
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService chatExec = Executors.newSingleThreadExecutor();
    private final java.util.concurrent.atomic.AtomicLong chatSeq = new java.util.concurrent.atomic.AtomicLong(0L);
    private final short[] ring = new short[48000];
    private long ringPos = 0L;
    private final CopyOnWriteArrayList<float[]> enrollVecs = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<ZoyaVoiceLockEngine.SamplePrint> enrollSamples = new CopyOnWriteArrayList<>();
    private final ExecutorService enrollExec = Executors.newSingleThreadExecutor();
    private static final int GUIDED_ENROLL_TOTAL = 4;

    private AbuzarVault vault;
    private AbuzarBrainApi brainApi;
    private AbuzarTtsEngine tts;
    private AbuzarLocalCommands localCmd;
    private ZoyaCompoundCommandEngine compoundEngine;
    private ZoyaDeviceController deviceCtrl;
    private ZoyaSmartMemory smartMemory;
    private ZoyaScreenSecretary secretary;
    private ZoyaDeepResearch deepResearch;
    private ZoyaAutonomousWebAgent webAgent;
    private ZoyaCommController commCtrl;
    private com.neuropilot.assistant.repair.LocalMusic localMusicPlayer;
    private ZoyaBriefingEngine briefing;
    private ZoyaVisionAssistant visionAssistant;
    private ZoyaNavSosEngine navSos;
    private ZoyaShortcutStore shortcuts;
    private ZoyaCallAssistant callAssistant;
    private ZoyaLocationEngine locationEngine;
    private ZoyaProactiveRadar proactiveRadar;
    private ZoyaTouchGuardEngine touchGuard;
    private final Runnable radarTick = new Runnable() {
        @Override public void run() {
            if (!alive || !AbuzarBus.serviceRunning || vault == null || !vault.autoStart() || !vault.proactiveRadarEnabled()) return;
            chatExec.execute(() -> {
                if (proactiveRadar == null) return;
                String alert = proactiveRadar.pollAlert();
                if (alert != null && !alert.isBlank()) {
                    if (alert.startsWith("DAILY_RESEARCH_TRIGGER::")) {
                        String topic = alert.substring("DAILY_RESEARCH_TRIGGER::".length()).trim();
                        if (deepResearch != null && !topic.isEmpty()) deepResearch.runResearch(topic);
                        return;
                    }
                    if (alert.startsWith("ACCESSIBILITY_KILLED_ALERT::")) {
                        String msg = alert.substring("ACCESSIBILITY_KILLED_ALERT::".length()).trim();
                        AbuzarBus.log("sys", "⚠️ " + msg);
                        postAccessibilityWatchdogNotification(msg);
                        return;
                    }
                    AbuzarBus.log("ai", "📡 " + alert);
                    if (live != null && AbuzarBus.liveActive) {
                        live.sendText("System radar alert — tell the user briefly: " + alert);
                    } else {
                        tts.speak(alert, null);
                    }
                }
            });
            main.postDelayed(this, 120_000L);
        }
    };
    private AbuzarVisionEngine vision;
    private AbuzarSensorTrigger sensorTrigger;
    private volatile Model voskModel;
    private volatile SpeakerModel spkModel;
    private volatile AbuzarLiveSession live;
    private final Object liveLock = new Object();
    private final java.util.concurrent.atomic.AtomicLong liveSessionSeq = new java.util.concurrent.atomic.AtomicLong(0L);
    private PowerManager.WakeLock sessionWakeLock;
    private PowerManager.WakeLock standbyWakeLock;
    private final ZoyaClapWakeEngine clapEngine = new ZoyaClapWakeEngine();
    private final java.util.List<float[]> faceEnrollSamples = new java.util.ArrayList<>();
    private volatile long lastFaceSampleMs = 0L;
    private volatile long lastFaceGreetMs = 0L;
    private volatile long lastFaceUnknownMs = 0L;
    private volatile long lastFaceVerifiedMs = 0L;
    private volatile String pendingWakePersonaId = null;
    private AbuzarOrbView orbView;
    private Thread wakeThread;

    private final Runnable busCb = () -> main.post(() -> {
        if (orbView != null) orbView.setOrbState(AbuzarBus.state);
        refreshControlNotification();
    });

    private volatile boolean alive = true;
    private volatile boolean loadingModel = false;
    private volatile boolean wakeOn = false;
    private volatile boolean callDecisionActive = false;
    private android.speech.SpeechRecognizer callDecisionRec;
    private volatile boolean enrolling = false;
    private volatile long muteUntil = 0L;

    private static final class ProgressStream extends FilterInputStream {
        private final LongConsumer cb;
        private long total = 0L;
        ProgressStream(InputStream in, LongConsumer cb) { super(in); this.cb = cb; }
        @Override public int read() throws IOException { int r = super.read(); if (r >= 0) cb.accept(++total); return r; }
        @Override public int read(byte[] b, int o, int l) throws IOException { int r = super.read(b, o, l); if (r > 0) { total += r; cb.accept(total); } return r; }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        vault = new AbuzarVault(this);
        AbuzarBus.init(getApplicationContext());
        brainApi = new AbuzarBrainApi(this, vault);
        tts = new AbuzarTtsEngine(this, vault);
        vision = new AbuzarVisionEngine(this, vault, alert -> tts.speakWithStyle(alert, "urgent, clear, protective female voice", null), this::onGestureAction);
        deviceCtrl = new ZoyaDeviceController(this, vault, s -> tts.speak(s, null), on -> vision.setFlashlight(on), this::addPersistentTimer);
        smartMemory = new ZoyaSmartMemory(vault, s -> tts.speak(s, null), this::addPersistentTimer);
        smartMemory.setContext(this);
        secretary = new ZoyaScreenSecretary(this, vault, s -> tts.speak(s, null));
        ZoyaHealthGuard.install(this);
        AbuzarBus.researchModeActive = vault.researchModeActive();
        deepResearch = new ZoyaDeepResearch(this, vault, brainApi, s -> tts.speak(s, null), () -> AbuzarBus.update(currentIdleState(), "Ready"));
        webAgent = new ZoyaAutonomousWebAgent(this, vault, brainApi, s -> tts.speak(s, null), () -> AbuzarBus.update(currentIdleState(), "Ready"));
        localMusicPlayer = new com.neuropilot.assistant.repair.LocalMusic(this);
        commCtrl = new ZoyaCommController(this, vault, s -> tts.speak(s, null));
        commCtrl.setLocalMusicPlayer(localMusicPlayer);
        briefing = new ZoyaBriefingEngine(this, vault, brainApi, deviceCtrl, s -> tts.speak(s, null), () -> AbuzarBus.update(currentIdleState(), "Ready"));
        visionAssistant = new ZoyaVisionAssistant(this, vault, vision, brainApi, s -> tts.speak(s, null), () -> AbuzarBus.update(currentIdleState(), "Ready"));
        navSos = new ZoyaNavSosEngine(this, vault, s -> tts.speak(s, null), on -> vision.setFlashlight(on), commCtrl);
        shortcuts = new ZoyaShortcutStore(this, vault, s -> tts.speak(s, null), deviceCtrl, deepResearch, navSos, this::addPersistentTimer);
        callAssistant = new ZoyaCallAssistant(this, vault, (s, done) -> tts.speakUrgentFast(s, done), this::onAskBossCallDecision, this::onStartIncomingCallDelegateLive);
        locationEngine = new ZoyaLocationEngine(this, vault, brainApi, s -> tts.speak(s, null), () -> AbuzarBus.update(currentIdleState(), "Ready"));
        localCmd = new AbuzarLocalCommands(vault, s -> tts.speak(s, null), () -> { chatSeq.incrementAndGet(); applySilentMode(true, false); }, this::addPersistentTimer, deviceCtrl, smartMemory, secretary, deepResearch, commCtrl, briefing, visionAssistant, navSos, shortcuts, callAssistant, locationEngine);
        compoundEngine = new ZoyaCompoundCommandEngine(this, deviceCtrl, deepResearch, s -> tts.speak(s, null));
        compoundEngine.setCommController(commCtrl);
        compoundEngine.setWebAgent(webAgent);
        localCmd.setCompoundEngine(compoundEngine);
        localCmd.setPaymentContext(this);
        ZoyaKnowledgeCore.seedCoreMemoryOnce(this, vault);
        vision.setFaceLandmarkListener(this::onFaceLandmarksDetected);
        if (vault.autoStart()) ZoyaKeepAliveWorker.schedule(this);
        touchGuard = new ZoyaTouchGuardEngine(
            this,
            vault,
            alertMsg -> tts.speakWithStyle(alertMsg, "urgent, loud, protective female voice", null),
            () -> runOwnerAwareDualCameraIntruderCheck(false),
            this::openTouchGuardRedAlertHud
        );
        sensorTrigger = new AbuzarSensorTrigger(
            this,
            null,
            null,
            () -> false
        );
        AbuzarBus.sensorActive = false;
        proactiveRadar = new ZoyaProactiveRadar(this, vault);
        AbuzarBus.subscribe(busCb);
        try {
            userUnlockReceiver = new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(android.content.Context c, Intent i) {
                    if (i != null && Intent.ACTION_USER_PRESENT.equals(i.getAction())) {
                        chatExec.execute(() -> {
                            try { Thread.sleep(1100L); } catch (Exception ignored) {}
                            ZoyaIntruderAlertDispatcher.flushPendingWhatsAppOnUnlock(AbuzarBackgroundService.this, vault);
                        });
                    }
                }
            };
            android.content.IntentFilter uf = new android.content.IntentFilter(Intent.ACTION_USER_PRESENT);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(userUnlockReceiver, uf, android.content.Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(userUnlockReceiver, uf);
        } catch (Throwable ignored) {}
        main.postDelayed(radarTick, 45_000L);
    }

    @SuppressWarnings("deprecation")
    private boolean isDeviceScreenInteractive() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            return pm != null && pm.isInteractive();
        } catch (Exception e) {
            return true;
        }
    }

    private void wakeScreenAndOpenHub(String source) {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                PowerManager.WakeLock screenWl = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE,
                    "neuropilot:clap_screen_wake"
                );
                screenWl.acquire(6500L);
            }
        } catch (Exception ignored) {}
        try {
            Intent open = new Intent(this, AbuzarHubActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            open.putExtra(AbuzarHubActivity.EXTRA_WAKE_GREET, true);
            open.putExtra(EXTRA_TEXT, source == null ? "Wake Trigger" : source);
            startActivity(open);
        } catch (Exception ignored) {}
    }

    private final java.util.concurrent.atomic.AtomicBoolean intruderCaptureBusy = new java.util.concurrent.atomic.AtomicBoolean(false);
    private android.content.BroadcastReceiver userUnlockReceiver;

    private void runOwnerAwareDualCameraIntruderCheck(boolean forceTestCapture) {
        if (!intruderCaptureBusy.compareAndSet(false, true)) return;
        chatExec.execute(() -> {
            try {
                if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    AbuzarBus.log("sys", "⚠️ Intruder Camera Capture ke liye Camera permission ON karein.");
                    return;
                }
                // Brief WakeLock so Sleep Mode pickup smoothly activates Front + Back CameraX!
                PowerManager.WakeLock capWl = null;
                try {
                    PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                    if (pm != null) {
                        int flags = pm.isInteractive()
                            ? PowerManager.PARTIAL_WAKE_LOCK
                            : (PowerManager.SCREEN_DIM_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP);
                        capWl = pm.newWakeLock(flags, "neuropilot:intruder_cam_snap");
                        capWl.acquire(9000L);
                    }
                } catch (Throwable ignored) {}
                String camMode = vault.touchGuardCameraMode();
                boolean wantFront = "both".equals(camMode) || "front".equals(camMode);
                boolean wantBack = "both".equals(camMode) || "back".equals(camMode);
                boolean hasOwnerFace = vault.hasFacePrint();

                String frontB64 = "";
                int matchPct = 0;
                String faceStatus = "Unknown Person";

                // STEP 1: Front Camera capture & On-Device Owner Face Verification!
                if (wantFront || hasOwnerFace) {
                    main.post(() -> startCameraSafe(true));
                    try { Thread.sleep(1100L); } catch (Exception ignored) {}
                    android.graphics.Bitmap frontBmp = vision.latestBitmapCopy();
                    frontB64 = vision.latestJpegBase64();
                    if (frontBmp != null) {
                        ZoyaFacePresenceEngine.BitmapFaceResult fRes = ZoyaFacePresenceEngine.analyzeBitmap(this, vault, frontBmp);
                        try { frontBmp.recycle(); } catch (Throwable ignored) {}
                        if (fRes.faceDetected()) {
                            matchPct = fRes.confidencePct();
                            if (hasOwnerFace && fRes.ownerMatched() && !forceTestCapture) {
                                // Verified Owner picked up the phone -> auto-disarm silently, zero false alarm!
                                main.post(() -> vision.stopCamera());
                                if (touchGuard != null) touchGuard.disarmSilentlyForOwner(matchPct);
                                return;
                            }
                            faceStatus = (hasOwnerFace && fRes.ownerMatched())
                                ? "Test Capture (Owner Matched)"
                                : (hasOwnerFace ? "Unknown Intruder Face" : "Face Captured (Enroll Owner)");
                        } else {
                            faceStatus = "No Face Visible / Covered";
                        }
                    }
                    if (!wantFront) frontB64 = "";
                }

                // STEP 2: Back Camera capture (Room / Surroundings / Who is behind!)
                String backB64 = "";
                if (wantBack) {
                    main.post(() -> startCameraSafe(false));
                    try { Thread.sleep(1050L); } catch (Exception ignored) {}
                    backB64 = vision.latestJpegBase64();
                }

                main.post(() -> vision.stopCamera());
                try { if (capWl != null && capWl.isHeld()) capWl.release(); } catch (Throwable ignored) {}

                // STEP 3: Save Dual-Camera Evidence into ZoyaIntruderVault + Post Chat Cards + Notify Owner!
                String reason = forceTestCapture
                    ? "Manual Dual-Camera Security Test"
                    : "Unauthorized Phone Touch (" + (vault.touchGuardStealthMode() ? "Stealth Mode" : "Siren Mode") + ")";
                ZoyaIntruderVault.Incident inc = ZoyaIntruderVault.recordIncident(
                    this, reason, frontB64, backB64, matchPct, faceStatus
                );
                if (inc != null) {
                    String summary = "🚨 " + reason + " @ " + inc.timeLabel() + " (" + faceStatus + " · " + matchPct + "%)";
                    vault.setLastTouchIncident(summary);
                    AbuzarBus.log("sys", summary);
                    if (!inc.frontPath().isEmpty()) {
                        AbuzarBus.log("img", "🚨 INTRUDER FRONT CAM (" + inc.timeLabel() + " · " + faceStatus + ")|||" + inc.frontPath());
                    }
                    if (!inc.backPath().isEmpty()) {
                        AbuzarBus.log("img", "📷 INTRUDER BACK CAM (" + inc.timeLabel() + ")|||" + inc.backPath());
                    }
                    postIntruderOwnerNotification(inc);
                    // STEP 4: Auto-Send Front + Back Intruder Photos to Telegram & WhatsApp!
                    ZoyaIntruderAlertDispatcher.DispatchSummary dSum = ZoyaIntruderAlertDispatcher.dispatchIncident(this, vault, inc);
                    if (!forceTestCapture && touchGuard != null) {
                        touchGuard.triggerLoudSirenAndWarningIfNonStealth();
                    } else if (forceTestCapture) {
                        String extra = dSum.detailMessage().isEmpty() ? "" : (" | Auto-Send: " + dSum.detailMessage());
                        String testReply = "✅ Dual-Camera Intruder Test complete! Front aur Back dono camera se photo save ho gayi (" + faceStatus + ", match " + matchPct + "%)" + extra + ".";
                        AbuzarBus.log("ai", testReply);
                        if (live == null) tts.speak(testReply, null);
                    }
                }
            } catch (Throwable e) {
                AbuzarBus.log("sys", "Intruder capture error: " + e.getMessage());
                main.post(() -> vision.stopCamera());
            } finally {
                intruderCaptureBusy.set(false);
            }
        });
    }

    private void postIntruderOwnerNotification(ZoyaIntruderVault.Incident inc) {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm == null) return;
            String ch = "neuropilot_intruder_v1581";
            nm.createNotificationChannel(new NotificationChannel(ch, "Zoya Intruder Alerts", NotificationManager.IMPORTANCE_HIGH));
            Intent open = new Intent(this, AbuzarHubActivity.class)
                .putExtra(AbuzarHubActivity.EXTRA_WIDGET_CMD, "guard")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(this, 414, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            String txt = "आपका फोन किसी ने छुआ था (" + inc.timeLabel() + ") — Front & Back photo Security Vault में सेव है।";
            Notification n = new Notification.Builder(this, ch)
                .setContentTitle("🚨 Intruder Alert · " + inc.faceStatus())
                .setContentText(txt)
                .setStyle(new Notification.BigTextStyle().bigText(txt))
                .setSmallIcon(R.drawable.pilot_icon)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
            nm.notify(414, n);
        } catch (Throwable ignored) {}
    }

    @SuppressWarnings("deprecation")
    private void openTouchGuardRedAlertHud() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                PowerManager.WakeLock wl = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE,
                    "neuropilot:touch_guard_wake"
                );
                wl.acquire(7000L);
            }
        } catch (Exception ignored) {}
        try {
            Intent open = new Intent(this, AbuzarHubActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            open.putExtra(AbuzarHubActivity.EXTRA_TOUCH_ALERT, true);
            startActivity(open);
        } catch (Exception ignored) {}
    }

    private void triggerSleepWakeWithGreeting(String source) {
        if (!alive || enrolling) return;
        playSafeBeep(ToneGenerator.TONE_PROP_BEEP, 110);
        try {
            android.os.Vibrator vib = (android.os.Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vib != null && vib.hasVibrator() && Build.VERSION.SDK_INT >= 26) {
                vib.vibrate(android.os.VibrationEffect.createWaveform(new long[]{0, 55, 55, 85}, -1));
            }
        } catch (Exception ignored) {}
        if (live != null) {
            AbuzarBus.log("sys", "🌙 " + source + " → Sleep Mode ON");
            try { tts.stop(); } catch (Exception ignored) {}
            try { live.stop(); } catch (Exception ignored) {}
            AbuzarBus.update(AbuzarBus.OrbState.IDLE, "🌙 Sleep Mode · Double-Clap to Open");
            return;
        }
        if (ZoyaShizukuBridge.isReady()) { chatExec.execute(() -> ZoyaShizukuBridge.execShell("input keyevent 224", 2000L)); }
        wakeScreenAndOpenHub(source);
        AbuzarBus.log("sys", "⚡ " + source + " → Open Mode Active");
        boolean hasGemini = !vault.apiKey().isBlank() || !vault.geminiBackupKey().isBlank();
        if (hasGemini && AbuzarNet.isOnline(this) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            boolean recentBoss = !vault.isPublicUserMode()
                && (android.os.SystemClock.elapsedRealtime() - AbuzarBus.lastBossManualVerifyMs) < 120_000L;
            startLiveSessionWithGreeting(recentBoss, "");
        } else {
            AbuzarBus.update(AbuzarBus.OrbState.IDLE, "Open Mode Ready");
        }
    }

    private void onFaceLandmarksDetected(com.neuropilot.core.EyePolicy.Point[] pts) {
        if (!alive || pts == null) return;
        long now = System.currentTimeMillis();
        if (AbuzarBus.faceEnrolling) {
            if (now - lastFaceSampleMs < 260L) return;
            float[] vec = ZoyaFacePresenceEngine.extractGeometryVector(pts);
            if (vec != null) {
                lastFaceSampleMs = now;
                synchronized (faceEnrollSamples) {
                    faceEnrollSamples.add(vec);
                    int cnt = faceEnrollSamples.size();
                    AbuzarBus.update(AbuzarBus.OrbState.WATCH, "📸 Face Lock Scan " + cnt + "/7…");
                    if (cnt >= 7) {
                        float[] avg = ZoyaFacePresenceEngine.averageVectors(faceEnrollSamples);
                        faceEnrollSamples.clear();
                        vault.setFaceBioPrint(avg);
                        vault.setFaceEnrolledSamples(Math.max(1, vault.faceEnrolledSamples() + 1));
                        android.graphics.Bitmap refBmp = vision.latestBitmapCopy();
                        if (refBmp != null) {
                            ZoyaFacePresenceEngine.saveOwnerThumbnail(this, refBmp);
                            try { refBmp.recycle(); } catch (Throwable ignored) {}
                        }
                        vault.setFaceSentryEnabled(true);
                        main.post(() -> {
                            vision.setFaceEnrollMode(this, false);
                            vision.setFaceSentry(this, true);
                            playSafeBeep(ToneGenerator.TONE_PROP_BEEP2, 220);
                            String okMsg = "✅ Boss Face Lock enrolled & Face Sentry ON! Ab aap jab bhi phone ke saamne aayenge, main aapka face aur expression scan karke hello se pehle wish karungi.";
                            AbuzarBus.log("ai", okMsg);
                            if (live == null) tts.speak(okMsg, null);
                        });
                    }
                }
            }
            return;
        }

        if (!vision.isFaceSentryEnabled()) return;
        ZoyaFacePresenceEngine.FaceAnalysis fa = ZoyaFacePresenceEngine.analyzeFrame(vault, pts);
        if (fa.vector() == null) return;
        AbuzarBus.liveExpressionLabel = fa.expressionLabel();

        if (!fa.bossMatched()) {
            if (now - lastFaceUnknownMs > 18_000L) {
                lastFaceUnknownMs = now;
                AbuzarBus.log("sys", "🔒 Face Lock: Unknown face detected (ignored — Double Security active)");
            }
            return;
        }

        lastFaceVerifiedMs = android.os.SystemClock.elapsedRealtime();
        AbuzarBus.lastBossManualVerifyMs = lastFaceVerifiedMs;
        if (live != null || AbuzarBus.isTtsBusy() || (now - lastFaceGreetMs) < 90_000L) return;
        lastFaceGreetMs = now;

        String expr = fa.expression();
        String exprLbl = fa.expressionLabel();
        main.post(() -> {
            playSafeBeep(ToneGenerator.TONE_PROP_BEEP, 110);
            try {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                if (pm != null) {
                    @SuppressWarnings("deprecation")
                    PowerManager.WakeLock wl = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE, "neuropilot:face_wake");
                    wl.acquire(7000L);
                }
            } catch (Exception ignored) {}
            try {
                Intent open = new Intent(this, AbuzarHubActivity.class);
                open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                open.putExtra(AbuzarHubActivity.EXTRA_WAKE_GREET, true);
                open.putExtra(AbuzarHubActivity.EXTRA_FACE_EXPR, "👁️ FACE LOCKED ✓ · " + exprLbl);
                startActivity(open);
            } catch (Exception ignored) {}
            AbuzarBus.log("sys", "👁️ Boss Face Verified (" + exprLbl + ") — Proactive Greeting BEFORE Hello!");
            boolean hasGem = !vault.apiKey().isBlank() || !vault.geminiBackupKey().isBlank();
            if (hasGem && AbuzarNet.isOnline(this) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                startLiveSessionWithGreeting(true, ZoyaFacePresenceEngine.buildProactiveExpressionPrompt(vault, expr));
            } else {
                String spoken = ZoyaFacePresenceEngine.buildSpokenFallbackGreeting(vault, expr);
                AbuzarBus.log("ai", spoken);
                tts.speak(spoken, null);
            }
        });
    }

    @SuppressWarnings("deprecation")
    private void triggerStarkQuantumShock() {
        playSafeBeep(ToneGenerator.TONE_PROP_BEEP2, 260);
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                PowerManager.WakeLock wl = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE, "neuropilot:stark_shock");
                wl.acquire(8000L);
            }
        } catch (Exception ignored) {}
        try {
            Intent open = new Intent(this, AbuzarHubActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            open.putExtra(AbuzarHubActivity.EXTRA_WAKE_GREET, true);
            open.putExtra(AbuzarHubActivity.EXTRA_STARK_SHOCK, true);
            startActivity(open);
        } catch (Exception ignored) {}
        AbuzarBus.log("sys", "⚡ STARK QUANTUM SHOCK MODE ACTIVATED (Back Double-Tap)!");
        String shockPrompt = "[STARK QUANTUM SHOCK DEMO MODE]: Boss just double-tapped the back of their phone to showcase your futuristic AI power! Respond immediately with epic, impressive cinematic energy as "
            + vault.activePersonaName() + " ('" + ZoyaClapWakeEngine.timePeriodGreeting() + " Boss! Quantum Core online, 64 live neural protocols armed, biometric shield locked at 100% — awaiting your command!') in 2 crisp jaw-dropping sentences.";
        boolean hasGem = !vault.apiKey().isBlank() || !vault.geminiBackupKey().isBlank();
        if (hasGem && AbuzarNet.isOnline(this) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            if (live != null) {
                if (AbuzarBus.liveActive) live.sendText(shockPrompt);
            } else {
                startLiveSessionWithGreeting(true, shockPrompt);
            }
        } else {
            String line = ZoyaClapWakeEngine.timePeriodGreeting() + " Boss! Quantum Hologram Core online — all 64 neural systems armed and ready!";
            AbuzarBus.log("ai", line);
            tts.speak(line, null);
        }
    }

    private void runArVisionXray() {
        chatExec.execute(() -> {
            if (!vision.isRunning() && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                main.post(() -> startCameraSafe(false));
                try { Thread.sleep(1350L); } catch (Exception ignored) {}
            }
            String frame = vision.latestJpegBase64();
            if (frame == null || frame.isEmpty()) {
                String err = "AR X-Ray Vision ke liye camera permission ON karein.";
                AbuzarBus.log("sys", err);
                if (live == null) tts.speak(err, null);
                return;
            }
            AbuzarBus.update(AbuzarBus.OrbState.THINK, "⚡ AR X-Ray Scanning…");
            String ask = "Perform a futuristic JARVIS AR X-Ray scan of this scene: identify every object, readable text, estimated calories if food, or code errors if screen, in 3 super-impressive concise Hinglish sentences.";
            AbuzarBrainApi.Reply rep = brainApi.generate(ask, frame, false, 360, 0.30);
            if (rep.ok()) {
                AbuzarBus.log("ai", "📸 AR X-RAY SCAN:\n" + rep.text());
                if (live == null) tts.speak(rep.text(), () -> AbuzarBus.update(currentIdleState(), "Ready"));
                else live.sendText("AR X-Ray Scan result ready — briefly announce: " + rep.text());
            } else {
                AbuzarBus.log("sys", rep.text());
                AbuzarBus.update(currentIdleState(), "Ready");
            }
        });
    }

    private void runNeetTaskAsync(String payload) {
        String safe = payload == null ? "era_pattern|||NEET 2027|||NTA 2025-2027|||10" : payload;
        String[] parts = safe.split("\\|\\|\\|", 4);
        String action = parts.length > 0 ? parts[0].trim().toLowerCase(Locale.ROOT) : "quiz";
        String topic = parts.length > 1 ? parts[1].trim() : "NEET Chemistry: Solutions";
        String diff = parts.length > 2 ? parts[2].trim() : "NTA 2025-2027 Analytical";
        int count = 10;
        if (parts.length > 3) {
            try { count = Integer.parseInt(parts[3].trim()); } catch (Exception ignored) {}
        } else {
            count = ZoyaNeet2027Engine.extractRequestedCount(topic, 10);
        }
        final int finalCount = Math.max(1, Math.min(180, count));
        chatExec.execute(() -> {
            AbuzarBus.update(AbuzarBus.OrbState.THINK, "🎯 NEET 2027 Engine working…");
            String res = executeNeetTaskSync(action, topic, diff, finalCount);
            AbuzarBus.log("ai", res);
            AbuzarBus.update(currentIdleState(), "Ready");
            if (live == null) tts.speak(res.length() > 260 ? res.substring(0, 260) : res, null);
        });
    }

    private String executeNeetTaskSync(String action, String topic, String diff, int count) {
        String a = action == null ? "quiz" : action.trim().toLowerCase(Locale.ROOT);
        int safeCount = Math.max(1, Math.min(180, count));
        if ("quiz".equals(a) || "test".equals(a) || "mcq".equals(a)) {
            return ZoyaNeet2027Engine.generateInteractiveQuiz(this, vault, brainApi, topic, diff, safeCount);
        }
        if ("flashcards".equals(a) || "flashcard".equals(a) || "cards".equals(a)) {
            return ZoyaNeet2027Engine.generateInteractiveFlashcards(this, vault, brainApi, topic, safeCount);
        }
        if ("study_guide".equals(a) || "guide".equals(a)) {
            return ZoyaNeet2027Engine.generateFormulaAndStrategyPdf(this, vault, brainApi, "study_guide", topic);
        }
        if ("era_pattern".equals(a) || "pattern".equals(a)) {
            return ZoyaNeet2027Engine.generateFormulaAndStrategyPdf(this, vault, brainApi, "era_pattern", topic);
        }
        if ("formula".equals(a)) {
            return ZoyaNeet2027Engine.generateFormulaAndStrategyPdf(this, vault, brainApi, "formula", topic);
        }
        if ("alarm_pack".equals(a)) {
            if (deviceCtrl != null) {
                deviceCtrl.setAlarmDirect(14, 0, "NEET 2027 Mock Test (2 PM NTA Slot)");
            }
            return "⏰ NEET 2027 Exam Slot Alarm (2:00 PM) set kar diya hai! Tools -> NEET 2027 PRO se baaki study alarms bhi 1-tap mein set kar sakte hain.";
        }
        return ZoyaNeet2027Engine.generateFormulaAndStrategyPdf(this, vault, brainApi, "strategy", topic);
    }

    private String handleV12BrainTool(String payload) {
        if (payload == null || payload.isBlank()) return "Empty request.";
        String[] pp = payload.split("\\|\\|\\|", 3);
        String kind = pp[0].trim();
        if ("translate".equals(kind)) {
            String lang = pp.length > 1 ? pp[1].trim() : "English";
            String txt = pp.length > 2 ? pp[2].trim() : "";
            return ZoyaTranslatorEngine.translate(this, vault, brainApi, txt, lang);
        }
        if ("neet".equals(kind)) {
            int sep = payload.indexOf("|||");
            String restPayload = sep >= 0 ? payload.substring(sep + 3) : "";
            String[] np = restPayload.split("\\|\\|\\|", 4);
            String act = np.length > 0 ? np[0].trim() : "quiz";
            String top = np.length > 1 ? np[1].trim() : "NEET 2027";
            String df = np.length > 2 ? np[2].trim() : "NTA 2025-2027 Analytical";
            int cnt = 10;
            if (np.length > 3) {
                try { cnt = Integer.parseInt(np[3].trim()); } catch (Exception ignored) {}
            } else {
                cnt = ZoyaNeet2027Engine.extractRequestedCount(top, 10);
            }
            return executeNeetTaskSync(act, top, df, cnt);
        }
        if ("creator".equals(kind)) {
            String fmt = pp.length > 1 ? pp[1].trim() : "YouTube Documentary";
            String topic = pp.length > 2 ? pp[2].trim() : "";
            return ZoyaDocumentCreatorEngine.generateCreatorPackage(this, vault, brainApi, topic, fmt);
        }
        if ("doc".equals(kind)) {
            String q = pp.length > 1 ? pp[1].trim() : "";
            return ZoyaDocumentCreatorEngine.askAboutLoadedDocument(this, vault, brainApi, q);
        }
        if ("orb".equals(kind)) {
            boolean wantOn = pp.length <= 1 || !"false".equalsIgnoreCase(pp[1].trim());
            if (!wantOn) {
                main.post(this::removeFloatingOrb);
                return "Floating Orb band kar diya hai, " + vault.bossTitle() + ".";
            }
            if (!Settings.canDrawOverlays(this)) {
                try {
                    Intent ov = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + getPackageName()));
                    ov.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(ov);
                } catch (Exception ignored) {}
                return "Overlay permission OFF hai. Maine Display over other apps ki settings khol di hai — list mein niche scroll karke NeuroPilot Zoya ko Allow ON kar dijiye, " + vault.bossTitle() + ".";
            }
            main.post(this::showFloatingOrb);
            return "Floating Orb ON kar diya hai, " + vault.bossTitle() + "! Ab ye har app ke upar float karega.";
        }
        return "Done.";
    }

    private void handleBackTapTrigger() {
        if (true) return;
        if (!alive || !vault.backTapEnabled() || enrolling) return;
        String act = vault.backTapAction();
        boolean isUtility = "stealth_privacy".equalsIgnoreCase(act) || "touch_guard".equalsIgnoreCase(act);
        if (!isUtility && (live != null || AbuzarBus.liveActive || AbuzarBus.isTtsBusy())) {
            return;
        }
        if ("stealth_privacy".equalsIgnoreCase(act)) {
            vault.setPublicUserMode(true);
            AbuzarBus.logs.clear();
            AbuzarBus.log("sys", "🔒 Back-Tap Stealth Privacy: Public Mode ON & screen cleared!");
            AbuzarBus.notifyListeners();
            return;
        }
        if ("touch_guard".equalsIgnoreCase(act)) {
            if (touchGuard != null) {
                String res = touchGuard.isArmed() ? touchGuard.disarm() : touchGuard.arm();
                if (live == null) tts.speak(res, null);
            }
            return;
        }
        if ("stark_shock".equalsIgnoreCase(act)) {
            triggerStarkQuantumShock();
            return;
        }
        if ("ar_xray".equalsIgnoreCase(act)) {
            runArVisionXray();
            return;
        }
        triggerSleepWakeWithGreeting("Phone Back Double-Tap");
    }

    private String generateAndSendPcCode(String payload) {
        String[] parts = payload == null ? new String[]{"index.html", "premium dark login page"} : payload.split("\\|\\|\\|", 2);
        String filename = parts[0].trim();
        String desc = parts.length > 1 ? parts[1].trim() : "premium dark login page";
        if (filename.isEmpty()) filename = "index.html";
        String sys = "You are an expert code generator. Return ONLY raw runnable source code for the requested file '" + filename + "' with ZERO markdown fences, ZERO backticks, and ZERO explanation.";
        AbuzarBrainApi.Reply rep = brainApi.generateWithSystem(sys, "Create complete clean code for: " + desc, null, false, 1800, 0.25, false);
        if (!rep.ok()) return "Code generate nahi ho paaya: " + rep.text();
        String cleanCode = rep.text().replaceAll("(?s)^```[a-zA-Z]*\\s*", "").replaceAll("```\\s*$", "").trim();
        ZoyaPcBridge.PcResult pr = ZoyaPcBridge.execute(this, vault, "create_code", filename + "|||" + cleanCode);
        return pr.ok() ? ("⚡ " + pr.message()) : pr.message();
    }

    private void onGestureAction(AbuzarVisionEngine.GestureAction act) {
        playSafeBeep(ToneGenerator.TONE_PROP_BEEP, 80);
        switch (act) {
            case START_LIVE, CONFIRM_NOD, SWIPE_NEXT, FINGER_ONE, FIST_OPEN_BURST, EYE_DOUBLE_BLINK -> {
                AbuzarBus.setSilentMode(false);
                if (live == null) {
                    AbuzarBus.log("sys", "⚡ Gesture Wake (" + act.name() + "): Zoya Live Voice started!");
                    startLiveSession();
                } else {
                    live.sendText("Haan Boss, bolo.");
                }
            }
            case FINGER_TWO -> {
                String mRes = commCtrl != null ? commCtrl.controlLocalPlayback("pause") : "";
                if (mRes.isEmpty()) {
                    AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                    if (am != null) {
                        long t = android.os.SystemClock.uptimeMillis();
                        am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0));
                        am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0));
                    }
                }
                AbuzarBus.log("sys", "✌️ 2-Finger Gesture: Play / Pause toggled!");
            }
            case FINGER_THREE -> {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null && am.isMusicActive()) {
                    if (commCtrl != null) commCtrl.controlLocalPlayback("next");
                    AbuzarBus.log("sys", "🤟 3-Finger Gesture: Next Track!");
                } else if (ZoyaAccessibilityService.isConnected()) {
                    String summary = ZoyaAccessibilityService.readScreenSummary();
                    AbuzarBus.log("sys", "🤟 3-Finger Gesture: Screen Read (" + summary.length() + " chars)");
                    if (live != null) live.sendText("Screen par abhi kya khula hai short mein batao.");
                } else {
                    AbuzarBus.log("sys", "🤟 3-Finger Gesture: Next / Screen Read");
                }
            }
            case FIST_CLOSE -> {
                AbuzarBus.log("sys", "✊ Closed Fist Gesture: Mute & Pause");
                tts.stop();
                if (commCtrl != null) commCtrl.controlLocalPlayback("pause");
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null && am.isMusicActive()) {
                    long t = android.os.SystemClock.uptimeMillis();
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
                }
            }
            case EYE_LONG_BLINK -> {
                if (AbuzarBus.ttsSpeaking || live != null) {
                    tts.stop();
                    if (live != null) live.stop();
                    AbuzarBus.log("sys", "👁️ Long Eye Blink: Quiet / Stop");
                } else {
                    AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                    if (am != null) {
                        long t = android.os.SystemClock.uptimeMillis();
                        am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0));
                        am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0));
                    }
                    AbuzarBus.log("sys", "👁️ Long Eye Blink: Play / Pause Media");
                }
            }
            case EYE_TRIPLE_BLINK -> {
                ZoyaAutonomousWebAgent.cancelActiveTask();
                if (live != null) live.stop();
                tts.stop();
                if (ZoyaAccessibilityService.isConnected()) ZoyaAccessibilityService.performNav("home");
                AbuzarBus.log("sys", "👁️×3 Triple Blink: Home Screen & Quiet Mode");
            }
            case STOP_ALL, PALM_HOLD, CANCEL_SHAKE, SWIPE_PREV -> {
                AbuzarBus.log("sys", "🖐️ Gesture trigger (" + act.name() + "): Quiet / Stop All");
                if (live != null) live.stop();
                tts.stop();
            }
            case SWIPE_UP -> {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
                AbuzarBus.log("sys", "Gesture UP: Volume increased");
            }
            case SWIPE_DOWN -> {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
                AbuzarBus.log("sys", "Gesture DOWN: Volume lowered");
            }
            case TOGGLE_AUDIO -> {
                boolean nextEar = !vault.isEarbudsCallMode();
                vault.setEarbudsCallMode(nextEar);
                ZoyaAudioRouter.applyMode(this, nextEar);
                String sum = ZoyaAudioRouter.currentRouteSummary(this, nextEar);
                AbuzarBus.log("sys", "Gesture: " + sum);
                AbuzarBus.notifyListeners();
            }
            case TOGGLE_WATCH -> {
                if (vision.isWatchEnabled()) vision.stopWatch(); else startWatchSafe();
            }
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        super.onStartCommand(intent, flags, startId);
        String act = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(act)) {
            vault.setAutoStart(false);
            ZoyaKeepAliveWorker.cancel(this);
            AbuzarBus.serviceRunning = false;
            try { tts.stop(); } catch (Exception ignored) {}
            try { if (live != null) live.stop(); } catch (Exception ignored) {}
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!promoteForeground()) {
            AbuzarBus.update(AbuzarBus.OrbState.IDLE, "Background mic did not start; open the app and turn it on");
            stopSelf();
            return START_NOT_STICKY;
        }
        AbuzarBus.serviceRunning = true;
        if (ACTION_ENROLL.equals(act)) {
            if (live != null) live.stop();
            stopWake();
            enrollVecs.clear();
            enrollSamples.clear();
            enrolling = true;
            AbuzarBus.enrollingVoice = true;
            AbuzarBus.enrollStep = 0;
            AbuzarBus.enrollTotal = GUIDED_ENROLL_TOTAL;
            AbuzarBus.enrollRecording = false;
            AbuzarBus.enrollMessage = "Record बटन दबाकर 3 सेकंड तक साफ बोलें (0/" + GUIDED_ENROLL_TOTAL + ")";
            muteUntil = 0L;
            AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "Voice Lock Training Ready (0/" + GUIDED_ENROLL_TOTAL + ")");
            ensureModelsLoaded();
        } else if (ACTION_RECORD_ENROLL_SAMPLE.equals(act)) {
            recordGuidedEnrollSample();
        } else if (ACTION_CANCEL_ENROLL.equals(act)) {
            enrolling = false;
            AbuzarBus.enrollingVoice = false;
            AbuzarBus.enrollRecording = false;
            enrollVecs.clear();
            enrollSamples.clear();
            AbuzarBus.update(currentIdleState(), listenMsg());
            if (voskModel != null && !wakeOn && live == null) startWake();
        } else if (ACTION_TEST_VOICE_LOCK.equals(act)) {
            runGuidedVoiceLockTest();
        } else if (ACTION_CHECK_LOCATION.equals(act)) {
            if (locationEngine != null) locationEngine.runLiveLocationCheck();
        } else if (ACTION_INCOMING_MESSAGE.equals(act)) {
            boolean earbudsReady = vault.earbudsMessageReaderEnabled() && ZoyaAudioRouter.isHeadsetConnected(this);
            if (!vault.autoStart() || (!vault.proactiveAlerts() && !earbudsReady)) {
                return START_STICKY;
            }
            String rawMsg = intent == null ? "" : intent.getStringExtra(EXTRA_TEXT);
            handleProactiveIncomingMessage(rawMsg);
        } else if (ACTION_TOGGLE_GUEST_PERM.equals(act)) {
            if (vault.isGuestPermissionActive()) {
                vault.revokeGuestPermission();
                String m = "Guest permission band kar di hai. Ab strict Boss Voice Lock ON hai.";
                AbuzarBus.log("sys", "🔒 " + m);
                tts.speak(m, null);
            } else {
                vault.grantGuestPermissionMinutes(10);
                String m = vault.bossTitle() + " ki permission se 10 minute ke liye Guest Mode ON hai.";
                AbuzarBus.log("sys", "🔓 " + m);
                tts.speak(m, null);
            }
            AbuzarBus.notifyListeners();
        } else if (ACTION_TOGGLE_SILENT.equals(act)) {
            applySilentMode(!AbuzarBus.silentModeActive, false);
        } else if (ACTION_SET_SILENT.equals(act)) {
            boolean wantSilent = intent != null && intent.getBooleanExtra(EXTRA_SILENT, true);
            boolean startLiveOnPlay = intent != null && intent.getBooleanExtra(EXTRA_START_LIVE, false);
            applySilentMode(wantSilent, startLiveOnPlay);
        } else if (ACTION_TOGGLE_LIVE.equals(act)) {
            if (live != null) {
                try { tts.stop(); } catch (Exception ignored) {}
                live.stop();
                AbuzarBus.update(AbuzarBus.OrbState.IDLE, "Standby · Say 'Wake up Zoya' or Tap Play");
            } else {
                if (AbuzarBus.silentModeActive) {
                    applySilentMode(false, false);
                }
                startLiveSession();
            }
        } else if (ACTION_TOGGLE_CAM.equals(act)) {
            if (vision.isRunning() && !vision.isFront() && !vision.isWatchEnabled() && !vision.isHandEnabled() && !vision.isEyeEnabled()) { AbuzarBus.log("sys", "Front camera on"); startCameraSafe(true); } else if (vision.isRunning()) { vision.stopCamera(); } else { AbuzarBus.log("sys", "Back camera on"); startCameraSafe(false); }
        } else if (ACTION_TOGGLE_WATCH.equals(act)) {
            if (vision.isWatchEnabled()) vision.stopWatch(); else startWatchSafe();
        } else if (ACTION_TOGGLE_HAND.equals(act)) {
            toggleHandSafe(!vision.isHandEnabled());
        } else if (ACTION_TOGGLE_EYE.equals(act)) {
            toggleEyeSafe(!vision.isEyeEnabled());
        } else if (ACTION_TOGGLE_SENSOR.equals(act)) {
            AbuzarBus.sensorActive = false;
            if (sensorTrigger != null) sensorTrigger.stop();
            AbuzarBus.notifyListeners();
        } else if (ACTION_TOGGLE_ORB.equals(act)) {
            if (orbView != null) removeFloatingOrb(); else showFloatingOrb();
        } else if (ACTION_STUDY_MODE.equals(act)) {
            if (deviceCtrl != null) deviceCtrl.activateStudyMode();
        } else if (ACTION_SLEEP_MODE.equals(act)) {
            if (deviceCtrl != null) deviceCtrl.activateSleepMode();
        } else if (ACTION_READ_INBOX.equals(act)) {
            if (secretary != null) secretary.readUnreadMessages();
        } else if (ACTION_SMART_DEVICES.equals(act)) {
            if (deviceCtrl != null) deviceCtrl.openSmartDevices(false);
        } else if (ACTION_DEEP_RESEARCH.equals(act)) {
            String topic = intent == null ? null : intent.getStringExtra(EXTRA_TEXT);
            if (deepResearch != null && topic != null && !topic.isBlank()) deepResearch.runResearch(topic);
        } else if (ACTION_WEB_AGENT.equals(act)) {
            String goal = intent == null ? null : intent.getStringExtra(EXTRA_TEXT);
            if (webAgent != null && goal != null && !goal.isBlank()) {
                String res = webAgent.startTaskAsync(goal, "", "auto");
                AbuzarBus.log("ai", res);
            }
        } else if (ACTION_NEET_TASK.equals(act)) {
            String payload = intent == null ? "" : intent.getStringExtra(EXTRA_TEXT);
            runNeetTaskAsync(payload);
        } else if (ACTION_MORNING_BRIEF.equals(act)) {
            if (briefing != null) briefing.runBriefing();
        } else if (ACTION_SCAN_COPY.equals(act)) {
            if (visionAssistant != null) visionAssistant.scanAndCopyText();
        } else if (ACTION_SOS.equals(act)) {
            if (navSos != null) navSos.triggerSos();
        } else if (ACTION_REFRESH_ORB.equals(act)) {
            if (orbView != null) orbView.setTheme(vault.orbTheme());
        } else if (ACTION_SET_AUDIO_MODE.equals(act)) {
            String md = intent == null ? "speaker" : intent.getStringExtra(EXTRA_TEXT);
            boolean ear = "earbuds".equalsIgnoreCase(md);
            vault.setEarbudsCallMode(ear);
            ZoyaAudioRouter.applyMode(this, ear);
            String msg = ZoyaAudioRouter.currentRouteSummary(this, ear);
            AbuzarBus.log("sys", msg);
            AbuzarBus.notifyListeners();
            if (live == null) tts.speak(ear ? "Earbuds calling mode on ho gaya hai, " + vault.activeSpeakerName() + "." : "Direct speaker mode on ho gaya hai, " + vault.activeSpeakerName() + ".", null);
        } else if (ACTION_TOGGLE_AUTO_ANSWER.equals(act)) {
            if (callAssistant != null) callAssistant.toggleAutoAnswer();
            AbuzarBus.notifyListeners();
        } else if (ACTION_INCOMING_CALL.equals(act)) {
            String caller = intent == null ? "" : intent.getStringExtra(EXTRA_TEXT);
            if (callAssistant != null) callAssistant.onIncomingRing(caller);
        } else if (ACTION_CALL_ENDED.equals(act)) {
            String st = intent == null ? "" : intent.getStringExtra(EXTRA_TEXT);
            stopCallDecisionListen();
            if (callAssistant != null) callAssistant.onCallStateEnded(st);
            if ("OFFHOOK".equalsIgnoreCase(st)) {
                if (ZoyaCallDelegateEngine.isActive()) {
                    ZoyaCallDelegateEngine.boostLoudspeaker(this);
                    if (!ZoyaCallDelegateEngine.wasMessageSpoken()) {
                        final String scriptNow = ZoyaCallDelegateEngine.buildDirectSpokenScript(vault);
                        main.postDelayed(() -> deliverCallDelegateSpeechOnce(scriptNow), 6800L);
                    }
                } else {
                    try { if (tts != null) tts.stop(); } catch (Exception ignored) {}
                    if (live != null) {
                        AbuzarBus.log("sys", "📞 Phone call active — Live mic paused for crystal-clear call audio.");
                        try { live.stop(); } catch (Exception ignored) {}
                    }
                }
            }
            if ("IDLE".equalsIgnoreCase(st)) {
                if (ZoyaCallDelegateEngine.isActive()) {
                    String who = ZoyaCallDelegateEngine.targetName();
                    ZoyaCallDelegateEngine.clear();
                    ZoyaAudioRouter.restoreNormal(this);
                    AbuzarBus.log("sys", "📞 Call with " + who + " ended. Audio normal mode restored.");
                    if (live != null && AbuzarBus.liveActive) {
                        live.sendText("The phone call with " + who + " has ended. Briefly confirm to Boss.");
                    }
                }
                if (alive && live == null && !wakeOn && !AbuzarBus.silentModeActive) {
                    main.postDelayed(() -> { if (alive && live == null && !wakeOn) startWake(); }, 1200L);
                }
            }
        } else if (ACTION_PREVIEW_VOICE.equals(act)) {
            if (live != null) live.stop();
            stopWake();
            String payload = intent == null ? "" : intent.getStringExtra(EXTRA_TEXT);
            if (payload != null && !payload.isBlank()) {
                String[] p = payload.split("\\|\\|", 2);
                tts.previewVoice(p[0].trim(), p.length > 1 ? p[1].trim() : "");
            }
        } else if (ACTION_PREVIEW_ELEVENLABS.equals(act)) {
            if (live != null) live.stop();
            stopWake();
            String payload = intent == null ? "" : intent.getStringExtra(EXTRA_TEXT);
            if (payload != null && !payload.isBlank()) {
                String[] p = payload.split("\\|\\|", 2);
                tts.previewElevenLabsVoice(p[0].trim(), p.length > 1 ? p[1].trim() : p[0].trim());
            }
        } else if (ACTION_YT_STATS.equals(act)) {
            String ch = intent == null ? "" : intent.getStringExtra(EXTRA_TEXT);
            new Thread(() -> {
                String rep = ZoyaProAgentEngine.fetchYouTubeChannelStats(this, vault, ch);
                AbuzarBus.log("ai", "📺 " + rep);
                if (live == null) tts.speak(rep, null);
            }).start();
        } else if (ACTION_PRO_BRIEF.equals(act)) {
            new Thread(() -> {
                String res = ZoyaProAgentEngine.listUpcomingMeetings(this, 7);
                AbuzarBus.log("ai", res);
                if (live == null) tts.speak(res, null);
            }).start();
        } else if (ACTION_RUN_MACRO.equals(act)) {
            String mName = intent == null ? "morning_brief" : intent.getStringExtra(EXTRA_TEXT);
            chatExec.execute(() -> {
                String res = ZoyaMacroEngine.executeMacro(
                    this, vault, deviceCtrl, navSos,
                    on -> vision.setFlashlight(on),
                    this::addPersistentTimer,
                    mName
                );
                AbuzarBus.log("ai", res);
                if (live == null) tts.speak(res, null);
            });
        } else if (ACTION_PC_CMD.equals(act)) {
            String payload = intent == null ? "stats||" : intent.getStringExtra(EXTRA_TEXT);
            String[] pp = payload == null ? new String[]{"stats", ""} : payload.split("\\|\\|", 2);
            String pcAct = pp[0].trim();
            String pcTgt = pp.length > 1 ? pp[1].trim() : "";
            chatExec.execute(() -> {
                ZoyaPcBridge.PcResult pr = ZoyaPcBridge.execute(this, vault, pcAct, pcTgt);
                AbuzarBus.log("ai", "💻 " + pr.message());
                if (pr.ok() && !pr.screenshotB64().isEmpty()) {
                    AbuzarBrainApi.Reply visRep = brainApi.generate("Is Windows laptop screenshot ko dekho aur 2 lines mein batao screen par kya khula hai.", pr.screenshotB64(), false, 220, 0.4);
                    if (visRep.ok()) {
                        AbuzarBus.log("ai", "🖥️ " + visRep.text());
                        if (live == null) tts.speak(visRep.text(), null);
                        return;
                    }
                }
                if (live == null) tts.speak(pr.message(), null);
            });
        } else if (ACTION_GMAIL_READ.equals(act)) {
            chatExec.execute(() -> {
                String rep = ZoyaGmailVoiceBridge.readInboxSummary(this, false);
                AbuzarBus.log("ai", "📧 " + rep);
                if (live == null) tts.speak(rep, null);
            });
        } else if (ACTION_TV_CMD.equals(act)) {
            String payload = intent == null ? "discover||" : intent.getStringExtra(EXTRA_TEXT);
            String[] pp = payload == null ? new String[]{"discover", ""} : payload.split("\\|\\|", 2);
            String tvAct = pp[0].trim();
            String tvTgt = pp.length > 1 ? pp[1].trim() : "";
            chatExec.execute(() -> {
                String res = ZoyaSmartTvEngine.sendTvCommand(this, vault, tvAct, tvTgt);
                AbuzarBus.log("ai", res);
                if (live == null) tts.speak(res, null);
            });
        } else if (ACTION_READ_TV_CAMERA.equals(act)) {
            String q = intent == null ? "" : intent.getStringExtra(EXTRA_TEXT);
            String ask = (q == null || q.isBlank())
                ? "Is TV screen ko 9 zones mein padho: kya khula hai, Search button kidhar hai, chaaro corners mein kya likha hai, aur konsa button select hai?"
                : q.trim();
            chatExec.execute(() -> {
                if (!vision.isRunning() && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    main.post(() -> startCameraSafe(false));
                    try { Thread.sleep(1300L); } catch (Exception ignored) {}
                }
                String frame = vision.latestJpegBase64();
                if (frame == null || frame.isEmpty()) {
                    String err = "Back camera se TV screen capture nahi ho paayi. Camera permission check karein aur phone ko TV ki taraf point karein.";
                    AbuzarBus.log("sys", err);
                    if (live == null) tts.speak(err, null);
                    return;
                }
                AbuzarBus.update(AbuzarBus.OrbState.THINK, "Reading TV Screen…");
                AbuzarBrainApi.Reply rep = brainApi.generate(ask, frame, false, 450, 0.30);
                if (rep.ok()) {
                    AbuzarBus.log("ai", "📺 TV SCREEN READ:\n" + rep.text());
                    if (live != null && AbuzarBus.liveActive) {
                        AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "Listening…");
                        live.sendText("Home TV Screen Analysis ready — briefly tell the user: " + rep.text());
                    } else {
                        tts.speak(rep.text(), () -> AbuzarBus.update(currentIdleState(), "Ready"));
                    }
                } else {
                    AbuzarBus.log("sys", rep.text());
                    AbuzarBus.update(currentIdleState(), "Ready");
                }
            });
        } else if (ACTION_TOGGLE_TOUCH_GUARD.equals(act)) {
            if (touchGuard != null) {
                String res = touchGuard.isArmed() ? touchGuard.disarm() : touchGuard.arm();
                if (live == null) tts.speak(res, null);
            }
        } else if (ACTION_TEST_INTRUDER_CAPTURE.equals(act)) {
            runOwnerAwareDualCameraIntruderCheck(true);
        } else if (ACTION_CALL_DELEGATE.equals(act)) {
            String pl = intent == null ? "" : intent.getStringExtra(EXTRA_TEXT);
            String[] pp = pl == null ? new String[]{"", ""} : pl.split("\\|\\|", 2);
            String who = pp[0].trim();
            String purpose = pp.length > 1 ? pp[1].trim() : "";
            try { if (live != null) live.stop(); } catch (Exception ignored) {}
            try { stopWake(); } catch (Exception ignored) {}
            try { if (tts != null) tts.stop(); } catch (Exception ignored) {}

            String res = ZoyaCallDelegateEngine.startCallDelegate(this, vault, commCtrl, who, purpose);
            if (!ZoyaCallDelegateEngine.isActive()) {
                AbuzarBus.log("ai", res);
                tts.speak(res, null);
            } else {
                final String spokenScript = ZoyaCallDelegateEngine.buildDirectSpokenScript(vault);
                main.postDelayed(() -> deliverCallDelegateSpeechOnce(spokenScript), 9500L);
            }
        } else if (ACTION_CALORIE_SCAN.equals(act)) {
            chatExec.execute(() -> {
                if (!vision.isRunning() && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    main.post(() -> startCameraSafe(false));
                    try { Thread.sleep(1300L); } catch (Exception ignored) {}
                }
                String frame = vision.latestJpegBase64();
                if (frame == null || frame.isEmpty()) {
                    String err = "Back camera se food capture nahi ho paaya. Food ko camera ke saamne rakh kar try karein.";
                    AbuzarBus.log("sys", err);
                    if (live == null) tts.speak(err, null);
                    return;
                }
                AbuzarBus.update(AbuzarBus.OrbState.THINK, "Scanning Calories…");
                int curTot = ZoyaCalorieTracker.todayTotal(vault);
                String ask = "Identify the food item in this photo. Reply in EXACT format: FOOD: <name> | KCAL: <integer number> | NOTE: <1 short sentence mentioning new daily total after adding to existing " + curTot + " kcal>.";
                AbuzarBrainApi.Reply rep = brainApi.generate(ask, frame, false, 200, 0.25);
                if (rep.ok()) {
                    String txt = rep.text();
                    String food = "Food item";
                    int kcal = 0;
                    java.util.regex.Matcher mf = java.util.regex.Pattern.compile("FOOD:\\s*([^|\\n]+)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(txt);
                    if (mf.find()) food = mf.group(1).trim();
                    java.util.regex.Matcher mk = java.util.regex.Pattern.compile("KCAL:\\s*(\\d+)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(txt);
                    if (mk.find()) {
                        try { kcal = Integer.parseInt(mk.group(1)); } catch (Exception ignored) {}
                    }
                    String logMsg = kcal > 0 ? ZoyaCalorieTracker.logFoodCalories(this, vault, food, kcal) : txt;
                    AbuzarBus.log("ai", "🍎 " + txt + "\n" + logMsg);
                    if (live == null) tts.speak(logMsg, () -> AbuzarBus.update(currentIdleState(), "Ready"));
                } else {
                    AbuzarBus.log("sys", rep.text());
                    AbuzarBus.update(currentIdleState(), "Ready");
                }
            });
        } else if (ACTION_PC_GEN_CODE.equals(act)) {
            String pl = intent == null ? "index.html|||premium dark login page" : intent.getStringExtra(EXTRA_TEXT);
            chatExec.execute(() -> {
                AbuzarBus.update(AbuzarBus.OrbState.THINK, "Generating Code for PC…");
                String res = generateAndSendPcCode(pl);
                AbuzarBus.log("ai", res);
                if (live == null) tts.speak(res, () -> AbuzarBus.update(currentIdleState(), "Ready"));
            });
        } else if (ACTION_TEST_WAKE_GREET.equals(act)) {
            triggerSleepWakeWithGreeting("Double-Clap Greeting Test");
        } else if (ACTION_DEEP_KNOWLEDGE.equals(act)) {
            String pl = intent == null ? "quran_hadith|||Surah Al-Mulk" : intent.getStringExtra(EXTRA_TEXT);
            String[] pp = pl == null ? new String[]{"quran_hadith", ""} : pl.split("\\|\\|\\|", 2);
            String dom = pp[0].trim();
            String q = pp.length > 1 ? pp[1].trim() : "";
            chatExec.execute(() -> {
                AbuzarBus.update(AbuzarBus.OrbState.THINK, "Researching " + dom + "…");
                String res = ZoyaKnowledgeCore.runDeepKnowledgeQuery(this, vault, brainApi, dom, q);
                if (live == null) tts.speak(res, () -> AbuzarBus.update(currentIdleState(), "Ready"));
                else AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "Listening…");
            });
        } else if (ACTION_TOGGLE_FACE_SENTRY.equals(act)) {
            boolean nxt = !vision.isFaceSentryEnabled();
            if (nxt && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                AbuzarBus.log("sys", "⚠️ Face Sentry ke liye Camera permission allow karein.");
            } else if (nxt && !vault.hasFacePrint()) {
                synchronized (faceEnrollSamples) { faceEnrollSamples.clear(); }
                lastFaceSampleMs = 0L;
                vision.setFaceEnrollMode(this, true);
                String msg = "📸 Pehle aapka Boss Face Lock scan ho raha hai — front camera ki taraf 2 second dekhiye, uske baad Face Sentry apne aap ON ho jayega.";
                AbuzarBus.log("ai", msg);
                if (live == null) tts.speak(msg, null);
            } else {
                vault.setFaceSentryEnabled(nxt);
                vision.setFaceSentry(this, nxt);
                String msg = nxt
                    ? "👁️ Boss Face-Lock Sentry ON! Phone ke saamne aate hi aapka face & expression scan hoga aur hello se pehle wish milegi."
                    : "👁️ Face-Lock Sentry OFF.";
                AbuzarBus.log("ai", msg);
                if (live == null) tts.speak(msg, null);
            }
        } else if (ACTION_ENROLL_FACE.equals(act)) {
            if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                AbuzarBus.log("sys", "⚠️ Face Lock enroll karne ke liye Camera permission allow karein.");
            } else {
                synchronized (faceEnrollSamples) { faceEnrollSamples.clear(); }
                vision.setFaceEnrollMode(this, true);
                String msg = "📸 Front camera ki taraf 3 second dekhiye Boss — main aapke face ke 16 biometric points lock kar rahi hoon.";
                AbuzarBus.log("ai", msg);
                if (live == null) tts.speak(msg, null);
            }
        } else if (ACTION_STARK_SHOCK.equals(act)) {
            triggerStarkQuantumShock();
        } else if (ACTION_AR_XRAY.equals(act)) {
            runArVisionXray();
        } else if (ACTION_DEEN_PRAYER.equals(act)) {
            String sched = ZoyaDeenIbadahEngine.formatFullSchedule(vault.savedLat(), vault.savedLon(), vault.hanafiAsr());
            AbuzarBus.log("ai", sched);
            if (live == null) tts.speak(sched, null);
        } else if (ACTION_DEEN_AZKAAR.equals(act)) {
            String per = intent == null ? "" : intent.getStringExtra(EXTRA_TEXT);
            String az = ZoyaDeenIbadahEngine.masnoonAzkaar(per);
            AbuzarBus.log("ai", az);
            if (live == null) tts.speak(az, null);
        } else if (ACTION_CREATOR_STUDIO.equals(act)) {
            String pl = intent == null ? "YouTube Documentary|||Mysteries of Black Holes" : intent.getStringExtra(EXTRA_TEXT);
            String[] pp = pl == null ? new String[]{"YouTube Documentary", "Space"} : pl.split("\\|\\|\\|", 2);
            chatExec.execute(() -> {
                AbuzarBus.update(AbuzarBus.OrbState.THINK, "🎬 Writing Viral Script…");
                String res = ZoyaDocumentCreatorEngine.generateCreatorPackage(this, vault, brainApi, pp.length > 1 ? pp[1].trim() : "", pp[0].trim());
                if (live == null) tts.speak(res, () -> AbuzarBus.update(currentIdleState(), "Ready"));
            });
        } else if (ACTION_DOC_ASK.equals(act)) {
            String q = intent == null ? "" : intent.getStringExtra(EXTRA_TEXT);
            chatExec.execute(() -> {
                AbuzarBus.update(AbuzarBus.OrbState.THINK, "📄 Analyzing Document…");
                String res = ZoyaDocumentCreatorEngine.askAboutLoadedDocument(this, vault, brainApi, q);
                if (live == null) tts.speak(res, () -> AbuzarBus.update(currentIdleState(), "Ready"));
            });
        } else if (ACTION_TRANSLATE.equals(act)) {
            String pl = intent == null ? "English|||Namaste" : intent.getStringExtra(EXTRA_TEXT);
            String[] pp = pl == null ? new String[]{"English", ""} : pl.split("\\|\\|\\|", 2);
            chatExec.execute(() -> {
                AbuzarBus.update(AbuzarBus.OrbState.THINK, "🌐 Translating…");
                String res = ZoyaTranslatorEngine.translate(this, vault, brainApi, pp.length > 1 ? pp[1].trim() : "", pp[0].trim());
                if (live == null) tts.speak(res, () -> AbuzarBus.update(currentIdleState(), "Ready"));
            });
        } else if (ACTION_LANG_COACH.equals(act)) {
            String lang = intent == null ? "German A1" : intent.getStringExtra(EXTRA_TEXT);
            chatExec.execute(() -> {
                AbuzarBus.update(AbuzarBus.OrbState.THINK, "🎓 Preparing Lesson…");
                String res = ZoyaTranslatorEngine.dailyLanguageLesson(this, vault, brainApi, lang);
                if (live == null) tts.speak(res, () -> AbuzarBus.update(currentIdleState(), "Ready"));
            });
        } else if (ACTION_LECTURE_SUM.equals(act)) {
            String txt = intent == null ? "" : intent.getStringExtra(EXTRA_TEXT);
            chatExec.execute(() -> {
                AbuzarBus.update(AbuzarBus.OrbState.THINK, "📝 Summarizing Notes…");
                String res = ZoyaDocumentCreatorEngine.summarizeLecture(this, vault, brainApi, txt);
                if (live == null) tts.speak(res, () -> AbuzarBus.update(currentIdleState(), "Ready"));
            });
        } else if (ACTION_UPI_PAY.equals(act)) {
            String pl = intent == null ? "" : intent.getStringExtra(EXTRA_TEXT);
            String[] pp = pl == null ? new String[]{"", "0", "", ""} : pl.split("\\|\\|\\|", 4);
            String rec = pp.length > 0 ? pp[0].trim() : "";
            double amt = 0.0;
            try { amt = Double.parseDouble(pp.length > 1 ? pp[1].trim() : "0"); } catch (Exception ignored) {}
            String upiId = pp.length > 2 ? pp[2].trim() : "";
            String appN = pp.length > 3 ? pp[3].trim() : vault.preferredUpiApp();
            String res = ZoyaPaymentEngine.startUpiPayment(this, vault, commCtrl, rec, amt, upiId, appN, "Paid via Zoya");
            AbuzarBus.log("ai", res);
            if (live == null) tts.speak(res, null);
        } else if (ACTION_STOP_PREVIEW.equals(act)) {
            tts.stop();
            AbuzarBus.voicePreviewPlaying = false;
            AbuzarBus.voicePreviewStatus = "⏹ Preview stopped";
            AbuzarBus.notifyListeners();
        } else if (ACTION_SWITCH_PERSONA.equals(act)) {
            String rawPid = intent == null ? "zoya" : intent.getStringExtra(EXTRA_TEXT);
            applyPersonaAndRestartIfLive(rawPid);
        } else if (ACTION_MODE_CHANGED.equals(act)) {
            tts.stop();
            if (brainApi != null) brainApi.clearHistory();
            boolean wasLive = live != null;
            if (live != null) {
                AbuzarLiveSession old = live;
                live = null;
                old.stop();
            }
            boolean nowPrivate = !vault.isPublicUserMode();
            if (nowPrivate) AbuzarBus.lastBossManualVerifyMs = android.os.SystemClock.elapsedRealtime();
            if (wasLive) {
                main.postDelayed(() -> {
                    if (alive && live == null) startLiveSession(nowPrivate);
                }, 450L);
            }
        } else if (ACTION_TEST_VOICE.equals(act)) {
            tts.speakWithStyle("Hello " + vault.activeSpeakerName() + "... Main " + vault.activePersonaName() + " hoon. Aapki " + vault.activeVoiceProviderLabel() + " voice bilkul taiyaar hai.", vault.ttsStyle(), null);
        } else if (ACTION_ASK_TEXT.equals(act)) {
            String txt = intent.getStringExtra(EXTRA_TEXT);
            String img = intent.getStringExtra(EXTRA_IMAGE_B64);
            if (txt != null && !txt.isBlank()) handleTextInput(txt.trim(), img);
        } else {
            vault.setAutoStart(true);
            ZoyaKeepAliveWorker.schedule(this);
            AbuzarBus.sensorActive = false;
            if (vault.faceSentryEnabled() && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                vision.setFaceSentry(this, true);
            }
            if (vault.voiceWakeEnabled() && !wakeOn && live == null) {
                startWake();
            }
            ensureModelsLoaded();
        }
        return START_STICKY;
    }

    private Notification buildControlNotification(String ch) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, AbuzarHubActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent talkPi = PendingIntent.getService(this, 2, new Intent(this, AbuzarBackgroundService.class).setAction(ACTION_TOGGLE_LIVE), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent silentPi = PendingIntent.getService(this, 3, new Intent(this, AbuzarBackgroundService.class).setAction(ACTION_TOGGLE_SILENT), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stopPi = PendingIntent.getService(this, 1, new Intent(this, AbuzarBackgroundService.class).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        boolean sil = AbuzarBus.silentModeActive;
        boolean liveOn = AbuzarBus.liveActive;
        String title = sil ? "NeuroPilot Zoya · Silent Mode" : (liveOn ? "NeuroPilot Zoya · Live Listening" : "NeuroPilot Zoya is active");
        boolean wakeReady = voskModel != null && wakeOn && vault != null && vault.voiceWakeEnabled();
        String body = sil
            ? "Muted · Tap Unmute or Talk anytime"
            : (liveOn
                ? "Live voice active · Tap End Talk or Silent"
                : (wakeReady
                    ? "Wake Ready ✓ · Say \"Wake up Zoya\" / \"Hello Zoya\""
                    : (loadingModel
                        ? "Loading offline wake-word model… (Tap Talk anytime)"
                        : (vault != null && !vault.voiceWakeEnabled()
                            ? "Voice Wake OFF (Tools -> WAKE UP ZOYA) · Tap Talk"
                            : "Standby · Tap Talk or wait for Wake model"))));

        return new Notification.Builder(this, ch)
            .setContentTitle(title)
            .setContentText(body)
            .setSmallIcon(R.drawable.pilot_icon)
            .setContentIntent(open)
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_btn_speak_now, liveOn ? "End Talk" : "Talk", talkPi).build())
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_lock_silent_mode, sil ? "Unmute" : "Silent", silentPi).build())
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPi).build())
            .setOngoing(true)
            .build();
    }

    private void refreshControlNotification() {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null && AbuzarBus.serviceRunning) {
                nm.notify(401, buildControlNotification("neuropilot_abuzar_v4"));
            }
        } catch (Throwable ignored) {}
    }

    private void postAccessibilityWatchdogNotification(String msg) {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm == null) return;
            String ch = "neuropilot_watchdog_v1578";
            nm.createNotificationChannel(new NotificationChannel(ch, "Zoya Watchdog Alerts", NotificationManager.IMPORTANCE_DEFAULT));
            Intent accIntent = new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(this, 409, accIntent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n = new Notification.Builder(this, ch)
                .setContentTitle("⚠️ Zoya Android Control Turned OFF by Phone")
                .setContentText(msg)
                .setStyle(new Notification.BigTextStyle().bigText(msg))
                .setSmallIcon(R.drawable.pilot_icon)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
            nm.notify(409, n);
        } catch (Throwable ignored) {}
    }

    private boolean promoteForeground() {
        try {
            String ch = "neuropilot_abuzar_v4";
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.createNotificationChannel(new NotificationChannel(ch, "NeuroPilot Abuzar v4.3", NotificationManager.IMPORTANCE_LOW));
            }
            Notification n = buildControlNotification(ch);
            if (Build.VERSION.SDK_INT >= 30) {
                int type = 0;
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
                }
                if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
                }
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
                }
                if (type != 0) startForeground(401, n, type);
                else startForeground(401, n);
            } else {
                startForeground(401, n);
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void startCameraSafe(boolean front) {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            AbuzarBus.log("sys", "Please grant camera permission first.");
            return;
        }
        promoteForeground();
        vision.startCamera(this, front);
    }

    private void startWatchSafe() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            AbuzarBus.log("sys", "Camera permission is required for watch mode.");
            return;
        }
        promoteForeground();
        vision.startWatch(this);
    }

    private void toggleHandSafe(boolean enable) {
        if (enable && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            AbuzarBus.log("sys", "Camera permission is required for hand gestures.");
            return;
        }
        promoteForeground();
        vision.setHandGestures(this, enable);
    }

    private void toggleEyeSafe(boolean enable) {
        if (enable && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            AbuzarBus.log("sys", "Camera permission is required for eye and head movement.");
            return;
        }
        promoteForeground();
        vision.setEyeGestures(this, enable);
    }

    private void ensureModelsLoaded() {
        if ((voskModel != null && spkModel != null) || loadingModel) return;
        loadingModel = true;
        new Thread(() -> {
            int tries = 0;
            while (alive && voskModel == null && tries < 3) {
                try {
                    File hiDir = ensureZip(
                        "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
                        "vosk-model-small-en-us-0.15",
                        "English model download",
                        "40"
                    );
                    if (!alive) { loadingModel = false; return; }
                    LibVosk.setLogLevel(LogLevel.WARNINGS);
                    try {
                        voskModel = new Model(hiDir.getAbsolutePath());
                    } catch (Exception bad) {
                        deleteRecursive(hiDir);
                        throw bad;
                    }
                    if (!enrolling) main.post(() -> { if (live == null) { stopWake(); startWake(); } refreshControlNotification(); });
                } catch (Exception e) {
                    tries++;
                    AbuzarBus.update(AbuzarBus.OrbState.IDLE, "Model error (" + tries + "/3): " + e.getMessage());
                    try { Thread.sleep(3000L); } catch (Exception ignored) {}
                }
            }
            if (alive && voskModel == null) {
                AbuzarBus.log("sys", "Wake-word model could not be loaded. Check internet and reopen the app. You can still tap Live to talk.");
            }
            int spkTries = 0;
            while (alive && spkModel == null && spkTries < 3) {
                try {
                    File spkDir = ensureZip(
                        "https://alphacephei.com/vosk/models/vosk-model-spk-0.4.zip",
                        "vosk-model-spk-0.4",
                        "Voice-lock model",
                        "13"
                    );
                    if (!alive) { loadingModel = false; return; }
                    try {
                        spkModel = new SpeakerModel(spkDir.getAbsolutePath());
                    } catch (Exception bad) {
                        deleteRecursive(spkDir);
                        throw bad;
                    }
                    if (live == null && !enrolling) AbuzarBus.update(currentIdleState(), listenMsg());
                } catch (Exception e) {
                    spkTries++;
                    if (spkTries >= 3) {
                        AbuzarBus.log("sys", "Vosk speaker model unavailable — Offline Acoustic Voice Lock active.");
                    } else {
                        try { Thread.sleep(2500L); } catch (Exception ignored) {}
                    }
                }
            }
            loadingModel = false;
        }).start();
    }

    private static boolean modelDirOk(File dir, String name) {
        if (dir == null || !dir.isDirectory()) return false;
        String[] kids = dir.list();
        if (kids == null || kids.length == 0) return false;
        if (name.startsWith("vosk-model-small-en")) {
            File mdl = new File(dir, "am/final.mdl");
            return mdl.isFile() && mdl.length() > 100000L && new File(dir, "conf/model.conf").isFile();
        }
        if (name.startsWith("vosk-model-spk")) {
            File ext = new File(dir, "final.ext.raw");
            return ext.isFile() && ext.length() > 100000L;
        }
        return true;
    }

    private File ensureZip(String urlStr, String name, String label, String approxMb) throws Exception {
        File dir = new File(getFilesDir(), "vosk/" + name);
        if (modelDirOk(dir, name)) return dir;
        deleteRecursive(dir); // half-finished or damaged copy: start fresh
        File tmp = new File(getFilesDir(), "vosk_tmp_" + name);
        File zipFile = new File(getFilesDir(), "vosk_dl_" + name + ".zip");
        deleteRecursive(tmp);
        zipFile.delete();
        tmp.mkdirs();

        // Step 1: download the whole zip to a file and check its size
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(30000);
        final long[] lastMb = {-1L};
        try {
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException(label + ": server answered " + code);
            long expect = conn.getContentLengthLong();
            long got = 0L;
            try (InputStream src = new BufferedInputStream(conn.getInputStream());
                 FileOutputStream out = new FileOutputStream(zipFile)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = src.read(buf)) != -1) {
                    out.write(buf, 0, n);
                    got += n;
                    long mb = got / 1048576L;
                    if (mb != lastMb[0]) {
                        lastMb[0] = mb;
                        AbuzarBus.update(AbuzarBus.OrbState.THINK, label + ": " + mb + " MB / ~" + approxMb + " MB");
                    }
                }
            }
            if (expect > 0 && got != expect) {
                throw new IOException(label + " incomplete (" + got + " of " + expect + " bytes)");
            }
        } finally {
            conn.disconnect();
        }

        // Step 2: unzip from the finished file (ZipFile also checks the zip is complete)
        String tmpCanonical = tmp.getCanonicalPath();
        try (ZipFile zf = new ZipFile(zipFile)) {
            Enumeration<? extends ZipEntry> en = zf.entries();
            byte[] buf = new byte[16384];
            while (en.hasMoreElements()) {
                ZipEntry entry = en.nextElement();
                File f = new File(tmp, entry.getName());
                if (!f.getCanonicalPath().startsWith(tmpCanonical)) throw new SecurityException("bad zip");
                if (entry.isDirectory()) {
                    f.mkdirs();
                    continue;
                }
                File parent = f.getParentFile();
                if (parent != null) parent.mkdirs();
                try (InputStream in = zf.getInputStream(entry); FileOutputStream out = new FileOutputStream(f)) {
                    int n;
                    while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                }
            }
        } finally {
            zipFile.delete();
        }

        // Step 3: check the files are really there before using them
        File extracted = new File(tmp, name);
        if (!modelDirOk(extracted, name)) {
            deleteRecursive(tmp);
            throw new IllegalStateException(label + ": files missing after unzip");
        }
        new File(getFilesDir(), "vosk").mkdirs();
        deleteRecursive(dir);
        if (!extracted.renameTo(dir)) throw new IllegalStateException("model move failed");
        deleteRecursive(tmp);
        return dir;
    }

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteRecursive(k);
        f.delete();
    }

    private AbuzarBus.OrbState currentIdleState() {
        if (vision.isWatchEnabled()) return AbuzarBus.OrbState.WATCH;
        if (vision.isHandEnabled() || vision.isEyeEnabled()) return AbuzarBus.OrbState.GESTURE;
        return AbuzarBus.OrbState.IDLE;
    }

    private String listenMsg() {
        if (vault != null && !vault.voiceWakeEnabled()) {
            return "🌙 Sleep Mode · Double-Clap to Open";
        }
        return vault.hasVoicePrint()
            ? "Listening (voice lock): say \"Wake up Zoya\""
            : "Listening: say \"Wake up Zoya\" / \"Hey Zoya\"";
    }

    private void putRing(short[] b, int n) {
        for (int i = 0; i < n; i++) ring[(int) ((ringPos + i) % ring.length)] = b[i];
        ringPos += n;
    }

    private short[] lastSamples(int count) {
        int c = (int) Math.min((long) count, ringPos);
        short[] out = new short[c];
        long start = ringPos - c;
        for (int i = 0; i < c; i++) out[i] = ring[(int) ((start + i) % ring.length)];
        return out;
    }

    private static float[] normalize(float[] v) {
        double s = 0.0;
        for (float x : v) s += x * x;
        float n = (float) Math.sqrt(s);
        if (n == 0f) return v;
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) out[i] = v[i] / n;
        return out;
    }

    private static double cosineDist(float[] a, float[] b) {
        if (a.length != b.length) return 2.0;
        double d = 0.0;
        for (int i = 0; i < a.length; i++) d += a[i] * b[i];
        return 1.0 - d;
    }

    private float[] extractVoiceVector(short[] samples) {
        Model m = voskModel;
        SpeakerModel s = spkModel;
        if (m == null || s == null || samples.length < 16000) return null;
        Recognizer sr = null;
        try {
            sr = new Recognizer(m, 16000f, s);
            sr.acceptWaveForm(samples, samples.length);
            JSONObject j = new JSONObject(sr.getFinalResult());
            JSONArray a = j.optJSONArray("spk");
            if (a == null || a.length() == 0) return null;
            float[] vec = new float[a.length()];
            for (int i = 0; i < a.length(); i++) vec[i] = (float) a.getDouble(i);
            return vec;
        } catch (Exception e) {
            return null;
        } finally {
            try { if (sr != null) sr.close(); } catch (Exception ignored) {}
        }
    }

    private void acquireStandbyWakeLock() {
        try {
            if (standbyWakeLock != null && standbyWakeLock.isHeld()) return;
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                standbyWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "neuropilot:clap_standby");
                standbyWakeLock.acquire(4 * 60 * 60 * 1000L);
            }
        } catch (Exception ignored) {}
    }

    private void releaseStandbyWakeLock() {
        try {
            if (standbyWakeLock != null && standbyWakeLock.isHeld()) standbyWakeLock.release();
        } catch (Exception ignored) {}
        standbyWakeLock = null;
    }

    private void onAskBossCallDecision(String callerName) {
        if (!alive || callAssistant == null || !callAssistant.isRinging()) return;
        if (live != null && AbuzarBus.liveActive) {
            AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "📞 Call: " + callerName + " · Boliye 'Zoya call uthao' / 'cut'");
            return;
        }
        startCallDecisionListen();
    }

    private void deliverCallDelegateSpeechOnce(String spokenScript) {
        if (!alive || !ZoyaCallDelegateEngine.isActive() || ZoyaCallDelegateEngine.wasMessageSpoken()) return;
        ZoyaCallDelegateEngine.markMessageSpoken();
        ZoyaCallDelegateEngine.boostLoudspeaker(this);
        AbuzarBus.log("ai", "📞 [Call Delegate Loudspeaker]: " + spokenScript);
        tts.speakForActiveCall(spokenScript, null);
    }

    private void onStartIncomingCallDelegateLive(String callerName) {
        if (!alive) return;
        if (live != null && AbuzarBus.liveActive) {
            live.sendText("Hands-Free Incoming Call with " + callerName + " is now LIVE on loudspeaker. Greet them politely on behalf of " + vault.bossName() + " and listen to what they say.");
            return;
        }
        startLiveSessionWithGreeting(
            true,
            "Hands-Free Incoming Call from " + callerName + " has just been answered on loudspeaker. Greet " + callerName
                + " politely in 1 short sentence ('Namaste ji, main " + vault.bossName() + " ki assistant " + vault.activePersonaName()
                + " bol rahi hoon, bataiye kya kehna hai?') and then listen carefully."
        );
    }

    private void startCallDecisionListen() {
        if (!alive || callDecisionActive) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        callDecisionActive = true;
        stopWake();
        main.post(() -> {
            if (!alive || !callDecisionActive || callAssistant == null || !callAssistant.isRinging()) {
                stopCallDecisionListen();
                return;
            }
            AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "📞 Haan (Receive) ya Na (Cut) boliye…");
            if (android.speech.SpeechRecognizer.isRecognitionAvailable(this)) {
                try {
                    if (callDecisionRec != null) {
                        try { callDecisionRec.destroy(); } catch (Exception ignored) {}
                    }
                    callDecisionRec = android.speech.SpeechRecognizer.createSpeechRecognizer(this);
                    callDecisionRec.setRecognitionListener(new android.speech.RecognitionListener() {
                        @Override public void onReadyForSpeech(Bundle params) {}
                        @Override public void onBeginningOfSpeech() {}
                        @Override public void onRmsChanged(float rmsdB) {}
                        @Override public void onBufferReceived(byte[] buffer) {}
                        @Override public void onEndOfSpeech() {}
                        @Override public void onEvent(int eventType, Bundle params) {}
                        @Override
                        public void onPartialResults(Bundle partialResults) {
                            handleCallDecisionBundle(partialResults);
                        }
                        @Override
                        public void onResults(Bundle results) {
                            if (!handleCallDecisionBundle(results)) {
                                stopCallDecisionListen();
                            }
                        }
                        @Override
                        public void onError(int error) {
                            stopCallDecisionListen();
                        }
                    });
                    Intent ri = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                    ri.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                    ri.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "hi-IN");
                    ri.putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
                    ri.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 4);
                    callDecisionRec.startListening(ri);
                    main.postDelayed(this::stopCallDecisionListen, 9000L);
                    return;
                } catch (Exception ignored) {}
            }
            stopCallDecisionListen();
        });
    }

    private boolean handleCallDecisionBundle(Bundle b) {
        if (!callDecisionActive || b == null || callAssistant == null || !callAssistant.isRinging()) return false;
        java.util.ArrayList<String> list = b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
        if (list == null) return false;
        for (String phrase : list) {
            int dec = ZoyaCallAssistant.classifyVoiceDecision(phrase);
            if (dec == 2) {
                AbuzarBus.log("me", phrase + " (Receive & AI Talk)");
                stopCallDecisionListen();
                callAssistant.answerAndDelegateCall(phrase);
                return true;
            }
            if (dec == 1) {
                AbuzarBus.log("me", phrase + " (Receive Call)");
                stopCallDecisionListen();
                callAssistant.answerIncomingCall(false);
                return true;
            }
            if (dec == -1) {
                AbuzarBus.log("me", phrase + " (Cut Call)");
                stopCallDecisionListen();
                callAssistant.endActiveCall();
                return true;
            }
        }
        return false;
    }

    private void stopCallDecisionListen() {
        if (!callDecisionActive && callDecisionRec == null) return;
        callDecisionActive = false;
        main.post(() -> {
            if (callDecisionRec != null) {
                try { callDecisionRec.cancel(); } catch (Exception ignored) {}
                try { callDecisionRec.destroy(); } catch (Exception ignored) {}
                callDecisionRec = null;
            }
            if (alive && live == null && !wakeOn) {
                main.postDelayed(() -> { if (alive && live == null && !callDecisionActive) startWake(); }, 600L);
            }
        });
    }

    private void applySilentMode(boolean enable, boolean startLiveOnPlay) {
        if (enable) {
            AbuzarBus.setSilentMode(true);
            try { if (live != null) live.stop(); } catch (Exception ignored) {}
            try { if (tts != null) tts.stop(); } catch (Exception ignored) {}
            stopWake();
            if (orbView != null) {
                main.post(() -> {
                    if (orbView != null) orbView.setSilentMode(true);
                });
            }
            AbuzarBus.log("sys", "🔇 SILENT MODE ON — Ab Zoya na aawaz sunegi aur na koi jawab degi.");
        } else {
            AbuzarBus.setSilentMode(false);
            if (orbView != null) {
                main.post(() -> {
                    if (orbView != null) orbView.setSilentMode(false);
                });
            }
            AbuzarBus.log("sys", "▶ PLAY MODE ON — Zoya ab sunne aur jawab dene ke liye taiyaar hai.");
            if (startLiveOnPlay) {
                if (live == null) startLiveSession();
            } else if (live == null && !wakeOn) {
                startWake();
            }
        }
    }

    private void startWake() {
        if (!alive || live != null || wakeOn || AbuzarBus.silentModeActive || ZoyaCallDelegateEngine.isActive() || (commCtrl != null && commCtrl.isAnyPhoneCallActive())) return;
        if (voskModel == null && !vault.clapWakeEnabled()) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        wakeOn = true;
        acquireStandbyWakeLock();
        wakeThread = new Thread(this::wakeLoop);
        wakeThread.start();
    }

    private void stopWake() {
        wakeOn = false;
        try { if (wakeThread != null) wakeThread.join(1500L); } catch (Exception ignored) {}
        wakeThread = null;
        releaseStandbyWakeLock();
    }

    @SuppressLint("MissingPermission")
    private void wakeLoop() {
        Model m = voskModel;
        if (m == null && !vault.clapWakeEnabled()) { wakeOn = false; releaseStandbyWakeLock(); return; }
        AudioRecord ar = null;
        Recognizer rc = null;
        try {
            int minBuf = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int recBufBytes = Math.max(minBuf, 8192) * 4;
            ar = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, recBufBytes);
            if (ar.getState() != AudioRecord.STATE_INITIALIZED) {
                try { ar.release(); } catch (Exception ignored) {}
                ar = new AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, recBufBytes);
            }
            if (ar.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("mic init failed");
            if (m != null) rc = new Recognizer(m, 16000f);
            ar.startRecording();
            clapEngine.reset();
            if (!enrolling) {
                AbuzarBus.update(currentIdleState(), listenMsg());
                main.post(this::refreshControlNotification);
            }
            short[] buf = new short[2000];
            while (wakeOn && alive) {
                int n = ar.read(buf, 0, buf.length);
                if (n < 0) throw new IllegalStateException("mic read " + n);
                if (n == 0) continue;
                putRing(buf, n);
                long nowMs = System.currentTimeMillis();
                if (!enrolling && nowMs >= muteUntil && vault.clapWakeEnabled() && live == null && !AbuzarBus.isTtsBusy()) {
                    if (clapEngine.feedPcm16k(buf, n, vault.clapSensitivity())) {
                        wakeOn = false;
                        muteUntil = nowMs + 3500L;
                        main.post(() -> triggerSleepWakeWithGreeting("Double Clap"));
                        break;
                    }
                }
                if (rc == null || (!enrolling && (!vault.voiceWakeEnabled() || !AbuzarBus.canVoiceWake()))) continue;
                boolean fin = rc.acceptWaveForm(buf, n);
                JSONObject j = new JSONObject(fin ? rc.getResult() : rc.getPartialResult());
                String t = fin ? j.optString("text", "") : j.optString("partial", "");
                if (t.isEmpty() || System.currentTimeMillis() < muteUntil) continue;
                String extraPersona = detectWakePersona(t);
                if (!enrolling && extraPersona != null) {
                    pendingWakePersonaId = extraPersona;
                    if (onWakeHeard(ar, buf)) break;
                    pendingWakePersonaId = null;
                    rc.reset();
                    continue;
                }
                if (!matchesWakePhrase(t) && !(enrolling && fin && t.trim().length() >= 3)) continue;
                if (onWakeHeard(ar, buf)) break;
                rc.reset();
            }
        } catch (Exception e) {
            AbuzarBus.update(AbuzarBus.OrbState.IDLE, "Mic error: " + e.getMessage());
            wakeOn = false;
            if (alive) main.postDelayed(() -> { if (alive && live == null) startWake(); }, 4000L);
        } finally {
            try { if (ar != null) { ar.stop(); ar.release(); } } catch (Exception ignored) {}
            try { if (rc != null) rc.close(); } catch (Exception ignored) {}
        }
    }

    private boolean matchesWakePhrase(String t) {
        if (t == null || t.isBlank()) return false;
        String low = t.trim().toLowerCase(Locale.ROOT);
        boolean wakePrefix = low.contains("wake up") || low.contains("woke up") || low.contains("wakeup")
            || low.contains("hello") || low.contains("hey ") || low.startsWith("hey")
            || low.contains("hi ") || low.startsWith("hi ")
            || low.contains("ok ") || low.contains("okay ") || low.contains("suno")
            || low.contains("uth jao") || low.contains("jaag jao")
            || low.contains("वेक अप") || low.contains("हेलो") || low.contains("ویک اپ");
        // Includes realistic US-English Vosk phonetic transcriptions of Indian-accented "Zoya"
        boolean zoyaToken = low.contains("zoya") || low.contains("zoia") || low.contains("joya")
            || low.contains("soya") || low.contains("so ya") || low.contains("so yeah")
            || low.contains("sawyer") || low.contains("zoe") || low.contains("zoey")
            || low.contains("joey") || low.contains("doya") || low.contains("surya")
            || low.contains("zara") || low.contains("abuzar")
            || low.contains("ज़ोया") || low.contains("जोया") || low.contains("زویا");
        if (wakePrefix && zoyaToken) return true;
        // Also match if user says "wake up joy" / "hello joy" / "hey joy"
        if (wakePrefix && (low.endsWith(" joy") || low.contains(" joy ") || low.endsWith(" julia") || low.endsWith(" royal"))) {
            return true;
        }
        return low.equals("zoya") || low.equals("zoia") || low.equals("joya")
            || low.contains("hey zoya") || low.contains("ok zoya") || low.contains("hello zoya")
            || low.contains("wake up zoya") || low.contains("woke up zoya") || low.contains("wakeup zoya");
    }

    private String detectWakePersona(String t) {
        if (t == null || t.isBlank()) return null;
        String low = t.trim().toLowerCase(Locale.ROOT);
        if (low.contains("hey jarvis") || low.contains("hello jarvis") || low.contains("ok jarvis") || low.contains("wake up jarvis") || low.contains("woke up jarvis") || low.contains("hello service") || low.contains("wake up service")) return "jarvis";
        if (low.contains("hey friday") || low.contains("hello friday") || low.contains("ok friday") || low.contains("wake up friday")) return "friday";
        if (low.contains("hey ultron") || low.contains("hello ultron") || low.contains("ok ultron") || low.contains("wake up ultron")) return "ultron";
        if (matchesWakePhrase(low)) return "zoya";
        return null;
    }

    private void drain(AudioRecord ar, short[] buf, long ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end && wakeOn) {
            int n = ar.read(buf, 0, buf.length);
            if (n > 0) putRing(buf, n); else if (n < 0) break;
        }
    }

    @SuppressLint("MissingPermission")
    private short[] captureFixedAudio(int durationMs) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return null;
        int totalSamples = (16000 * durationMs) / 1000;
        short[] out = new short[totalSamples];
        AudioRecord ar = null;
        try {
            int minBuf = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            ar = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(minBuf, 8192) * 2);
            if (ar.getState() != AudioRecord.STATE_INITIALIZED) {
                try { ar.release(); } catch (Exception ignored) {}
                ar = new AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(minBuf, 8192) * 2);
            }
            if (ar.getState() != AudioRecord.STATE_INITIALIZED) return null;
            ar.startRecording();
            int offset = 0;
            short[] chunk = new short[1600];
            while (offset < totalSamples && alive) {
                int want = Math.min(chunk.length, totalSamples - offset);
                int n = ar.read(chunk, 0, want);
                if (n <= 0) break;
                System.arraycopy(chunk, 0, out, offset, n);
                offset += n;
            }
            if (offset < 8000) return null;
            return offset == totalSamples ? out : java.util.Arrays.copyOf(out, offset);
        } catch (Exception e) {
            return null;
        } finally {
            try { if (ar != null) { ar.stop(); ar.release(); } } catch (Exception ignored) {}
        }
    }

    private ZoyaVoiceLockEngine.VerifyResult verifyPcmClip(short[] pcm) {
        if (pcm == null || pcm.length < 4000) {
            return new ZoyaVoiceLockEngine.VerifyResult(false, 2.0, 0.5, 0.0, 0.0, "None", "Audio too short");
        }
        ZoyaVoiceLockEngine.SamplePrint liveSp = ZoyaVoiceLockEngine.extractSamplePrint(pcm);
        float[] liveSpk = extractVoiceVector(pcm);
        return ZoyaVoiceLockEngine.verifyMulti(
            liveSp,
            liveSpk,
            vault.bioPrint(),
            vault.bioSamples(),
            vault.voicePrint(),
            vault.spkSamples(),
            vault.freqMeta(),
            vault.strictness()
        );
    }

    private void recordGuidedEnrollSample() {
        if (AbuzarBus.enrollRecording) return;
        AbuzarBus.enrollRecording = true;
        AbuzarBus.enrollMessage = "🎙️ सुन रही हूँ... अब साफ बोलें (3 सेकंड)";
        AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "Recording Voice Sample (" + (AbuzarBus.enrollStep + 1) + "/" + GUIDED_ENROLL_TOTAL + ")");
        enrollExec.execute(() -> {
            try {
                if (live != null) live.stop();
                stopWake();
                tts.stop();
                playSafeBeep(ToneGenerator.TONE_PROP_BEEP, 120);
                try { Thread.sleep(220L); } catch (Exception ignored) {}
                short[] pcm = captureFixedAudio(3000);
                playSafeBeep(ToneGenerator.TONE_PROP_ACK, 120);
                if (pcm == null) {
                    AbuzarBus.enrollMessage = "माइक रिकॉर्ड नहीं कर पाया, कृपया दोबारा प्रयास करें।";
                    AbuzarBus.enrollRecording = false;
                    AbuzarBus.notifyListeners();
                    return;
                }
                ZoyaVoiceLockEngine.SamplePrint sp = ZoyaVoiceLockEngine.extractSamplePrint(pcm);
                if (sp == null) {
                    AbuzarBus.enrollMessage = "आवाज़ बहुत धीमी या साइलेंट थी — कृपया थोड़ा पास और साफ़ बोलें।";
                    AbuzarBus.enrollRecording = false;
                    AbuzarBus.notifyListeners();
                    return;
                }
                enrollSamples.add(sp);
                float[] spkRaw = extractVoiceVector(pcm);
                if (spkRaw != null) enrollVecs.add(normalize(spkRaw));

                int done = enrollSamples.size();
                AbuzarBus.enrollStep = done;
                if (done >= GUIDED_ENROLL_TOTAL) {
                    float[] meanBio = ZoyaVoiceLockEngine.buildMeanBioVec(enrollSamples);
                    float[] meanSpk = null;
                    if (!enrollVecs.isEmpty()) {
                        int dim = enrollVecs.get(0).length;
                        float[] spkSum = new float[dim];
                        for (float[] v : enrollVecs) {
                            if (v.length == dim) {
                                for (int k = 0; k < dim; k++) spkSum[k] += v[k];
                            }
                        }
                        meanSpk = normalize(spkSum);
                        vault.saveVoicePrint(meanSpk);
                        vault.saveSpkSamples(new java.util.ArrayList<>(enrollVecs));
                    }
                    ZoyaVoiceLockEngine.FrequencyMeta meta = ZoyaVoiceLockEngine.calibrate(enrollSamples, meanBio, enrollVecs, meanSpk);
                    vault.saveBioPrint(meanBio);
                    java.util.List<float[]> individualBios = new java.util.ArrayList<>();
                    for (ZoyaVoiceLockEngine.SamplePrint spItem : enrollSamples) {
                        if (spItem != null && spItem.bioVec() != null) individualBios.add(spItem.bioVec());
                    }
                    vault.saveBioSamples(individualBios);
                    vault.saveFreqMeta(meta);
                    vault.revokeGuestPermission();

                    enrolling = false;
                    AbuzarBus.enrollingVoice = false;
                    AbuzarBus.enrollRecording = false;
                    enrollVecs.clear();
                    enrollSamples.clear();
                    String pitchInfo = meta.bossPitchHz() > 0 ? (" (" + Math.round(meta.minPitchHz()) + "-" + Math.round(meta.maxPitchHz()) + " Hz)") : "";
                    AbuzarBus.enrollMessage = "✅ Strict Frequency Lock सेव हो गया" + pitchInfo + "! अब Zoya सिर्फ़ " + vault.bossName() + " की आवाज़ सुनेगी।";
                    String okMsg = "Shukriya " + vault.bossTitle() + "! Aapki aawaz ki frequency" + pitchInfo + " aur voiceprint strict lock ho gayi hai. Ab aapki permission ke bina main kisi aur se baat nahi karungi.";
                    AbuzarBus.log("ai", "🔒 " + okMsg);
                    AbuzarBus.update(currentIdleState(), listenMsg());
                    tts.speak(okMsg, null);
                    if (voskModel != null && !wakeOn && live == null) main.postDelayed(this::startWake, 2500L);
                } else {
                    AbuzarBus.enrollRecording = false;
                    String hzTag = sp.medianPitchHz() > 0 ? (" [" + Math.round(sp.medianPitchHz()) + " Hz]") : "";
                    AbuzarBus.enrollMessage = "✅ सैंपल " + done + "/" + GUIDED_ENROLL_TOTAL + hzTag + " सेव! अगला सैंपल रिकॉर्ड करें।";
                    AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "Voice Training: " + done + "/" + GUIDED_ENROLL_TOTAL + " done");
                }
            } catch (Exception e) {
                AbuzarBus.enrollRecording = false;
                AbuzarBus.enrollMessage = "Error: " + e.getMessage();
                AbuzarBus.notifyListeners();
            }
        });
    }

    private void runGuidedVoiceLockTest() {
        if (AbuzarBus.enrollRecording) return;
        if (!vault.hasVoicePrint()) {
            AbuzarBus.log("sys", "पहले 'Train My Voice' से अपनी आवाज़ सेव करें।");
            return;
        }
        AbuzarBus.enrollRecording = true;
        AbuzarBus.enrollMessage = "🧪 टेस्ट चल रहा है... अब 3 सेकंड कुछ बोलें";
        AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "Testing Strict Frequency Lock (3s)...");
        enrollExec.execute(() -> {
            try {
                if (live != null) live.stop();
                stopWake();
                tts.stop();
                playSafeBeep(ToneGenerator.TONE_PROP_BEEP, 120);
                try { Thread.sleep(220L); } catch (Exception ignored) {}
                short[] pcm = captureFixedAudio(2800);
                playSafeBeep(ToneGenerator.TONE_PROP_ACK, 120);
                AbuzarBus.enrollRecording = false;
                if (pcm == null) {
                    AbuzarBus.enrollMessage = "माइक रिकॉर्ड नहीं हो पाया।";
                    AbuzarBus.notifyListeners();
                    return;
                }
                ZoyaVoiceLockEngine.VerifyResult vr = verifyPcmClip(pcm);
                String ds = String.format(Locale.US, "%.2f", vr.distance());
                String ts = String.format(Locale.US, "%.2f", vr.threshold());
                String hz = vr.livePitchHz() > 0 ? (" | " + Math.round(vr.livePitchHz()) + " Hz") : "";
                if (vr.accepted()) {
                    AbuzarBus.lastBossManualVerifyMs = android.os.SystemClock.elapsedRealtime();
                    AbuzarBus.enrollMessage = "✅ Boss " + vault.bossName() + " की आवाज़ मैच! (" + vr.engine() + " " + ds + " ≤ " + ts + hz + ")";
                    String msg = "Ji " + vault.bossTitle() + ", maine aapki aawaz aur frequency bilkul pehchan li hai!";
                    AbuzarBus.log("ai", "✅ " + msg);
                    AbuzarBus.update(currentIdleState(), "Voice recognized ✓ (" + ds + " ≤ " + ts + ")");
                    tts.speak(msg, null);
                } else {
                    AbuzarBus.enrollMessage = "🔒 अनजान आवाज़ ब्लॉक! (" + vr.reason() + " | " + ds + " > " + ts + ")";
                    AbuzarBus.update(currentIdleState(), "🔒 Blocked: " + vr.reason());
                    tts.speakVoiceLockDenied(vault.bossName());
                }
                if (voskModel != null && !wakeOn && live == null && !enrolling) main.postDelayed(this::startWake, 4500L);
            } catch (Exception e) {
                AbuzarBus.enrollRecording = false;
                AbuzarBus.enrollMessage = "Test error: " + e.getMessage();
                AbuzarBus.notifyListeners();
            }
        });
    }

    private boolean onWakeHeard(AudioRecord ar, short[] buf) {
        if (enrolling || AbuzarBus.silentModeActive) return false;
        playSafeBeep(ToneGenerator.TONE_PROP_BEEP, 110);
        AbuzarBus.log("sys", "⚡ Voice Wake heard — waking Zoya!");
        if (vault.isPublicUserMode() || !vault.hasVoicePrint() || vault.isGuestPermissionActive()) {
            String reqP = pendingWakePersonaId;
            pendingWakePersonaId = null;
            if (reqP != null && !reqP.equalsIgnoreCase(vault.activePersona())) {
                vault.applyPersona(reqP);
                AbuzarBus.notifyListeners();
            }
            wakeOn = false;
            muteUntil = System.currentTimeMillis() + 3000L;
            main.post(() -> { if (live == null && alive) { wakeScreenAndOpenHub("Voice Wake"); startLiveSessionWithGreeting(false, ZoyaClapWakeEngine.buildLiveGreetingInstruction(vault, "voice wake")); } });
            return true;
        }
        drain(ar, buf, 750L);
        short[] clip = lastSamples(48000);
        ZoyaVoiceLockEngine.VerifyResult vr = verifyPcmClip(clip);
        if ("None".equals(vr.engine())) {
            AbuzarBus.update(currentIdleState(), "आवाज़ साफ़ नहीं सुनाई दी, थोड़ा तेज़ बोलें");
            muteUntil = System.currentTimeMillis() + 2000L;
            return false;
        }
        String ds = String.format(Locale.US, "%.2f", vr.distance());
        String ts = String.format(Locale.US, "%.2f", vr.threshold());
        if (vr.accepted()) {
            String reqP = pendingWakePersonaId;
            pendingWakePersonaId = null;
            if (reqP != null && !reqP.equalsIgnoreCase(vault.activePersona())) {
                vault.applyPersona(reqP);
                AbuzarBus.notifyListeners();
            }
            AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "✓ Boss Verified (" + vr.engine() + " " + ds + " ≤ " + ts + ")");
            wakeOn = false;
            muteUntil = System.currentTimeMillis() + 3000L;
            main.post(() -> { if (live == null && alive) { wakeScreenAndOpenHub("Voice Wake"); startLiveSessionWithGreeting(true, ZoyaClapWakeEngine.buildLiveGreetingInstruction(vault, "voice wake")); } });
            return true;
        }
        pendingWakePersonaId = null;
        AbuzarBus.update(currentIdleState(), "🔒 Ignored stranger (" + vr.reason() + ")");
        muteUntil = System.currentTimeMillis() + 5000L;
        if (!vault.doubleSecurityEnabled() && !vault.silentIgnoreStrangers()) {
            tts.speakVoiceLockDenied(vault.bossName());
        }
        return false;
    }

    private void playSafeBeep(int tone, int durationMs) {
        try {
            ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_MUSIC, 80);
            tg.startTone(tone, durationMs);
            main.postDelayed(() -> { try { tg.release(); } catch (Exception ignored) {} }, durationMs + 150L);
        } catch (Exception ignored) {}
    }

    private void addPersistentTimer(int sec, String label) {
        main.postDelayed(() -> {
            if (!alive) return;
            playSafeBeep(ToneGenerator.TONE_PROP_BEEP2, 550);
            String msg = vault.activeSpeakerName() + ", your " + label + " timer is complete.";
            AbuzarBus.log("ai", "⏰ " + msg);
            if (!vault.apiKey().isBlank() && AbuzarNet.isOnline(this)) tts.speak(msg, null); else tts.speakLocalFast(msg);
        }, sec * 1000L);
    }

    private void applyPersonaAndRestartIfLive(String rawId) {
        ZoyaPersonaEngine.Persona p = vault.applyPersona(rawId);
        if (orbView != null) orbView.setTheme(p.theme());
        if (brainApi != null) brainApi.clearHistory();
        String activeV = vault.isElevenLabsActive() ? ("ElevenLabs: " + vault.elevenLabsVoiceName()) : ("Gemini: " + vault.geminiVoiceForPersona(p.id()));
        AbuzarBus.log("sys", "🤖 Active AI Model: " + p.name() + " · " + activeV);
        AbuzarBus.notifyListeners();
        boolean wasLive = live != null;
        if (live != null) {
            AbuzarLiveSession old = live;
            live = null;
            old.stop();
        }
        tts.stop();
        if (wasLive) {
            boolean nowPrivate = !vault.isPublicUserMode();
            main.postDelayed(() -> {
                if (alive && live == null) startLiveSession(nowPrivate);
            }, 480L);
        }
    }

    private void startLiveSession() {
        boolean recentBoss = !vault.isPublicUserMode()
            && (android.os.SystemClock.elapsedRealtime() - AbuzarBus.lastBossManualVerifyMs) < 120_000L;
        startLiveSession(recentBoss);
    }

    private void startLiveSession(boolean preVerifiedBoss) {
        startLiveSessionWithGreeting(preVerifiedBoss, "");
    }

    private void startLiveSessionWithGreeting(boolean preVerifiedBoss, String customGreeting) {
        if (vault.apiKey().isBlank() && vault.geminiBackupKey().isBlank()) {
            String msg = "Please save your Gemini API Key (Account #1 or #2) in Settings first.";
            AbuzarBus.log("sys", msg);
            tts.speakLocalFast(msg);
            if (!wakeOn) startWake();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            AbuzarBus.log("sys", "Mic permission is required.");
            return;
        }
        stopWake();
        tts.stop();
        if (vault != null && vault.isEarbudsCallMode() && !ZoyaAudioRouter.isHeadsetConnected(this)) {
            vault.setEarbudsCallMode(false);
            ZoyaAudioRouter.applyMode(this, false);
            AbuzarBus.log("sys", "🔊 Koi Earbuds connected nahi mila — clear voice ke liye Direct Speaker auto-ON kar diya!");
        }
        final long mySeq;
        synchronized (liveLock) {
            AbuzarLiveSession prev = live;
            live = null;
            mySeq = liveSessionSeq.incrementAndGet();
            if (prev != null) {
                try { prev.stop(); } catch (Exception ignored) {}
            }
        }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null) {
            try { if (sessionWakeLock != null && sessionWakeLock.isHeld()) sessionWakeLock.release(); } catch (Exception ignored) {}
            sessionWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "neuropilot:abuzar_live");
            sessionWakeLock.acquire(45 * 60 * 1000L);
        }
        AbuzarLiveSession session = new AbuzarLiveSession(
            this,
            vault,
            () -> AbuzarBus.cameraActive ? vision.latestJpegBase64() : (ZoyaScreenVisionService.isActive() ? ZoyaScreenVisionService.latestScreenBase64() : vision.latestJpegBase64()),
            on -> vision.setFlashlight(on),
            this::addPersistentTimer,
            en -> { if (en) startWatchSafe(); else vision.stopWatch(); },
            this::toggleHandSafe,
            () -> {
                if (locationEngine == null) return "Location unavailable";
                ZoyaLocationEngine.Fix f = locationEngine.fetchLiveFixSync();
                return f.ok() ? ("Live GPS location: " + f.address() + String.format(Locale.US, " (%.4f, %.4f)", f.lat(), f.lon())) : f.error();
            },
            q -> {
                if (locationEngine == null) return "Location engine unavailable";
                boolean openMap = q.endsWith("||MAP");
                String cat = openMap ? q.substring(0, q.length() - 5) : q;
                return locationEngine.resolveNearbyPlacesReport(cat, openMap);
            },
            (en, front) -> {
                if (en) startCameraSafe(front); else vision.stopCamera();
            },
            commCtrl,
            callAssistant,
            deviceCtrl,
            deepResearch,
            this::verifyPcmClip,
            () -> { if (!vault.doubleSecurityEnabled() && !vault.silentIgnoreStrangers()) tts.speakVoiceLockDenied(vault.bossName()); },
            () -> tts.stop(),
            this::applyPersonaAndRestartIfLive,
            replyText -> tts.speak(replyText, () -> {
                if (alive && live != null && AbuzarBus.liveActive) {
                    AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "Listening…");
                }
            }),
            macroName -> ZoyaMacroEngine.executeMacro(
                this, vault, deviceCtrl, navSos,
                on -> vision.setFlashlight(on),
                this::addPersistentTimer,
                macroName
            ),
            en -> touchGuard == null ? "Touch Guard unavailable." : (en ? touchGuard.arm() : touchGuard.disarm()),
            this::generateAndSendPcCode,
            payload -> {
                String[] pp = payload == null ? new String[]{"quran_hadith", ""} : payload.split("\\|\\|\\|", 2);
                return ZoyaKnowledgeCore.runDeepKnowledgeQuery(this, vault, brainApi, pp[0].trim(), pp.length > 1 ? pp[1].trim() : "");
            },
            en -> {
                vault.setFaceSentryEnabled(en);
                if (en && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return "Camera permission OFF hai.";
                main.post(() -> vision.setFaceSentry(this, en));
                return en ? "Boss Face-Lock Presence Sentry ON kar diya hai." : "Face-Lock Sentry OFF kar diya hai.";
            },
            this::handleV12BrainTool,
            preVerifiedBoss,
            () -> main.post(() -> {
                synchronized (liveLock) {
                    if (liveSessionSeq.get() != mySeq) return;
                    live = null;
                }
                releaseStandbyWakeLock();
                try { if (sessionWakeLock != null && sessionWakeLock.isHeld()) sessionWakeLock.release(); } catch (Exception ignored) {}
                sessionWakeLock = null;
                muteUntil = System.currentTimeMillis() + 900L;
                if (alive) main.postDelayed(() -> { if (alive && live == null) startWake(); }, 350L);
            })
        );
        synchronized (liveLock) {
            if (liveSessionSeq.get() != mySeq) {
                session.stop();
                return;
            }
            session.setCompoundEngine(compoundEngine);
            session.setWebAgent(webAgent);
        live = session;
        }
        session.start();
        playSafeBeep(ToneGenerator.TONE_PROP_BEEP, 120);
        if (ZoyaCallDelegateEngine.isActive()) {
            AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "📞 Call Delegate Listening…");
            session.micReady();
        } else if (customGreeting != null && !customGreeting.isBlank()) {
            session.enableCustomTimeGreeting(customGreeting);
            if (!preVerifiedBoss && !vault.isPublicUserMode() && vault.liveVoiceLockInPrivate() && vault.hasVoicePrint() && !vault.isGuestPermissionActive()) {
                AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "🔒 Greeting Boss · Voice Lock Armed");
            }
        } else if (!preVerifiedBoss && !vault.isPublicUserMode() && vault.liveVoiceLockInPrivate() && vault.hasVoicePrint() && !vault.isGuestPermissionActive()) {
            AbuzarBus.update(AbuzarBus.OrbState.LISTEN, "🔒 Voice Lock Active — Boliye " + vault.bossName());
            session.micReady();
        } else {
            session.micReady();
        }
    }

    private void handleTextInput(String text, String imageB64) {
        String reqPersona = ZoyaPersonaEngine.detectPersonaSwitchCommand(text);
        if (reqPersona != null) {
            AbuzarBus.log("me", text);
            ZoyaPersonaEngine.Persona p = ZoyaPersonaEngine.byId(reqPersona);
            applyPersonaAndRestartIfLive(reqPersona);
            if (live == null) {
                String greet = "Hello " + vault.activeSpeakerName() + "! Main " + p.name() + " hoon (" + p.tagline() + "). Bataiye kya command hai?";
                AbuzarBus.log("ai", greet);
                tts.speak(greet, null);
            }
            return;
        }
        if (live != null && AbuzarBus.liveActive) {
            if (imageB64 != null && !imageB64.isEmpty()) {
                AbuzarBus.log("me", "🖼️ [Screenshot attached] " + text);
                live.sendImageAndText(imageB64, text);
            } else {
                live.sendText(text);
            }
            return;
        }
        if ((imageB64 == null || imageB64.isEmpty()) && ZoyaNeet2027Engine.isNeetFlashcardRequest(text)) {
            AbuzarBus.log("me", text);
            int cnt = ZoyaNeet2027Engine.extractRequestedCount(text, 15);
            runNeetTaskAsync("flashcards|||" + text + "|||NTA 2025-2027 Analytical|||" + cnt);
            return;
        }
        if ((imageB64 == null || imageB64.isEmpty()) && ZoyaNeet2027Engine.isNeetStudyGuideRequest(text)) {
            AbuzarBus.log("me", text);
            runNeetTaskAsync("study_guide|||" + text + "|||NTA 2025-2027 Analytical|||10");
            return;
        }
        if ((imageB64 == null || imageB64.isEmpty()) && ZoyaNeet2027Engine.isNeetQuizRequest(text)) {
            AbuzarBus.log("me", text);
            int cnt = ZoyaNeet2027Engine.extractRequestedCount(text, 10);
            runNeetTaskAsync("quiz|||" + text + "|||NTA 2025-2027 Analytical|||" + cnt);
            return;
        }
        if ((imageB64 == null || imageB64.isEmpty()) && ZoyaNeet2027Engine.isNeetPatternRequest(text)) {
            AbuzarBus.log("me", text);
            runNeetTaskAsync("era_pattern|||" + text + "|||NTA 2025-2027 Analytical");
            return;
        }
        if ((imageB64 == null || imageB64.isEmpty()) && ZoyaNeet2027Engine.isNeetFormulaRequest(text)) {
            AbuzarBus.log("me", text);
            runNeetTaskAsync("formula|||" + text + "|||NTA 2025-2027 Analytical");
            return;
        }
        if (imageB64 == null || imageB64.isEmpty()) {
            long tS1 = android.os.SystemClock.elapsedRealtime();
            ZoyaRoboticsCore.setPhase(ZoyaRoboticsCore.CognitivePhase.PERCEIVE, "System-1 Reflex");
            if (localCmd.handle(text)) {
                ZoyaRoboticsCore.recordEvent(ZoyaRoboticsCore.LoopTier.SYSTEM_1_REFLEX, "local_reflex", android.os.SystemClock.elapsedRealtime() - tS1, true, text);
                ZoyaRoboticsCore.setPhase(ZoyaRoboticsCore.CognitivePhase.IDLE, "Ready");
                return;
            }
            ZoyaRoboticsCore.setPhase(ZoyaRoboticsCore.CognitivePhase.PLAN, "System-2 Planner");
        }
        if ((imageB64 == null || imageB64.isEmpty()) && deepResearch != null && deepResearch.shouldAutoResearchInMode(text)) {
            AbuzarBus.log("me", text);
            deepResearch.runResearch(text);
            return;
        }
        ZoyaEmotionCore.observeUserMessage(vault, text);
        if (smartMemory != null) smartMemory.passiveScan(text);
        String macroReq = ZoyaMacroEngine.detectMacroCommand(text);
        if (macroReq != null) {
            AbuzarBus.log("me", text);
            chatExec.execute(() -> {
                String res = ZoyaMacroEngine.executeMacro(
                    this, vault, deviceCtrl, navSos,
                    on -> vision.setFlashlight(on),
                    this::addPersistentTimer,
                    macroReq
                );
                AbuzarBus.log("ai", res);
                tts.speak(res, null);
            });
            return;
        }
        ZoyaInfiniteMemoryDb.get(this).autoObserve(vault, text);
        boolean hasOfflineLlm = ZoyaOfflineLlmEngine.isInstalled(this);
        if (!vault.hasAnyAiKey() && !hasOfflineLlm) {
            AbuzarBus.log("sys", "Please enter any AI API Key (Gemini / Groq / DeepSeek / OpenRouter) in Settings (⚙) OR import an Offline Gemma model.");
            return;
        }
        if (!AbuzarNet.isOnline(this) && !hasOfflineLlm) {
            AbuzarBus.log("sys", "No internet connection. Offline AI chat ke liye Tools Folder -> OFFLINE AI se Gemma .task file import karein.");
            return;
        }
        AbuzarBus.log("me", text);
        ZoyaDailyLearner.observeDaily(this, vault, text);
        AbuzarBus.update(AbuzarBus.OrbState.THINK, "Thinking…");
        if (!AbuzarBus.silentModeActive && !ZoyaHybridRouter.isChitchat(text)) {
            ZoyaInstantBeats.playIfEnabled(this, vault, tts, vault.activePersona());
        }
        final long myChatSeq = chatSeq.incrementAndGet();
        chatExec.execute(() -> {
            if (myChatSeq != chatSeq.get()) return;
            try {
                String img = (imageB64 != null && !imageB64.isEmpty()) ? imageB64 : null;
                String lowQ = text.toLowerCase(Locale.ROOT);
                boolean wantsCam = lowQ.contains("camera") || lowQ.contains("peeche kya") || lowQ.contains("saamne kya") || lowQ.contains("dekho kya") || lowQ.contains("look behind") || lowQ.contains("see what");
                if (img == null && wantsCam && !vision.isRunning() && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    main.post(() -> startCameraSafe(false));
                    try { Thread.sleep(1150L); } catch (Exception ignored) {}
                }
                if (img == null && ZoyaScreenVisionService.isActive()) {
                    boolean wantsScreen = lowQ.contains("screen") || lowQ.contains("chart") || lowQ.contains("reel")
                        || lowQ.contains("error") || lowQ.contains("dekho") || lowQ.contains("kya dikh") || lowQ.contains("kya chal");
                    if (wantsScreen) img = ZoyaScreenVisionService.latestScreenBase64();
                }
                if (img == null && vision.isRunning()) {
                    img = vision.latestJpegBase64();
                }
                AbuzarBrainApi.Reply reply = brainApi.generate(text, img, true, 350, 0.55);
                if (myChatSeq != chatSeq.get()) return;
                if (!reply.ok()) {
                    AbuzarBus.log("sys", reply.text());
                    AbuzarBus.update(currentIdleState(), "Ready");
                    return;
                }
                AbuzarBus.log("ai", reply.text());
                if (!AbuzarBus.silentModeActive) tts.speak(reply.text(), null);
            } catch (Exception e) {
                AbuzarBus.log("sys", "Error: " + e.getMessage());
                AbuzarBus.update(currentIdleState(), "Ready");
            }
        });
    }

    @SuppressLint("ClickableViewAccessibility")
    private void showFloatingOrb() {
        if (!Settings.canDrawOverlays(this) || orbView != null) return;
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (wm == null) return;
        int size = Math.round(68 * getResources().getDisplayMetrics().density);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 40;
        params.y = 320;
        AbuzarOrbView v = new AbuzarOrbView(this);
        v.setTheme(vault.orbTheme());
        v.setRgbHalo(true);
        v.setOrbState(AbuzarBus.state);
        final int[] sxy = {0, 0};
        final float[] txy = {0f, 0f};
        final boolean[] moved = {false};
        final boolean[] longFired = {false};
        final long[] lastTap = {0L};
        final Runnable longPressTask = () -> {
            if (!moved[0]) {
                longFired[0] = true;
                Intent openHub = new Intent(this, AbuzarHubActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(AbuzarHubActivity.EXTRA_WAKE_GREET, true);
                try { startActivity(openHub); } catch (Exception ignored) {}
            }
        };
        v.setOnTouchListener((view, ev) -> {
            switch (ev.getAction()) {
                case MotionEvent.ACTION_DOWN -> {
                    sxy[0] = params.x; sxy[1] = params.y; txy[0] = ev.getRawX(); txy[1] = ev.getRawY();
                    moved[0] = false; longFired[0] = false;
                    main.removeCallbacks(longPressTask);
                    main.postDelayed(longPressTask, 650L);
                    return true;
                }
                case MotionEvent.ACTION_MOVE -> {
                    int dx = Math.round(ev.getRawX() - txy[0]);
                    int dy = Math.round(ev.getRawY() - txy[1]);
                    if (Math.abs(dx) > 10 || Math.abs(dy) > 10) {
                        moved[0] = true;
                        main.removeCallbacks(longPressTask);
                    }
                    params.x = sxy[0] + dx;
                    params.y = sxy[1] + dy;
                    try { wm.updateViewLayout(v, params); } catch (Exception ignored) {}
                    return true;
                }
                case MotionEvent.ACTION_UP -> {
                    main.removeCallbacks(longPressTask);
                    if (!moved[0] && !longFired[0]) {
                        long now = android.os.SystemClock.elapsedRealtime();
                        if (now - lastTap[0] < 360L) {
                            lastTap[0] = 0L;
                            chatExec.execute(() -> { String sc = ZoyaAccessibilityService.readScreenSummary(); AbuzarBus.log("sys", "👁️ Floating Orb Screen Read:\n" + sc); if (live != null) live.sendText("Floating Orb double-tap screen read: " + sc); else tts.speak("Screen read ho gayi hai Boss, maine log mein detail daal di hai.", null); });
                        } else {
                            lastTap[0] = now;
                            if (AbuzarBus.silentModeActive) applySilentMode(false, true); else if (live != null) applySilentMode(true, false); else startLiveSession();
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(longPressTask);
                    return true;
                }
                default -> { return false; }
            }
        });
        try {
            wm.addView(v, params);
            orbView = v;
            AbuzarBus.orbActive = true;
            AbuzarBus.notifyListeners();
        } catch (Exception ignored) {}
    }

    private void removeFloatingOrb() {
        AbuzarOrbView v = orbView;
        orbView = null;
        if (v != null) {
            try { ((WindowManager) getSystemService(WINDOW_SERVICE)).removeView(v); } catch (Exception ignored) {}
        }
        AbuzarBus.orbActive = false;
        AbuzarBus.notifyListeners();
    }

    private void handleProactiveIncomingMessage(String payload) {
        if (payload == null || payload.isBlank() || AbuzarBus.silentModeActive) return;
        if (commCtrl != null && commCtrl.isAnyPhoneCallActive()) return;
        boolean headsetConnected = ZoyaAudioRouter.isHeadsetConnected(this);
        boolean allowEarbuds = vault.earbudsMessageReaderEnabled() && headsetConnected;
        if (!allowEarbuds && !vault.proactiveAlerts()) return;

        String[] parts = payload.split("\\|\\|", 3);
        if (parts.length < 3) return;
        String app = parts[0].trim();
        String sender = parts[1].trim();
        String body = parts[2].trim();
        String preview = body.length() > 110 ? body.substring(0, 110) : body;
        AbuzarBus.lastIncomingMsgSender = sender;
        AbuzarBus.lastIncomingMsgApp = app;

        if (allowEarbuds) {
            AbuzarBus.log("ai", "🎧 " + app + " (" + sender + "): " + preview);
            String spoken = "🎧 " + app + " par " + sender + " ka message aaya hai: " + preview + ". Reply bhej doon?";
            if (live != null && AbuzarBus.liveActive) {
                live.sendText("Private Earbuds Alert — tell Boss softly: " + sender + " sent a " + app + " message saying: " + preview + ". Ask if you should reply.");
            } else {
                ZoyaAudioRouter.FocusHandle fh = ZoyaAudioRouter.requestSpeechFocus(this, true, null);
                tts.speakUrgentFast(spoken, () -> { if (fh != null) fh.release(); });
            }
            return;
        }
        String spoken = vault.activeSpeakerName() + ", aapka " + app + " par " + sender + " ka message aaya hai: " + preview;
        AbuzarBus.log("ai", "📩 " + app + " (" + sender + "): " + preview);
        tts.speakUrgentFast(spoken, null);
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        if (vault != null && vault.autoStart()) {
            try {
                Intent restart = new Intent(getApplicationContext(), AbuzarBackgroundService.class);
                restart.setAction(ACTION_START);
                PendingIntent pi = Build.VERSION.SDK_INT >= 26
                    ? PendingIntent.getForegroundService(getApplicationContext(), 705, restart, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)
                    : PendingIntent.getService(getApplicationContext(), 705, restart, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                android.app.AlarmManager am = (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
                if (am != null) {
                    am.set(android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP, android.os.SystemClock.elapsedRealtime() + 1800L, pi);
                }
            } catch (Exception ignored) {}
        }
    }

    @Override
    public void onDestroy() {
        alive = false;
        main.removeCallbacksAndMessages(null);
        AbuzarBus.unsubscribe(busCb);
        try { if (userUnlockReceiver != null) { unregisterReceiver(userUnlockReceiver); userUnlockReceiver = null; } } catch (Throwable ignored) {}
        AbuzarBus.serviceRunning = false;
        AbuzarBus.enrollingVoice = false;
        AbuzarBus.faceSentryActive = false;
        AbuzarBus.faceEnrolling = false;
        removeFloatingOrb();
        sensorTrigger.stop();
        if (touchGuard != null) touchGuard.shutdown();
        if (commCtrl != null) commCtrl.shutdown();
        if (localMusicPlayer != null) localMusicPlayer.close();
        stopCallDecisionListen();
        stopWake();
        if (live != null) live.stop();
        if (compoundEngine != null) compoundEngine.shutdown();
        if (webAgent != null) webAgent.shutdown();
        if (deepResearch != null) deepResearch.shutdown();
        if (briefing != null) briefing.shutdown();
        if (visionAssistant != null) visionAssistant.shutdown();
        if (navSos != null) navSos.shutdown();
        if (locationEngine != null) locationEngine.shutdown();
        enrollExec.shutdownNow();
        vision.shutdown();
        ZoyaOfflineLlmEngine.unload();
        tts.shutdown();
        chatExec.shutdownNow();
        try { if (spkModel != null) spkModel.close(); } catch (Exception ignored) {}
        try { if (voskModel != null) voskModel.close(); } catch (Exception ignored) {}
        try { if (sessionWakeLock != null && sessionWakeLock.isHeld()) sessionWakeLock.release(); } catch (Exception ignored) {}
        AbuzarBus.update(AbuzarBus.OrbState.IDLE, "Off");
        super.onDestroy();
    }
}
