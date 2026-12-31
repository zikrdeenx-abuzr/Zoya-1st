package com.neuropilot.assistant;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Base64;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker;
import com.neuropilot.core.EyePolicy;
import com.neuropilot.core.GesturePolicy;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

final class AbuzarVisionEngine {
    enum GestureAction {
        START_LIVE,
        STOP_ALL,
        TOGGLE_WATCH,
        SWIPE_NEXT,
        SWIPE_PREV,
        SWIPE_UP,
        SWIPE_DOWN,
        CONFIRM_NOD,
        CANCEL_SHAKE,
        TOGGLE_AUDIO,
        FINGER_ONE,
        FINGER_TWO,
        FINGER_THREE,
        FIST_CLOSE,
        FIST_OPEN_BURST,
        PALM_HOLD,
        EYE_DOUBLE_BLINK,
        EYE_LONG_BLINK,
        EYE_TRIPLE_BLINK
    }

    private final Context ctx;
    private final AbuzarVault vault;
    private final AbuzarBrainApi brainApi;
    private final Consumer<String> onWatchAlert;
    private final Consumer<GestureAction> onGesture;
    private final ExecutorService camExec = Executors.newSingleThreadExecutor();
    private final ExecutorService netExec = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final GesturePolicy gestureGate = new GesturePolicy();

    private ProcessCameraProvider provider;
    private volatile Camera boundCamera;
    private HandLandmarker handModel;
    private FaceLandmarker faceModel;
    private volatile Bitmap latestBitmap;
    private final Object bmpLock = new Object();
    private volatile boolean running = false;
    private volatile boolean useFront = false;
    boolean isFront() { return useFront; }
    private volatile boolean watchEnabled = false;
    private volatile boolean handEnabled = false;
    private volatile boolean eyeEnabled = false;
    private volatile boolean faceSentryEnabled = false;
    private volatile boolean faceEnrollMode = false;
    private volatile Consumer<EyePolicy.Point[]> onFaceLandmarks;

    private int[] prevSig;
    private int watchChecks = 0;
    private long lastAnalyzeMs = 0L;
    private long lastActionMs = 0L;
    private long lastHudMs = 0L;

    private double swipeStartX = -1;
    private double swipeStartY = -1;
    private long swipeStartMs = 0L;
    private long palmHoldStartMs = -1L;
    private long fistHoldStartMs = -1L;
    private long lastFistSeenMs = 0L;
    private int stableFingerCount = -1;
    private int stableFingerFrames = 0;
    private long fingerHoldStartMs = -1L;
    private long handLostMs = 0L;

    private double baseOpen = -1;
    private long blinkStartMs = -1;
    private long lastBlinkEndMs = 0L;
    private int recentBlinkCount = 0;
    private double baseEyeX = 0, baseEyeY = 0;
    private double baseHeadX = 0, baseHeadY = 0;
    private boolean faceCalibrated = false;
    private int holdDir = 0;
    private long holdDirStartMs = 0L;

    private final Runnable watchTick = new Runnable() {
        @Override
        public void run() {
            if (!watchEnabled || !running) return;
            evaluateWatch();
            main.postDelayed(this, 10_000L);
        }
    };

    AbuzarVisionEngine(Context ctx, AbuzarVault vault, Consumer<String> onWatchAlert, Consumer<GestureAction> onGesture) {
        this.ctx = ctx.getApplicationContext();
        this.vault = vault;
        this.brainApi = new AbuzarBrainApi(this.ctx, vault);
        this.onWatchAlert = onWatchAlert;
        this.onGesture = onGesture;
    }

    boolean isRunning() { return running; }
    boolean isWatchEnabled() { return watchEnabled; }
    boolean isHandEnabled() { return handEnabled; }
    boolean isEyeEnabled() { return eyeEnabled; }
    boolean isFaceSentryEnabled() { return faceSentryEnabled; }
    void setFaceLandmarkListener(Consumer<EyePolicy.Point[]> cb) { this.onFaceLandmarks = cb; }
    void setFaceSentry(LifecycleOwner owner, boolean enable) {
        faceSentryEnabled = enable;
        AbuzarBus.faceSentryActive = enable;
        if (enable) {
            stopWatch();
            if (!running || !useFront) startCamera(owner, true);
        } else if (!eyeEnabled && !handEnabled && !faceEnrollMode && !watchEnabled && !AbuzarBus.liveActive) {
            stopCamera();
        }
        AbuzarBus.notifyListeners();
    }
    void setFaceEnrollMode(LifecycleOwner owner, boolean enable) {
        faceEnrollMode = enable;
        AbuzarBus.faceEnrolling = enable;
        if (enable) {
            stopWatch();
            if (!running || !useFront) startCamera(owner, true);
        } else if (!eyeEnabled && !handEnabled && !faceSentryEnabled && !watchEnabled && !AbuzarBus.liveActive) {
            stopCamera();
        }
        AbuzarBus.notifyListeners();
    }

