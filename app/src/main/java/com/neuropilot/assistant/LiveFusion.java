package com.neuropilot.assistant;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.*;
import android.speech.*;
import android.widget.*;
import com.neuropilot.core.*;
import java.util.ArrayList;
import java.util.function.BooleanSupplier;

/** All state belongs to the lab's main thread. One recognition request per tap. */
final class LiveFusion {
    static final String MODE = "live_fusion", AT = "fusion_match_at";
    private final Activity owner;
    private final FusionWindow.Source sensor;
    private final BooleanSupplier cameraReady;
    private final TextView state;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private FusionWindow attempt;
    private SpeechRecognizer speech;

    LiveFusion(Activity owner, LinearLayout root, FusionWindow.Source sensor, BooleanSupplier cameraReady) {
        this.owner = owner;
        this.sensor = sensor;
        this.cameraReady = cameraReady;
        Button listen = new Button(owner);
        listen.setText("Listen once while tracking");
        root.addView(listen);
        state = new TextView(owner);
        state.setText("Start camera and finish any calibration first.");
        root.addView(state);
        listen.setOnClickListener(v -> begin());
    }

    void stop() {
        if (attempt != null) attempt.cancel();
        attempt = null;
        handler.removeCallbacksAndMessages(null);
        releaseSpeech();
        state.setText("Microphone off.");
    }
    private void releaseSpeech() {
        SpeechRecognizer old = speech;
        speech = null;
        if (old != null) {
            try { old.cancel(); } finally { old.destroy(); }
        }
    }
    private void begin() {
        stop();
        if (!LocalSettings.actionAllowed(owner)) return;
        if (owner.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            owner.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1620);
            state.setText("After granting microphone access, restart tracking and tap Listen.");
            return;
        }
        if (!cameraReady.getAsBoolean()) {
            state.setText("Camera or calibration is not ready.");
            return;
        }
        try {
            if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(owner)) {
                state.setText("On-device recognition unavailable. Use sequential typed fusion.");
                return;
            }
            FusionWindow current = new FusionWindow(sensor,SystemClock.elapsedRealtime());
            attempt = current;
            speech = SpeechRecognizer.createOnDeviceSpeechRecognizer(owner);
            speech.setRecognitionListener(new RecognitionListener() {
                public void onResults(Bundle data) {
                    if (attempt != current || speech == null) return;
                    ArrayList<String> words = data == null ? null : data.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    float[] scores = data == null ? null : data.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES);
                    long at = SystemClock.elapsedRealtime();
                    FusionPolicy.Proposal p = FusionPolicy.propose(words == null || words.isEmpty() ? null : words.get(0),FusionPolicy.Source.VOICE,at);
                    releaseSpeech();
                    accept(new FusionWindow.Event(FusionWindow.Source.VOICE,p == null ? -1 : FusionPolicy.TILES.indexOf(p.command()),at,
                            scores == null || scores.length == 0 ? -1 : scores[0]));
                }
                public void onError(int code) { if (attempt == current && speech != null) { stop(); state.setText("Voice unavailable. Tap Listen to retry."); } }
                public void onReadyForSpeech(Bundle b) {}
                public void onBeginningOfSpeech() {}
                public void onRmsChanged(float v) {}
                public void onBufferReceived(byte[] b) {}
                public void onEndOfSpeech() {}
                public void onPartialResults(Bundle b) {}
                public void onEvent(int e,Bundle b) {}
            });
            speech.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE,LocalSettings.language(owner))
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1));
            state.setText("Speak and select the same tile within three seconds.");
            handler.postDelayed(() -> { if (current == attempt) stop(); },FusionWindow.ATTEMPT_MS);
        } catch (RuntimeException e) { stop(); state.setText("Local speech service unavailable."); }
    }
    void select(int tile,long at) {
        accept(new FusionWindow.Event(sensor,tile,at,-1));
    }
    private void accept(FusionWindow.Event event) {
        if (attempt == null) return;
        if (!LocalSettings.actionAllowed(owner) || !cameraReady.getAsBoolean()) { stop(); return; }
        long now = SystemClock.elapsedRealtime();
        switch (attempt.accept(event,now)) {
            case MATCH -> {
                stop();
                owner.setResult(Activity.RESULT_OK,new Intent().putExtra(FusionActivity.TILE,event.tile()).putExtra(AT,now));
                owner.finish();
            }
            case REJECTED -> { stop(); state.setText("Inputs conflicted, expired or had low confidence. Retry."); }
            case WAITING -> state.setText("One input received. Waiting for the other.");
            case IGNORED -> { }
        }
    }
}
