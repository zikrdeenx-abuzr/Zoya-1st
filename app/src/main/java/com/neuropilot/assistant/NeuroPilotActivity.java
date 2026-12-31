package com.neuropilot.assistant;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import java.util.ArrayList;
import java.util.Locale;
import org.json.JSONObject;

/**
 * Combined JARVIS 3D Cosmic Globe + Zoya Unified Realtime AI Activity.
 * Upgraded from Jarvis-addon.zip: package fixed, null-safe lifecycle, wired directly
 * to ZoyaRealtimeEngine + ZoyaSecondBrain + AbuzarBus.
 */
public class NeuroPilotActivity extends Activity {
    public interface Reply { void send(String text); }
    public interface Brain { void ask(String question, String target, double lat, double lon, Reply reply); }
    public static volatile Brain brain;

    private WebView web;
    private TextToSpeech tts;
    private ZoyaFullDuplexVoiceEngine duplexVoice;
    private volatile boolean ttsReady = false;
    private volatile boolean destroyed = false;

    @Override
    protected void onCreate(Bundle b) {
        AppAppearance.apply(this);
        super.onCreate(b);
        duplexVoice = new ZoyaFullDuplexVoiceEngine(this, new ZoyaFullDuplexVoiceEngine.DuplexListener() {
            @Override public void onBargeInDetected() {
                js("window.onBargeIn&&window.onBargeIn({interrupted:true})");
                new Bridge().startVoiceCapture();
            }
            @Override public void onSpeakingStateChanged(boolean speaking) {
                js("window.onSpeakingState&&window.onSpeakingState({speaking:" + speaking + "})");
            }
            @Override public void onVoiceAmplitude(float level01) {
                AbuzarBus.voiceLevel = level01;
            }
        });
        tts = new TextToSpeech(getApplicationContext(), status -> {
            if (status == TextToSpeech.SUCCESS && tts != null) {
                tts.setLanguage(new Locale("hi", "IN"));
                ttsReady = true;
            }
        });
        web = new WebView(this);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setGeolocationEnabled(true);
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
                cb.invoke(origin, true, false);
            }
        });
        web.addJavascriptInterface(new Bridge(), "NeuroPilot");
        setContentView(web);
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            }, 1);
        }
        web.loadUrl("file:///android_asset/globe_hud/index.html");
    }

    private void js(String code) {
        ZoyaRealtimeEngine.runMain(() -> {
            if (!destroyed && web != null) web.evaluateJavascript(code, null);
        });
    }

    private void answer(String text) {
        String safe = text == null ? "" : text;
        js("window.onGlobeAskReply(" + JSONObject.quote(safe) + ")");
        if (duplexVoice != null) {
            duplexVoice.speakSentence(safe, true);
        } else {
            ZoyaRealtimeEngine.runMain(() -> {
                if (!destroyed && ttsReady && tts != null) {
                    tts.speak(safe, TextToSpeech.QUEUE_FLUSH, null, "jarvis");
                }
            });
        }
    }

    final class Bridge {
        @JavascriptInterface
        public void fetchGlobeIntel(double lat, double lon, String city) {
            // Open-Meteo live fallback runs automatically in globe_hud/index.html
        }

        @JavascriptInterface
        public void askGlobeAi(String query, String target, double lat, double lon) {
            if (destroyed || query == null || query.isBlank()) return;
            Brain custom = brain;
            if (custom != null) {
                ZoyaRealtimeEngine.runNet(() -> custom.ask(query, target, lat, lon, NeuroPilotActivity.this::answer));
                return;
            }
            String locHint = (lat == 0.0 && lon == 0.0)
                ? ("Cosmic target/mode: " + target)
                : ("Location/Target: " + target + " (" + String.format(Locale.US, "%.2f, %.2f", lat, lon) + ")");
            String sys = "You are NeuroPilot JARVIS + Zoya Unified AI. Give a sharp, factual 3-4 line response in clean Hinglish/Hindi for " + locHint + ".";
            ZoyaRealtimeEngine.runSmartAgent(
                NeuroPilotActivity.this, sys, query, 280, 0.35,
                new ZoyaStreamingBrain.StreamListener() {
                    private long lastUiEmitMs = 0L;
                    @Override
                    public void onToken(String delta, String fullSoFar, long ttftMs) {
                        long now = SystemClock.elapsedRealtime();
                        if (now - lastUiEmitMs >= 40L) {
                            lastUiEmitMs = now;
                            js("window.onGlobeAskReply(" + JSONObject.quote(fullSoFar) + ")");
                        }
                    }

                    @Override
                    public void onSentence(String sentence, boolean isFirst) {
                        if (destroyed || sentence == null || sentence.isBlank()) return;
                        if (duplexVoice != null) {
                            duplexVoice.speakSentence(sentence, isFirst);
                        } else {
                            ZoyaRealtimeEngine.runMain(() -> {
                                if (!destroyed && ttsReady && tts != null) {
                                    int mode = isFirst ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD;
                                    tts.speak(sentence, mode, null, "jarvis_stream");
                                }
                            });
                        }
                    }

                    @Override
                    public void onComplete(AbuzarBrainApi.Reply rep, long ttftMs, long totalMs) {
                        String text = rep.ok()
                            ? (rep.text() + "\n⚡ " + rep.modelUsed() + " · " + ttftMs + "ms")
                            : ("⚠️ " + rep.text());
                        js("window.onGlobeAskReply(" + JSONObject.quote(text) + ")");
                    }
                },
                new ZoyaAutonomousReActEngine.AgentListener() {
                    @Override
                    public void onStep(int step, String statusText) {
                        js("window.onGlobeAskReply(" + JSONObject.quote(statusText) + ")");
                    }

                    @Override
                    public void onComplete(AbuzarBrainApi.Reply rep, int stepsUsed, long totalMs) {
                        String text = rep.ok()
                            ? (rep.text() + "\n🤖 ReAct (" + stepsUsed + " steps) · " + totalMs + "ms")
                            : ("⚠️ " + rep.text());
                        answer(text);
                    }
                }
            );
        }

        @JavascriptInterface
        public void saveGlobeToSecondBrain(String title, String text) {
            ZoyaRealtimeEngine.runFast(() -> {
                String saved = ZoyaSecondBrain.saveResearchNote(NeuroPilotActivity.this, title, text);
                if (!saved.isEmpty()) {
                    AbuzarBus.log("sys", "🌍 JARVIS Intel saved: " + saved);
                }
            });
        }

        @JavascriptInterface
        public String getRealtimeTelemetry() {
            return ZoyaRealtimeEngine.telemetryJson(NeuroPilotActivity.this);
        }

        @JavascriptInterface
        public boolean toggleDuplexMode() {
            if (duplexVoice == null) return false;
            boolean next = !duplexVoice.isDuplexEnabled();
            duplexVoice.setDuplexEnabled(next);
            return next;
        }

        @JavascriptInterface
        public boolean toggleWakeDaemon() {
            if (ZoyaWakeWordDaemon.isRunning()) { ZoyaWakeWordDaemon.stop(); return false; }
            return ZoyaWakeWordDaemon.start(NeuroPilotActivity.this, null, new ZoyaWakeWordDaemon.WakeListener() {
                @Override public void onWakeWordDetected(String phrase, String persona) {
                    js("window.onWakeWord&&window.onWakeWord({phrase:" + JSONObject.quote(phrase) + "})");
                    if (duplexVoice != null) duplexVoice.interruptAll();
                    startVoiceCapture();
                }
                @Override public void onProactiveAlert(String title, String message) {
                    answer("🔔 " + title + ": " + message);
                }
            });
        }

        @JavascriptInterface
        public void startVoiceCapture() {
            ZoyaRealtimeEngine.runMain(() -> {
                Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN");
                try { startActivityForResult(i, 7); }
                catch (Exception e) { answer("Is phone me voice input nahin mila."); }
            });
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != 7 || result != RESULT_OK || data == null) return;
        ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (r != null && !r.isEmpty()) js("window.onGlobeVoice(" + JSONObject.quote(r.get(0)) + ")");
    }

    @Override protected void onPause() { super.onPause(); if (web != null) web.onPause(); if (duplexVoice != null) duplexVoice.interruptAll(); if (tts != null) tts.stop(); }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }
    @Override
    protected void onDestroy() {
        destroyed = true;
        if (duplexVoice != null) { duplexVoice.destroy(); duplexVoice = null; }
        if (tts != null) { tts.stop(); tts.shutdown(); tts = null; }
        if (web != null) { web.removeJavascriptInterface("NeuroPilot"); ViewParent vp = web.getParent(); if (vp instanceof ViewGroup) ((ViewGroup) vp).removeView(web); web.destroy(); web = null; }
        super.onDestroy();
    }
}