    String setFlashlight(boolean on) {
        try {
            if (running && !useFront && boundCamera != null && boundCamera.getCameraInfo().hasFlashUnit()) {
                boundCamera.getCameraControl().enableTorch(on);
                return on ? "Torch turned on" : "Torch turned off";
            }
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return "Camera service not found";
            for (String id : cm.getCameraIdList()) {
                Boolean hasFlash = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(hasFlash)) {
                    cm.setTorchMode(id, on);
                    return on ? "Torch turned on" : "Torch turned off";
                }
            }
            return "No flash found on this phone";
        } catch (Exception e) {
            return "Could not control the torch";
        }
    }

    void startCamera(LifecycleOwner owner, boolean front) {
        useFront = front;
        var future = ProcessCameraProvider.getInstance(ctx);
        future.addListener(() -> {
            try {
                ProcessCameraProvider p = future.get();
                provider = p;
                p.unbindAll();
                ImageAnalysis analysis = new ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setTargetResolution(new android.util.Size(640, 480))
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build();
                analysis.setAnalyzer(camExec, this::analyzeFrame);
                CameraSelector selector = front ? CameraSelector.DEFAULT_FRONT_CAMERA : CameraSelector.DEFAULT_BACK_CAMERA;
                boundCamera = p.bindToLifecycle(owner, selector, analysis);
                running = true;
                AbuzarBus.cameraActive = true;
                AbuzarBus.notifyListeners();
            } catch (Exception e) {
                AbuzarBus.log("sys", "Could not start the camera: " + e.getMessage());
            }
        }, ContextCompat.getMainExecutor(ctx));
    }

    void stopCamera() {
        stopWatch();
        handEnabled = false;
        eyeEnabled = false;
        faceSentryEnabled = false;
        faceEnrollMode = false;
        AbuzarBus.handGestureActive = false;
        AbuzarBus.eyeGestureActive = false;
        AbuzarBus.faceSentryActive = false;
        AbuzarBus.faceEnrolling = false;
        AbuzarBus.setGestureInfo("Gestures: off");
        running = false;
        boundCamera = null;
        AbuzarBus.cameraActive = false;
        main.post(() -> {
            try { if (provider != null) provider.unbindAll(); } catch (Exception ignored) {}
        });
        synchronized (bmpLock) { latestBitmap = null; }
        AbuzarBus.notifyListeners();
    }

    void startWatch(LifecycleOwner owner) {
        handEnabled = false;
        eyeEnabled = false;
        faceSentryEnabled = false;
        faceEnrollMode = false;
        AbuzarBus.handGestureActive = false;
        AbuzarBus.eyeGestureActive = false;
        AbuzarBus.faceSentryActive = false;
        AbuzarBus.faceEnrolling = false;
        if (!running || useFront) startCamera(owner, false);
        watchEnabled = true;
        watchChecks = 0;
        prevSig = null;
        AbuzarBus.watchActive = true;
        AbuzarBus.update(AbuzarBus.OrbState.WATCH, "Smart watch mode active");
        main.removeCallbacks(watchTick);
        main.postDelayed(watchTick, 4000L);
    }

    void stopWatch() {
        watchEnabled = false;
        AbuzarBus.watchActive = false;
        main.removeCallbacks(watchTick);
        if (!AbuzarBus.liveActive && !handEnabled && !eyeEnabled) {
            AbuzarBus.update(AbuzarBus.OrbState.IDLE, "Ready");
        }
    }

    void setHandGestures(LifecycleOwner owner, boolean enable) {
        handEnabled = enable;
        AbuzarBus.handGestureActive = enable;
        gestureGate.reset();
        swipeStartX = -1;
        swipeStartY = -1;
        palmHoldStartMs = -1L;
        fistHoldStartMs = -1L;
        if (enable) {
            stopWatch();
            if (!running || !useFront) startCamera(owner, true);
            AbuzarBus.update(AbuzarBus.OrbState.GESTURE, "Hand gestures active (Front Cam)");
            AbuzarBus.setGestureInfo("Hand ON: 1☝️=Wake | 2✌️=Play/Pause | 3🤟=Next/Screen | ✊=Mute | ✊→🖐️=Live | 🖐️=Stop");
        } else if (!eyeEnabled) {
            AbuzarBus.setGestureInfo("Gestures: off");
            if (!watchEnabled && !AbuzarBus.liveActive) stopCamera();
        }
        AbuzarBus.notifyListeners();
    }

    void setEyeGestures(LifecycleOwner owner, boolean enable) {
        eyeEnabled = enable;
        AbuzarBus.eyeGestureActive = enable;
        baseOpen = -1;
        blinkStartMs = -1;
        lastBlinkEndMs = 0L;
        faceCalibrated = false;
        holdDir = 0;
        if (enable) {
            stopWatch();
            if (!running || !useFront) startCamera(owner, true);
            AbuzarBus.update(AbuzarBus.OrbState.GESTURE, "Eye & Head tracking active (Front Cam)");
            AbuzarBus.setGestureInfo("Eye ON: Blink×2=Live | LongBlink=Play/Pause | Blink×3=Home | Look U/D=Vol");
        } else if (!handEnabled) {
            AbuzarBus.setGestureInfo("Gestures: off");
            if (!watchEnabled && !AbuzarBus.liveActive) stopCamera();
        }
        AbuzarBus.notifyListeners();
    }

    private void analyzeFrame(ImageProxy proxy) {
        Bitmap raw = null;
        Bitmap rotated = null;
        try {
            raw = proxy.toBitmap();
            int deg = proxy.getImageInfo().getRotationDegrees();
            if (deg != 0) {
                Matrix m = new Matrix();
                m.postRotate(deg);
                rotated = Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), m, true);
            } else {
                rotated = raw;
            }
            Bitmap nextBmp = rotated.copy(Bitmap.Config.ARGB_8888, false);
            synchronized (bmpLock) { latestBitmap = nextBmp; }

            long now = SystemClock.elapsedRealtime();
            if ((handEnabled || eyeEnabled || faceSentryEnabled || faceEnrollMode) && now - lastAnalyzeMs >= 70L) {
                lastAnalyzeMs = now;
                if (handEnabled) processHand(rotated, now);
                if (eyeEnabled || faceSentryEnabled || faceEnrollMode) processFace(rotated, now);
            }
        } catch (Exception ignored) {
        } finally {
            if (rotated != null && rotated != raw && !rotated.isRecycled()) rotated.recycle();
            if (raw != null && !raw.isRecycled()) raw.recycle();
            proxy.close();
        }
    }

    private void processHand(Bitmap bmp, long now) {
        MPImage mp = null;
        try {
            if (handModel == null) {
                handModel = HandLandmarker.createFromOptions(ctx, HandLandmarker.HandLandmarkerOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath("hand_landmarker.task").build())
                    .setRunningMode(RunningMode.VIDEO)
                    .setNumHands(1)
                    .setMinHandDetectionConfidence(0.45f)
                    .setMinHandPresenceConfidence(0.45f)
                    .setMinTrackingConfidence(0.45f)
                    .build());
            }
            mp = new BitmapImageBuilder(bmp).build();
            var res = handModel.detectForVideo(mp, now);
            if (res.landmarks().isEmpty()) {
                if (handLostMs == 0L) handLostMs = now;
                if (now - handLostMs > 450L) {
                    swipeStartX = -1;
                    swipeStartY = -1;
                    palmHoldStartMs = -1L;
                    fistHoldStartMs = -1L;
                }
                return;
            }
            handLostMs = 0L;
            var lm = res.landmarks().get(0);
            if (lm.size() < 21) return;

            double palmX = 1.0 - lm.get(9).x();
            double palmY = lm.get(9).y();

            GesturePolicy.Point[] pts = new GesturePolicy.Point[21];
            for (int i = 0; i < 21; i++) pts[i] = new GesturePolicy.Point(lm.get(i).x(), lm.get(i).y());
            GesturePolicy.Frame frame = GesturePolicy.classify(pts, (double) bmp.getWidth() / bmp.getHeight());
            String poseName = (frame != null && frame.pose() != null) ? frame.pose().name() : "HAND";

            if (now - lastHudMs > 320L && now - lastActionMs > 900L) {
                lastHudMs = now;
                AbuzarBus.setGestureInfo("Hand ✓ (" + poseName + ") | Slide U/D/L/R");
            }

            if (swipeStartX < 0 || now - swipeStartMs > 850L) {
                swipeStartX = palmX;
                swipeStartY = palmY;
                swipeStartMs = now;
            } else {
                double dx = palmX - swipeStartX;
                double dy = palmY - swipeStartY;
                if (now - lastActionMs > 1800L) {
                    if (Math.abs(dx) >= 0.19 && Math.abs(dx) > Math.abs(dy) * 1.25) {
                        lastActionMs = now;
                        swipeStartX = -1;
                        swipeStartY = -1;
                        if (dx > 0) {
                            AbuzarBus.setGestureInfo("Hand Swipe RIGHT → Talk / Live");
                            emitGesture(GestureAction.SWIPE_NEXT);
                        } else {
                            AbuzarBus.setGestureInfo("Hand Swipe LEFT → Quiet / Stop");
                            emitGesture(GestureAction.SWIPE_PREV);
                        }
                        return;
                    }
                    if (Math.abs(dy) >= 0.17 && Math.abs(dy) > Math.abs(dx) * 1.25) {
                        lastActionMs = now;
                        swipeStartX = -1;
                        swipeStartY = -1;
                        if (dy < 0) {
                            AbuzarBus.setGestureInfo("Hand Swipe UP → Volume +");
                            emitGesture(GestureAction.SWIPE_UP);
                        } else {
                            AbuzarBus.setGestureInfo("Hand Swipe DOWN → Volume -");
                            emitGesture(GestureAction.SWIPE_DOWN);
                        }
                        return;
                    }
                }
            }

            int fingers = countExtendedFingers(pts);
            if (fingers == stableFingerCount) {
                stableFingerFrames++;
            } else {
                stableFingerCount = fingers;
                stableFingerFrames = 1;
                fingerHoldStartMs = now;
            }
            if (fingers == 0 && stableFingerFrames >= 2) {
                lastFistSeenMs = now;
            }

            if (now - lastHudMs > 300L && now - lastActionMs > 900L) {
                lastHudMs = now;
                String fTag = fingers == 0 ? "✊ FIST" : (fingers == 1 ? "☝️ 1-FINGER" : (fingers == 2 ? "✌️ 2-FINGERS" : (fingers == 3 ? "🤟 3-FINGERS" : "🖐️ PALM")));
                AbuzarBus.setGestureInfo("Hand ✓ " + fTag + " | Hold or Swipe U/D/L/R");
            }

            if (stableFingerFrames >= 3 && now - lastActionMs > 1250L) {
                if (fingers >= 4 && lastFistSeenMs > 0L && (now - lastFistSeenMs) <= 1150L) {
                    lastActionMs = now;
                    lastFistSeenMs = 0L;
                    palmHoldStartMs = -1L;
                    fistHoldStartMs = -1L;
                    AbuzarBus.setGestureInfo("✊→🖐️ Fist Open Burst → Zoya Wake & Live!");
                    emitGesture(GestureAction.FIST_OPEN_BURST);
                    return;
                }
                if (fingers == 1 && fingerHoldStartMs > 0L && (now - fingerHoldStartMs) >= 460L) {
                    lastActionMs = now;
                    fingerHoldStartMs = -1L;
                    AbuzarBus.setGestureInfo("☝️ 1 Finger → Wake Zoya & Live Talk");
                    emitGesture(GestureAction.FINGER_ONE);
                    return;
                }
                if (fingers == 2 && fingerHoldStartMs > 0L && (now - fingerHoldStartMs) >= 460L) {
                    lastActionMs = now;
                    fingerHoldStartMs = -1L;
                    AbuzarBus.setGestureInfo("✌️ 2 Fingers → Play / Pause Media");
                    emitGesture(GestureAction.FINGER_TWO);
                    return;
                }
                if (fingers == 3 && fingerHoldStartMs > 0L && (now - fingerHoldStartMs) >= 480L) {
                    lastActionMs = now;
                    fingerHoldStartMs = -1L;
                    AbuzarBus.setGestureInfo("🤟 3 Fingers → Next Track / Smart Screen Read");
                    emitGesture(GestureAction.FINGER_THREE);
                    return;
                }
                if (fingers == 0) {
                    if (fistHoldStartMs < 0) fistHoldStartMs = now;
                    else if (now - fistHoldStartMs >= 560L) {
                        lastActionMs = now;
                        fistHoldStartMs = -1L;
                        AbuzarBus.setGestureInfo("✊ Closed Fist → Mute / Pause");
                        emitGesture(GestureAction.FIST_CLOSE);
                        return;
                    }
                } else {
                    fistHoldStartMs = -1L;
                }
                if (fingers >= 4) {
                    if (palmHoldStartMs < 0) palmHoldStartMs = now;
                    else if (now - palmHoldStartMs >= 620L) {
                        lastActionMs = now;
                        palmHoldStartMs = -1L;
                        AbuzarBus.setGestureInfo("🖐️ Open Palm → Stop / Quiet All");
                        emitGesture(GestureAction.PALM_HOLD);
                        return;
                    }
                } else {
                    palmHoldStartMs = -1L;
                }
                if (frame != null && frame.pose() == GesturePolicy.Pose.PINCH) {
                    lastActionMs = now;
                    AbuzarBus.setGestureInfo("👌 Pinch → Start Live Voice");
                    emitGesture(GestureAction.START_LIVE);
                }
            }
        } catch (Throwable e) {
            handEnabled = false;
            AbuzarBus.handGestureActive = false;
            AbuzarBus.log("sys", "Hand model error: " + e.getMessage());
        } finally {
            if (mp != null) mp.close();
        }
    }

    private static int countExtendedFingers(GesturePolicy.Point[] pts) {
        if (pts == null || pts.length < 21) return -1;
        double wx = pts[0].x(), wy = pts[0].y();
        double palmScale = Math.hypot(pts[9].x() - wx, pts[9].y() - wy);
        if (palmScale < 0.02) return -1;
        int count = 0;
        int[][] pairs = {{8, 6}, {12, 10}, {16, 14}, {20, 18}};
        for (int[] p : pairs) {
            double dTip = Math.hypot(pts[p[0]].x() - wx, pts[p[0]].y() - wy);
            double dPip = Math.hypot(pts[p[1]].x() - wx, pts[p[1]].y() - wy);
            if (dTip > dPip * 1.14 && (dTip - dPip) > palmScale * 0.14) {
                count++;
            }
        }
        double dThumbPinky = Math.hypot(pts[4].x() - pts[17].x(), pts[4].y() - pts[17].y());
        double dIpPinky = Math.hypot(pts[3].x() - pts[17].x(), pts[3].y() - pts[17].y());
        if (dThumbPinky > dIpPinky * 1.16 && dThumbPinky > palmScale * 0.72) {
            count++;
        }
        return count;
    }

    private void processFace(Bitmap bmp, long now) {
        MPImage mp = null;
        try {
            if (faceModel == null) {
                faceModel = FaceLandmarker.createFromOptions(ctx, FaceLandmarker.FaceLandmarkerOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
                    .setRunningMode(RunningMode.VIDEO)
                    .setNumFaces(1)
                    .setMinFaceDetectionConfidence(0.45f)
                    .setMinFacePresenceConfidence(0.45f)
                    .setMinTrackingConfidence(0.45f)
                    .build());
            }
            mp = new BitmapImageBuilder(bmp).build();
            var res = faceModel.detectForVideo(mp, now);
            if (res.faceLandmarks().isEmpty()) return;
            var lm = res.faceLandmarks().get(0);
            if (lm.size() < 478) return;
            EyePolicy.Point[] pts = new EyePolicy.Point[478];
            for (int i = 0; i < 478; i++) pts[i] = new EyePolicy.Point(lm.get(i).x(), lm.get(i).y());
            Consumer<EyePolicy.Point[]> flCb = onFaceLandmarks;
            if ((faceSentryEnabled || faceEnrollMode) && flCb != null) flCb.accept(pts);
            if (!eyeEnabled) return;
            EyePolicy.Frame f = EyePolicy.extract(pts, (double) bmp.getWidth() / bmp.getHeight());
            if (f == null) return;

            double avgOpen = (f.openL() + f.openR()) * 0.5;
            if (baseOpen < 0 && avgOpen > 0.14) {
                baseOpen = avgOpen;
            } else if (baseOpen > 0 && avgOpen > baseOpen * 0.80) {
                baseOpen = baseOpen * 0.96 + avgOpen * 0.04;
            }

            if (!faceCalibrated) {
                baseEyeX = f.eyeX();
                baseEyeY = f.eyeY();
                baseHeadX = f.headX();
                baseHeadY = f.headY();
                faceCalibrated = true;
            }

            if (now - lastHudMs > 380L && now - lastActionMs > 900L) {
                lastHudMs = now;
                AbuzarBus.setGestureInfo("Eyes ✓ | Blink×2=Live | Look U/D/L/R");
            }

            if (baseOpen > 0) {
                if (avgOpen < baseOpen * 0.62) {
                    if (blinkStartMs < 0) blinkStartMs = now;
                } else if (blinkStartMs > 0) {
                    long dur = now - blinkStartMs;
                    blinkStartMs = -1;
                    if (dur >= 650L && dur <= 1850L && now - lastActionMs > 1800L) {
                        lastActionMs = now;
                        lastBlinkEndMs = 0L;
                        recentBlinkCount = 0;
                        AbuzarBus.setGestureInfo("👁️ Long Blink → Play / Pause or Stop");
                        emitGesture(GestureAction.EYE_LONG_BLINK);
                        return;
                    }
                    if (dur >= 65L && dur < 360L) {
                        if (lastBlinkEndMs > 0L && (now - lastBlinkEndMs) <= 950L) {
                            recentBlinkCount++;
                        } else {
                            recentBlinkCount = 1;
                        }
                        lastBlinkEndMs = now;
                        if (recentBlinkCount >= 3 && now - lastActionMs > 1500L) {
                            lastActionMs = now;
                            recentBlinkCount = 0;
                            lastBlinkEndMs = 0L;
                            AbuzarBus.setGestureInfo("👁️×3 Triple Blink → Home & Quiet");
                            emitGesture(GestureAction.EYE_TRIPLE_BLINK);
                            return;
                        }
                        if (recentBlinkCount == 2 && now - lastActionMs > 1400L) {
                            lastActionMs = now;
                            AbuzarBus.setGestureInfo("👁️×2 Double Blink → Wake Zoya Live!");
                            emitGesture(GestureAction.EYE_DOUBLE_BLINK);
                            return;
                        }
                    }
                }
            }

            double dEyeX = f.eyeX() - baseEyeX;
            double dEyeY = f.eyeY() - baseEyeY;
            double dHeadX = f.headX() - baseHeadX;
            double dHeadY = f.headY() - baseHeadY;

            double combX = dEyeX * 1.15 + dHeadX * 0.85;
            double combY = dEyeY * 1.15 + dHeadY * 0.90;

            int dir = 0;
            if (Math.abs(combX) >= 0.085 && Math.abs(combX) > Math.abs(combY) * 1.15) {
                dir = combX > 0 ? 1 : 2;
            } else if (Math.abs(combY) >= 0.068 && Math.abs(combY) > Math.abs(combX) * 1.15) {
                dir = combY < 0 ? 3 : 4;
            } else {
                baseEyeX = baseEyeX * 0.94 + f.eyeX() * 0.06;
                baseEyeY = baseEyeY * 0.94 + f.eyeY() * 0.06;
                baseHeadX = baseHeadX * 0.94 + f.headX() * 0.06;
                baseHeadY = baseHeadY * 0.94 + f.headY() * 0.06;
            }

            if (dir != 0) {
                if (dir != holdDir) {
                    holdDir = dir;
                    holdDirStartMs = now;
                } else if (now - holdDirStartMs >= 480L && now - lastActionMs > 2000L) {
                    lastActionMs = now;
                    holdDir = 0;
                    if (dir == 1) {
                        AbuzarBus.setGestureInfo("Eye/Head RIGHT → Talk / Live");
                        emitGesture(GestureAction.CONFIRM_NOD);
                    } else if (dir == 2) {
                        AbuzarBus.setGestureInfo("Eye/Head LEFT → Quiet / Stop");
                        emitGesture(GestureAction.CANCEL_SHAKE);
                    } else if (dir == 3) {
                        AbuzarBus.setGestureInfo("Eye/Head UP → Volume +");
                        emitGesture(GestureAction.SWIPE_UP);
                    } else {
                        AbuzarBus.setGestureInfo("Eye/Head DOWN → Volume -");
                        emitGesture(GestureAction.SWIPE_DOWN);
                    }
                }
            } else {
                holdDir = 0;
            }
        } catch (Throwable e) {
            eyeEnabled = false;
            AbuzarBus.eyeGestureActive = false;
            AbuzarBus.log("sys", "Face model error: " + e.getMessage());
        } finally {
            if (mp != null) mp.close();
        }
    }

    private void pulseHaptic() {
        try {
            Vibrator v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) {
                v.vibrate(VibrationEffect.createOneShot(45L, VibrationEffect.DEFAULT_AMPLITUDE));
            }
        } catch (Exception ignored) {}
    }

    private void emitGesture(GestureAction action) {
        pulseHaptic();
        main.post(() -> onGesture.accept(action));
    }

    Bitmap latestBitmapCopy() {
        synchronized (bmpLock) {
            if (latestBitmap == null || latestBitmap.isRecycled()) return null;
            return latestBitmap.copy(Bitmap.Config.ARGB_8888, false);
        }
    }

    String latestJpegBase64() {
        Bitmap src;
        synchronized (bmpLock) {
            if (latestBitmap == null || latestBitmap.isRecycled()) return null;
            src = latestBitmap.copy(Bitmap.Config.ARGB_8888, false);
        }
        try {
            int w = 640;
            int h = Math.max(1, (w * src.getHeight()) / Math.max(1, src.getWidth()));
            Bitmap scaled = Bitmap.createScaledBitmap(src, w, h, true);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG, 70, out);
            if (scaled != src) scaled.recycle();
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        }
    }

    private int[] sig16(Bitmap bmp) {
        Bitmap small = Bitmap.createScaledBitmap(bmp, 16, 16, true);
        int[] px = new int[256];
        small.getPixels(px, 0, 16, 0, 0, 16, 16);
        if (small != bmp) small.recycle();
        return px;
    }

    private boolean changed(int[] a, int[] b) {
        if (a == null || a.length != b.length) return true;
        long diff = 0;
        for (int i = 0; i < a.length; i++) {
            diff += Math.abs(Color.red(a[i]) - Color.red(b[i]));
            diff += Math.abs(Color.green(a[i]) - Color.green(b[i]));
            diff += Math.abs(Color.blue(a[i]) - Color.blue(b[i]));
        }
        return (diff / (a.length * 3.0)) > 12.0;
    }

    private void evaluateWatch() {
        if (AbuzarBus.liveActive) return;
        Bitmap bmp;
        synchronized (bmpLock) {
            if (latestBitmap == null || latestBitmap.isRecycled()) return;
            bmp = latestBitmap.copy(Bitmap.Config.ARGB_8888, false);
        }
        int[] sig;
        try { sig = sig16(bmp); } catch (Exception e) { return; }
        if (!changed(prevSig, sig)) return;
        prevSig = sig;
        if (++watchChecks > 150) {
            stopWatch();
            AbuzarBus.log("sys", "Watch mode stopped after 150 checks to save the free limit.");
            return;
        }
        String b64 = latestJpegBase64();
        String key = vault.apiKey();
        if (b64 == null || key.isBlank() || !AbuzarNet.isOnline(ctx)) return;
        netExec.execute(() -> {
            try {
                String prompt = "This is the latest camera image. If there is any danger or unusual event (fire, smoke, vehicle, animal, a fall, an unknown person), give a warning in 1 short sentence. Otherwise write only OK.";
                AbuzarBrainApi.Reply reply = brainApi.generate(prompt, b64, false, 120, 0.3);
                if (reply.ok()) {
                    String text = reply.text().trim();
                    if (!text.isEmpty() && !text.toLowerCase().startsWith("ok")) {
                        AbuzarBus.log("ai", "⚠ " + text);
                        main.post(() -> onWatchAlert.accept(text));
                    }
                }
            } catch (Exception ignored) {}
        });
    }

    void shutdown() {
        stopCamera();
        try { if (handModel != null) handModel.close(); } catch (Exception ignored) {}
        try { if (faceModel != null) faceModel.close(); } catch (Exception ignored) {}
        camExec.shutdownNow();
        netExec.shutdownNow();
    }
}
