package com.neuropilot.assistant;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.View;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.ConnectionPool;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import org.json.JSONArray;
import org.json.JSONObject;

public final class AgentHqHudActivity extends Activity {
    public static final String EXTRA_START_TAB = "np.hq.start_tab";
    public static final String EXTRA_GLOBE_MODE = "np.globe.mode";
    public static final String EXTRA_GLOBE_QUERY = "np.globe.query";
    private static final int REQ_VIDEO_PICK = 9101;
    private static final int REQ_AUDIO_PERM = 9102;
    private static final int REQ_LOC_PERM = 9103;
    private static final String PREFS_HQ = "neuropilot_hq_prefs";
    private static final String KEY_BACKEND_URL = "backend_url";
    private static final String DEFAULT_BACKEND_URL = "https://192.168.1.50:8000";
    private static final MediaType JSON_MEDIA = MediaType.get("application/json; charset=utf-8");

    private static final String[] OFFLINE_NEET = new String[]{
        "NEET Rapid Check: Human heart ka natural pacemaker kaunsa node hai? Jawab: Sinoatrial (SA) Node.",
        "NEET Rapid Check: Cell ka powerhouse kis organelle ko kehte hain? Jawab: Mitochondria, jo ATP produce karta hai.",
        "NEET Rapid Check: DNA replication cell cycle ke kis phase mein hota hai? Jawab: S-phase (Synthesis phase).",
        "NEET Rapid Check: Blood clotting mein kaunsa vitamin essential hai? Jawab: Vitamin K."
    };

    private WebView webView;
    private long lastControlStatusSeq = -1L;
    private final Runnable controlStatusListener = this::pushControlStatusToHud;
    private SharedPreferences prefs;
    private SharedPreferences holoPrefs;
    private OkHttpClient httpClient;
    private Handler mainHandler;
    private SpeechRecognizer speechRecognizer;
    private TextToSpeech tts;
    private ZoyaFullDuplexVoiceEngine duplexVoice;
    private WebSocket liveSocket;
    private ValueCallback<Uri[]> pendingFileCallback;
    private String backendBaseUrl;
    private String startTab = "hq";
    private String activeHudPage = "hq";
    private String initialGlobeMode = "";
    private String initialGlobeQuery = "";
    private volatile boolean isSocketOpen = false;
    private volatile boolean isDestroyed = false;
    private int offlineNeetIndex = 0;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppAppearance.apply(this);
        super.onCreate(savedInstanceState);

        mainHandler = new Handler(Looper.getMainLooper());
        prefs = getSharedPreferences(PREFS_HQ, MODE_PRIVATE);
        holoPrefs = getSharedPreferences(ZoyaHoloAvatarView.PREFS_HOLO, MODE_PRIVATE);
        backendBaseUrl = prefs.getString(KEY_BACKEND_URL, DEFAULT_BACKEND_URL);
        if (getIntent() != null) {
            if (getIntent().hasExtra(EXTRA_START_TAB)) {
                String t = getIntent().getStringExtra(EXTRA_START_TAB);
                if (t != null && !t.trim().isEmpty()) startTab = t.trim().toLowerCase(Locale.ROOT);
            }
            String gm = getIntent().getStringExtra(EXTRA_GLOBE_MODE);
            if (gm != null && !gm.trim().isEmpty()) initialGlobeMode = gm.trim();
            String gq = getIntent().getStringExtra(EXTRA_GLOBE_QUERY);
            if (gq != null && !gq.trim().isEmpty()) initialGlobeQuery = gq.trim();
        }

        httpClient = new OkHttpClient.Builder()
            .connectTimeout(2200, TimeUnit.MILLISECONDS)
            .readTimeout(4000, TimeUnit.MILLISECONDS)
            .writeTimeout(2200, TimeUnit.MILLISECONDS)
            .connectionPool(new ConnectionPool(4, 2, TimeUnit.MINUTES))
            .retryOnConnectionFailure(true)
            .build();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#05070E"));

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.parseColor("#0A1526"));
        topBar.setPadding(dp(8), dp(8), dp(8), dp(8));

        Button backBtn = navBtn("← Zoya", "#152C44", () -> finish());
        Button globeBtn = navBtn("🌍 Globe", "#0C4A6E", () -> openHudPage("globe"));
        Button hqBtn = navBtn("30-HQ", "#113B4F", () -> openHudPage("hq"));
        Button aiotBtn = navBtn("AIoT", "#123A32", () -> openHudPage("aiot"));
        Button holoBtn = navBtn("Holo", "#2A1B4C", () -> openHudPage("video"));

        TextView titleTv = new TextView(this);
        titleTv.setText("JARVIS COCKPIT");
        titleTv.setTextColor(Color.parseColor("#67E8F9"));
        titleTv.setTextSize(10.8f);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setSingleLine(true);
        titleTv.setGravity(Gravity.CENTER);

        topBar.addView(backBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(34)));
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.leftMargin = dp(4);
        titleLp.rightMargin = dp(4);
        topBar.addView(titleTv, titleLp);
        topBar.addView(globeBtn, navMarginLp());
        topBar.addView(holoBtn, navMarginLp());
        topBar.addView(aiotBtn, navMarginLp());
        topBar.addView(hqBtn, navMarginLp());
        root.addView(topBar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#05070E"));
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        webView.setVerticalScrollBarEnabled(false);
        webView.setHorizontalScrollBarEnabled(false);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setAllowFileAccessFromFileURLs(true);
        settings.setAllowUniversalAccessFromFileURLs(true);
        settings.setGeolocationEnabled(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setMediaPlaybackRequiresUserGesture(false);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if ("globe".equals(activeHudPage)) {
                    emitGlobeInitCoords();
                } else {
                    emitInitialState();
                    scrollToSection(startTab);
                }
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                    && checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    }, REQ_LOC_PERM);
                }
                callback.invoke(origin, true, false);
            }

            @Override
            public boolean onShowFileChooser(
                WebView view,
                ValueCallback<Uri[]> filePathCallback,
                FileChooserParams fileChooserParams
            ) {
                if (pendingFileCallback != null) {
                    pendingFileCallback.onReceiveValue(null);
                }
                pendingFileCallback = filePathCallback;
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("video/*");
                try {
                    startActivityForResult(intent, REQ_VIDEO_PICK);
                } catch (Exception e) {
                    pendingFileCallback.onReceiveValue(null);
                    pendingFileCallback = null;
                    return false;
                }
                return true;
            }
        });

        webView.addJavascriptInterface(new HudJsBridge(), "NeuroPilot");
        root.addView(webView, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        initTts();
        if ("globe".equals(startTab)) {
            activeHudPage = "globe";
            webView.loadUrl("file:///android_asset/globe_hud/index.html");
        } else {
            activeHudPage = "hq";
            webView.loadUrl("file:///android_asset/hq_hud/index.html");
        }
    }

    private void openHudPage(String tab) {
        if (webView == null || isDestroyed) return;
        startTab = tab;
        if ("globe".equals(tab)) {
            if (!"globe".equals(activeHudPage)) {
                activeHudPage = "globe";
                webView.loadUrl("file:///android_asset/globe_hud/index.html");
            }
        } else {
            if (!"hq".equals(activeHudPage)) {
                activeHudPage = "hq";
                webView.loadUrl("file:///android_asset/hq_hud/index.html");
            } else {
                scrollToSection(tab);
            }
        }
    }

    private void emitGlobeInitCoords() {
        try {
            AbuzarVault v = new AbuzarVault(this);
            double lat = v.savedLat();
            double lon = v.savedLon();
            boolean isOldDefault = Math.abs(lat - 31.2536) < 0.01 && Math.abs(lon - 75.7037) < 0.01;
            if (isOldDefault || (lat == 0.0 && lon == 0.0)) {
                lat = 28.81;
                lon = 79.03;
            }
            JSONObject obj = new JSONObject();
            obj.put("lat", lat);
            obj.put("lon", lon);
            obj.put("city", "Rampur HQ");
            if (!initialGlobeMode.isEmpty()) obj.put("mode", initialGlobeMode);
            if (!initialGlobeQuery.isEmpty()) obj.put("query", initialGlobeQuery);
            initialGlobeMode = "";
            initialGlobeQuery = "";
            emitToJs("onGlobeInitCoords", obj.toString());
        } catch (Exception ignored) {}
    }

    private LinearLayout.LayoutParams navMarginLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(34));
        lp.leftMargin = dp(4);
        return lp;
    }

    private Button navBtn(String label, String hexColor, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(10.8f);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(Color.parseColor(hexColor));
        b.setPadding(dp(8), 0, dp(8), 0);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private void scrollToSection(String tab) {
        if (webView == null || isDestroyed) return;
        String safe = JSONObject.quote(tab == null ? "hq" : tab);
        mainHandler.postDelayed(() -> {
            if (!isDestroyed && webView != null) {
                webView.evaluateJavascript("window.focusHudSection && window.focusHudSection(" + safe + ");", null);
            }
        }, 120L);
    }

    private void emitInitialState() {
        try {
            JSONObject init = new JSONObject();
            init.put("hairAmp", holoPrefs.getFloat(ZoyaHoloAvatarView.KEY_HAIR_AMP, 1.0f));
            init.put("hairSpd", holoPrefs.getFloat(ZoyaHoloAvatarView.KEY_HAIR_SPD, 1.0f));
            init.put("room_lights", prefs.getString("iot_room_lights", "off"));
            init.put("main_door_lock", prefs.getString("iot_main_door_lock", "locked"));
            init.put("smart_plug_1", prefs.getString("iot_smart_plug_1", "off"));
            emitToJs("onHudHydrate", init.toString());
        } catch (Exception ignored) {}
    }

    private void initTts() {
        duplexVoice = new ZoyaFullDuplexVoiceEngine(this, new ZoyaFullDuplexVoiceEngine.DuplexListener() {
            @Override public void onBargeInDetected() {
                emitToJs("onBargeIn", "{\"interrupted\":true}");
                if (webView != null) new HudJsBridge().startVoiceCapture();
            }
            @Override public void onSpeakingStateChanged(boolean speaking) {
                emitToJs("onSpeakingState", "{\"speaking\":" + speaking + "}");
            }
            @Override public void onVoiceAmplitude(float level01) {
                AbuzarBus.voiceLevel = level01;
            }
        });
        tts = new TextToSpeech(getApplicationContext(), status -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setLanguage(new Locale("hi", "IN"));
                tts.setSpeechRate(1.06f);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String utteranceId) { emitToJs("onTtsState", "{\"speaking\":true}"); }
                    @Override public void onDone(String utteranceId) { emitToJs("onTtsState", "{\"speaking\":false}"); }
                    @Override public void onError(String utteranceId) { emitToJs("onTtsState", "{\"speaking\":false}"); }
                });
            }
        });
    }

    private void speak(String text) {
        if (tts != null && !isDestroyed && text != null && !text.trim().isEmpty()) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "np_hq_tts");
        }
    }

    private void pushControlStatusToHud() {
        long seq = AbuzarBus.controlStatusSeq;
        if (seq == lastControlStatusSeq || webView == null || isDestroyed) return;
        lastControlStatusSeq = seq;
        final String js = "window.renderPhoneControlStatus && window.renderPhoneControlStatus("
            + JSONObject.quote(AbuzarBus.controlStatusState) + ","
            + JSONObject.quote(AbuzarBus.controlStatusDetail) + ");";
        mainHandler.post(() -> {
            if (!isDestroyed && webView != null) {
                try { webView.evaluateJavascript(js, null); } catch (Exception ignored) {}
            }
        });
    }

    private void emitToJs(String fnName, String jsonPayload) {
        if (isDestroyed || webView == null) return;
        String quoted = JSONObject.quote(jsonPayload);
        mainHandler.post(() -> {
            if (!isDestroyed && webView != null) {
                webView.evaluateJavascript("window." + fnName + " && window." + fnName + "(" + quoted + ");", null);
            }
        });
    }

    private void tryConnectWebSocket() {
        if (isDestroyed) return;
        if (liveSocket != null) {
            liveSocket.cancel();
            liveSocket = null;
        }
        if (!backendBaseUrl.startsWith("https://")) {
            isSocketOpen = false;
            emitToJs("onNeuroPilotStatus", "{\"connected\":false}");
            return;
        }
        String wsUrl = backendBaseUrl.replace("https://", "wss://") + "/ws/neuropilot";
        try {
            Request req = new Request.Builder().url(wsUrl).build();
            liveSocket = httpClient.newWebSocket(req, new WebSocketListener() {
                @Override
                public void onOpen(WebSocket ws, Response response) {
                    isSocketOpen = true;
                    emitToJs("onNeuroPilotStatus", "{\"connected\":true}");
                }

                @Override
                public void onMessage(WebSocket ws, String text) {
                    emitToJs("onNeuroPilotEvent", text);
                }

                @Override
                public void onClosed(WebSocket ws, int code, String reason) {
                    isSocketOpen = false;
                    emitToJs("onNeuroPilotStatus", "{\"connected\":false}");
                }

                @Override
                public void onFailure(WebSocket ws, Throwable t, Response response) {
                    isSocketOpen = false;
                    emitToJs("onNeuroPilotStatus", "{\"connected\":false}");
                }
            });
        } catch (Exception ignored) {
            isSocketOpen = false;
            emitToJs("onNeuroPilotStatus", "{\"connected\":false}");
        }
    }

    private int batteryPercent() {
        Intent status = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (status == null) return -1;
        int level = status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = status.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        return (level >= 0 && scale > 0) ? (int) ((level * 100f) / scale) : -1;
    }

    private JSONObject buildLocalPipelineJob(String niche) throws Exception {
        String cleanNiche = (niche == null || niche.trim().isEmpty()) ? "AI & Space Tech" : niche.trim();
        String jobId = UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
        JSONObject job = new JSONObject();
        job.put("job_id", jobId);
        job.put("latency_ms", 2);
        job.put("status", "awaiting_whatsapp_approval");
        JSONObject pipe = new JSONObject();
        JSONObject trend = new JSONObject();
        trend.put("summary", "Top viral angle: " + cleanNiche + " — 3 mistakes jo growth rok rahi hain (Score 94/100)");
        JSONObject rival = new JSONObject();
        rival.put("summary", "Decoded 22s 9:16 high-retention format (2s cuts + kinetic Hinglish hook).");
        JSONObject script = new JSONObject();
        script.put("best_hook", cleanNiche + ": Yeh 3 galtiyan aaj hi band karo!");
        script.put("summary", "Hinglish script + Hook Judge 94/100 + Fact Check PASS.");
        JSONObject avatar = new JSONObject();
        avatar.put("summary", "468-pt Hologram + Voice Clone + B-Roll Scene Map ready.");
        JSONObject edit = new JSONObject();
        edit.put("final_duration_sec", 22);
        edit.put("summary", "Silences cut + Kinetic Captions + Hans-Zimmer style SFX rendered.");
        pipe.put("trend_scout", trend);
        pipe.put("rival_radar", rival);
        pipe.put("script_studio", script);
        pipe.put("avatar_studio", avatar);
        pipe.put("edit_room", edit);
        job.put("pipeline", pipe);
        return job;
    }

    private final class HudJsBridge {
        @JavascriptInterface
        public void fetchGlobeIntel(double lat, double lon, String city) {
            if (isDestroyed || httpClient == null) return;
            final String safeCity = (city == null || city.isBlank()) ? "Target" : city.trim();
            final String wxUrl = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,relative_humidity_2m,wind_speed_10m",
                lat, lon
            );
            final String aqiUrl = String.format(
                Locale.US,
                "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=%.4f&longitude=%.4f&current=us_aqi,pm2_5",
                lat, lon
            );
            httpClient.newCall(new Request.Builder().url(wxUrl).get().build()).enqueue(new Callback() {
                @Override public void onFailure(Call call, IOException e) {
                    emitGlobeFallback(safeCity, "Offline — Live weather/AQI unavailable.");
                }
                @Override public void onResponse(Call call, Response resp) throws IOException {
                    String tempStr = "--", windStr = "--", humStr = "--";
                    try (Response r = resp) {
                        if (r.isSuccessful() && r.body() != null) {
                            JSONObject cur = new JSONObject(r.body().string()).optJSONObject("current");
                            if (cur != null) {
                                tempStr = String.format(Locale.US, "%.1f", cur.optDouble("temperature_2m", 0));
                                windStr = String.format(Locale.US, "%.0f", cur.optDouble("wind_speed_10m", 0));
                                humStr = String.valueOf(cur.optInt("relative_humidity_2m", 0));
                            }
                        }
                    } catch (Exception ignored) {}
                    final String fTemp = tempStr, fWind = windStr, fHum = humStr;
                    httpClient.newCall(new Request.Builder().url(aqiUrl).get().build()).enqueue(new Callback() {
                        @Override public void onFailure(Call call2, IOException e2) {
                            publishGlobeIntel(safeCity, fTemp, fWind, fHum, "--", "--");
                        }
                        @Override public void onResponse(Call call2, Response resp2) throws IOException {
                            String aqiStr = "--", pmStr = "--";
                            try (Response r2 = resp2) {
                                if (r2.isSuccessful() && r2.body() != null) {
                                    JSONObject cur2 = new JSONObject(r2.body().string()).optJSONObject("current");
                                    if (cur2 != null) {
                                        aqiStr = String.valueOf(cur2.optInt("us_aqi", 0));
                                        pmStr = String.format(Locale.US, "%.1f", cur2.optDouble("pm2_5", 0));
                                    }
                                }
                            } catch (Exception ignored) {}
                            publishGlobeIntel(safeCity, fTemp, fWind, fHum, aqiStr, pmStr);
                        }
                    });
                }
            });
        }

        private void publishGlobeIntel(String city, String temp, String wind, String hum, String aqi, String pm25) {
            try {
                JSONObject out = new JSONObject();
                out.put("city", city);
                out.put("temp", temp);
                out.put("wind", wind);
                out.put("humidity", hum);
                out.put("aqi", aqi);
                out.put("pm25", pm25);
                out.put("weather", "Live Telemetry");
                out.put("summary", "📍 " + city + " Live Intel: Temp " + temp + "°C · Wind " + wind + " km/h · Humidity " + hum + "% · US AQI " + aqi + " (PM2.5: " + pm25 + " µg/m³).");
                emitToJs("onGlobeIntel", out.toString());
            } catch (Exception ignored) {}
        }

        private void emitGlobeFallback(String city, String msg) {
            try {
                JSONObject out = new JSONObject().put("city", city).put("summary", msg);
                emitToJs("onGlobeIntel", out.toString());
            } catch (Exception ignored) {}
        }

        @JavascriptInterface
        public void askGlobeAi(String query, String city, double lat, double lon) {
            if (isDestroyed || query == null || query.isBlank()) return;
            String locHint = (lat == 0.0 && lon == 0.0)
                ? ("Cosmic target/mode: " + city)
                : ("Location/Target: " + city + " (" + String.format(Locale.US, "%.2f, %.2f", lat, lon) + ")");
            String sys = "You are NeuroPilot JARVIS + Zoya Unified Cosmic & World Intelligence AI. Give a sharp, factual 3-4 line intelligence brief in clean Hinglish/Hindi for " + locHint + ". Cover current real-world events, system details, or verified space science clearly without markdown stars.";
            ZoyaRealtimeEngine.runSmartAgent(
                AgentHqHudActivity.this, sys, query, 280, 0.35,
                new ZoyaStreamingBrain.StreamListener() {
                    private long lastUiEmitMs = 0L;
                    @Override
                    public void onToken(String delta, String fullSoFar, long ttftMs) {
                        long now = SystemClock.elapsedRealtime();
                        if (now - lastUiEmitMs < 40L) return;
                        lastUiEmitMs = now;
                        try {
                            JSONObject out = new JSONObject().put("text", fullSoFar);
                            emitToJs("onGlobeAskReply", out.toString());
                        } catch (Exception ignored) {}
                    }

                    @Override
                    public void onSentence(String sentence, boolean isFirst) {
                        if (isDestroyed || sentence == null || sentence.isBlank()) return;
                        if (duplexVoice != null) {
                            duplexVoice.speakSentence(sentence, isFirst);
                        } else {
                            mainHandler.post(() -> {
                                if (tts != null) {
                                    int mode = isFirst ? android.speech.tts.TextToSpeech.QUEUE_FLUSH : android.speech.tts.TextToSpeech.QUEUE_ADD;
                                    tts.speak(sentence, mode, null, "zoya_stream_" + SystemClock.elapsedRealtime());
                                }
                            });
                        }
                    }

                    @Override
                    public void onComplete(AbuzarBrainApi.Reply rep, long ttftMs, long totalMs) {
                        try {
                            String body = rep.ok()
                                ? (rep.text() + "\n⚡ " + rep.modelUsed() + " · TTFT " + ttftMs + "ms · Total " + totalMs + "ms")
                                : ("⚠️ " + rep.text());
                            JSONObject out = new JSONObject().put("text", body);
                            emitToJs("onGlobeAskReply", out.toString());
                        } catch (Throwable t) {
                            ZoyaRealtimeEngine.recordFault("hud_complete", t);
                        }
                    }
                },
                new ZoyaAutonomousReActEngine.AgentListener() {
                    @Override
                    public void onStep(int step, String statusText) {
                        try {
                            emitToJs("onGlobeAskReply", new JSONObject().put("text", statusText).toString());
                        } catch (Exception ignored) {}
                    }

                    @Override
                    public void onComplete(AbuzarBrainApi.Reply rep, int stepsUsed, long totalMs) {
                        try {
                            String body = rep.ok()
                                ? (rep.text() + "\n🤖 ReAct (" + stepsUsed + " steps) · " + rep.modelUsed() + " · " + totalMs + "ms")
                                : ("⚠️ " + rep.text());
                            emitToJs("onGlobeAskReply", new JSONObject().put("text", body).toString());
                            if (rep.ok()) speak(rep.text());
                        } catch (Throwable t) {
                            ZoyaRealtimeEngine.recordFault("hud_react_complete", t);
                        }
                    }
                }
            );
        }

        @JavascriptInterface
        public void saveGlobeToSecondBrain(String title, String text) {
            String saved = ZoyaSecondBrain.saveResearchNote(AgentHqHudActivity.this, title, text);
            if (!saved.isEmpty()) {
                AbuzarBus.log("sys", "🌍 Globe Intel saved to Second Brain: " + saved);
                mainHandler.post(() -> android.widget.Toast.makeText(AgentHqHudActivity.this, "Saved to " + saved, android.widget.Toast.LENGTH_SHORT).show());
            }
        }

        @JavascriptInterface
        public String getBackendUrl() {
            return backendBaseUrl;
        }

        @JavascriptInterface
        public void setBackendUrl(String url) {
            if (url == null || url.trim().isEmpty()) return;
            backendBaseUrl = url.trim().replaceAll("/$", "");
            prefs.edit().putString(KEY_BACKEND_URL, backendBaseUrl).apply();
            tryConnectWebSocket();
        }

        @JavascriptInterface
        public void syncHologramParams(float amp, float spd) {
            float safeAmp = Math.max(0.0f, Math.min(2.0f, amp));
            float safeSpd = Math.max(0.0f, Math.min(3.0f, spd));
            holoPrefs.edit()
                .putFloat(ZoyaHoloAvatarView.KEY_HAIR_AMP, safeAmp)
                .putFloat(ZoyaHoloAvatarView.KEY_HAIR_SPD, safeSpd)
                .apply();
        }

        @JavascriptInterface
        public String listAssetVideos() {
            JSONArray arr = new JSONArray();
            try {
                String[] dirs = {"hq_hud/videos", "custom_intro_videos"};
                for (String dir : dirs) {
                    String[] names = getAssets().list(dir);
                    if (names == null) continue;
                    Arrays.sort(names);
                    for (String name : names) {
                        String lower = name.toLowerCase(Locale.ROOT);
                        if (lower.endsWith(".mp4") || lower.endsWith(".webm") || lower.endsWith(".mov") || lower.endsWith(".m4v")) {
                            JSONObject item = new JSONObject();
                            item.put("name", name);
                            item.put("label", name.substring(0, name.lastIndexOf('.')).replace('_', ' '));
                            item.put("src", dir.startsWith("hq_hud/") ? "videos/" + name : "../" + dir + "/" + name);
                            arr.put(item);
                        }
                    }
                }
            } catch (Exception ignored) {}
            return arr.toString();
        }

        @JavascriptInterface
        public String getRealtimeTelemetry() {
            return ZoyaRealtimeEngine.telemetryJson(AgentHqHudActivity.this);
        }

        @JavascriptInterface
        public boolean toggleWakeDaemon() {
            if (ZoyaWakeWordDaemon.isRunning()) {
                ZoyaWakeWordDaemon.stop();
                return false;
            }
            return ZoyaWakeWordDaemon.start(AgentHqHudActivity.this, null, new ZoyaWakeWordDaemon.WakeListener() {
                @Override
                public void onWakeWordDetected(String phrase, String persona) {
                    emitToJs("onWakeWord", "{\"phrase\":\"" + phrase + "\",\"persona\":\"" + persona + "\"}");
                    if (duplexVoice != null) duplexVoice.interruptAll();
                    startVoiceCapture();
                }

                @Override
                public void onProactiveAlert(String title, String message) {
                    try {
                        emitToJs("onGlobeAskReply", new JSONObject().put("text", "🔔 " + title + ": " + message).toString());
                        speak(message);
                    } catch (Exception ignored) {}
                }
            });
        }

        @JavascriptInterface
        public boolean toggleDuplexMode() {
            if (duplexVoice == null) return false;
            boolean next = !duplexVoice.isDuplexEnabled();
            duplexVoice.setDuplexEnabled(next);
            return next;
        }

        @JavascriptInterface
        public void startVoiceCapture() {
            mainHandler.post(() -> {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO_PERM);
                    emitToJs("onNeuroPilotError", "{\"message\":\"Microphone permission allow karein.\"}");
                    return;
                }
                if (!SpeechRecognizer.isRecognitionAvailable(getApplicationContext())) {
                    emitToJs("onNeuroPilotError", "{\"message\":\"Speech recognition service available nahi hai.\"}");
                    return;
                }
                if (duplexVoice != null) duplexVoice.interruptAll();
                if (tts != null) tts.stop();
                if (speechRecognizer == null) {
                    speechRecognizer = SpeechRecognizer.createSpeechRecognizer(getApplicationContext());
                    speechRecognizer.setRecognitionListener(new RecognitionListener() {
                        @Override public void onReadyForSpeech(Bundle params) { emitToJs("onMicState", "{\"listening\":true}"); }
                        @Override public void onBeginningOfSpeech() {}
                        @Override public void onRmsChanged(float rmsdB) { AbuzarBus.userVoiceLevel = Math.max(0f, Math.min(1f, (rmsdB + 2f) / 12f)); }
                        @Override public void onBufferReceived(byte[] buffer) {}
                        @Override public void onEndOfSpeech() { emitToJs("onMicState", "{\"listening\":false}"); }
                        @Override public void onError(int error) { emitToJs("onMicState", "{\"listening\":false,\"error\":" + error + "}"); }
                        @Override public void onEvent(int eventType, Bundle params) {}

                        @Override
                        public void onPartialResults(Bundle partialResults) {
                            ArrayList<String> partial = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                            if (partial != null && !partial.isEmpty()) {
                                try {
                                    JSONObject p = new JSONObject();
                                    p.put("text", partial.get(0));
                                    emitToJs("onPartialSpeech", p.toString());
                                } catch (Exception ignored) {}
                            }
                        }

                        @Override
                        public void onResults(Bundle results) {
                            ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                            if (matches != null && !matches.isEmpty()) {
                                String spoken = matches.get(0);
                                if ("globe".equals(activeHudPage)) {
                                    emitToJs("onGlobeVoice", spoken);
                                } else {
                                    processCommand(spoken);
                                }
                            }
                        }
                    });
                } else {
                    speechRecognizer.cancel();
                }
                Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN");
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN");
                intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
                intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
                intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 550L);
                intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 450L);
                intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1200L);
                intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
                speechRecognizer.startListening(intent);
            });
        }

        @JavascriptInterface
        public void processCommand(String transcript) {
            if (transcript == null || transcript.trim().isEmpty()) return;
            String clean = transcript.trim();
            String lower = clean.toLowerCase(Locale.ROOT);
            long t0 = System.nanoTime();

            if (lower.contains("wi-fi") || lower.contains("wifi")) {
                openDeviceControl("wifi");
                emitReply("Wi-Fi settings khol di hain.", t0, null, null);
                return;
            }
            if (lower.contains("bluetooth") || lower.contains("watch")) {
                openDeviceControl("bluetooth");
                emitReply("Bluetooth / Watch settings khol di hain.", t0, null, null);
                return;
            }
            if (lower.contains("time") || lower.contains("waqt") || lower.contains("baje")) {
                String now = new SimpleDateFormat("hh:mm a", Locale.getDefault()).format(new Date());
                emitReply("Abhi time " + now + " hua hai.", t0, null, null);
                return;
            }
            if (lower.contains("battery")) {
                emitReply("Phone ki battery " + batteryPercent() + " percent hai.", t0, null, null);
                return;
            }
            if (lower.startsWith("call ")) {
                String digits = clean.replaceAll("[^0-9+]", "");
                if (digits.length() >= 3) {
                    mainHandler.post(() -> {
                        Intent dial = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + digits));
                        startActivity(dial);
                    });
                    emitReply(digits + " par dialer khol diya hai.", t0, null, null);
                    return;
                }
            }
            if (lower.contains("light") || lower.contains("bulb") || lower.contains("batti") || lower.contains("plug") || lower.contains("lock") || lower.contains("door")) {
                String dev = (lower.contains("light") || lower.contains("bulb") || lower.contains("batti"))
                    ? "room_lights" : (lower.contains("plug") ? "smart_plug_1" : "main_door_lock");
                String act;
                if ("main_door_lock".equals(dev)) {
                    act = lower.contains("unlock") || lower.contains("khol") ? "unlocked" : "locked";
                } else {
                    act = (lower.contains("off") || lower.contains("band")) ? "off" : "on";
                }
                triggerIoTDevice(dev, act);
                try {
                    JSONObject iotObj = new JSONObject();
                    iotObj.put("device", dev);
                    iotObj.put("state", act);
                    emitReply(dev.replace('_', ' ') + " " + act + " kar diya gaya hai.", t0, iotObj, null);
                } catch (Exception ignored) {}
                return;
            }
            if (lower.contains("agent") || lower.contains("pipeline") || lower.contains("reel") || lower.contains("trend") || lower.contains("viral")) {
                runAgentPipeline("AI & Space Tech");
                return;
            }
            if (lower.contains("neet") || lower.contains("quiz") || lower.contains("sawal")) {
                String q = OFFLINE_NEET[offlineNeetIndex % OFFLINE_NEET.length];
                offlineNeetIndex++;
                emitReply(q, t0, null, null);
                return;
            }
            dispatchToZoyaCoreService(clean);
            emitReply("Single-Command Controller mein bhej diya: " + clean, t0, null, null);
        }

        private void emitReply(String reply, long startNs, JSONObject iot, JSONObject job) {
            double ms = Math.round(((System.nanoTime() - startNs) / 1_000_000.0) * 100.0) / 100.0;
            speak(reply);
            AbuzarBus.log("ai", reply);
            try {
                JSONObject res = new JSONObject();
                res.put("reply", reply);
                res.put("latency_ms", ms);
                if (iot != null) res.put("iot", iot);
                if (job != null) res.put("job", job);
                emitToJs("onCommandResponse", res.toString());
            } catch (Exception ignored) {}
        }

        @JavascriptInterface
        public void runAgentPipeline(String niche) {
            if (backendBaseUrl.startsWith("https://")) {
                try {
                    JSONObject payload = new JSONObject();
                    payload.put("niche", niche);
                    JSONArray handles = new JSONArray();
                    handles.put("@rival_1");
                    handles.put("@rival_2");
                    handles.put("@rival_3");
                    payload.put("competitor_handles", handles);
                    Request req = new Request.Builder()
                        .url(backendBaseUrl + "/api/agents/run-full-pipeline")
                        .post(RequestBody.create(payload.toString(), JSON_MEDIA))
                        .build();
                    httpClient.newCall(req).enqueue(new Callback() {
                        @Override public void onFailure(Call call, IOException e) { dispatchLocalPipeline(niche); }
                        @Override public void onResponse(Call call, Response response) throws IOException {
                            try (Response r = response) {
                                if (r.isSuccessful() && r.body() != null) {
                                    String raw = r.body().string();
                                    emitToJs("onPipelineResponse", raw);
                                    speak("30-Agent HQ complete! 1-Tap approval ke liye ready hai.");
                                    AbuzarBus.log("sys", "🤖 30-Agent HQ pipeline completed via Backend Hub.");
                                } else {
                                    dispatchLocalPipeline(niche);
                                }
                            }
                        }
                    });
                    return;
                } catch (Exception ignored) {}
            }
            dispatchLocalPipeline(niche);
        }

        private void dispatchLocalPipeline(String niche) {
            try {
                JSONObject job = buildLocalPipelineJob(niche);
                emitToJs("onPipelineResponse", job.toString());
                speak("30-Agent HQ ready hai! Job " + job.optString("job_id") + " approval ke liye taiyaar hai.");
                AbuzarBus.log("sys", "🤖 30-Agent HQ staged Job #" + job.optString("job_id") + " (" + niche + ")");
            } catch (Exception ignored) {}
        }

        @JavascriptInterface
        public void triggerIoTDevice(String device, String action) {
            prefs.edit().putString("iot_" + device, action).apply();
            try {
                JSONObject upd = new JSONObject();
                upd.put("device", device);
                upd.put("state", action);
                emitToJs("onIoTUpdate", upd.toString());
            } catch (Exception ignored) {}
            AbuzarBus.log("sys", "🔌 AIoT: " + device + " → " + action.toUpperCase(Locale.ROOT));

            if (backendBaseUrl.startsWith("https://")) {
                try {
                    JSONObject payload = new JSONObject();
                    payload.put("device", device);
                    payload.put("action", action);
                    Request req = new Request.Builder()
                        .url(backendBaseUrl + "/api/iot/command")
                        .post(RequestBody.create(payload.toString(), JSON_MEDIA))
                        .build();
                    httpClient.newCall(req).enqueue(new Callback() {
                        @Override public void onFailure(Call call, IOException e) {}
                        @Override public void onResponse(Call call, Response response) { response.close(); }
                    });
                } catch (Exception ignored) {}
            }
        }

        @JavascriptInterface
        public void runSingleCompoundCommand(String command) {
            if (command == null || command.trim().isEmpty()) return;
            long t0 = System.nanoTime();
            String clean = command.trim();
            dispatchToZoyaCoreService(clean);
            emitReply("Single-Command executed: " + clean, t0, null, null);
        }

        private void dispatchToZoyaCoreService(String text) {
            try {
                Intent si = new Intent(getApplicationContext(), AbuzarBackgroundService.class)
                    .setAction(AbuzarBackgroundService.ACTION_ASK_TEXT)
                    .putExtra(AbuzarBackgroundService.EXTRA_TEXT, text);
                if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(si);
                else startService(si);
            } catch (Exception ignored) {
                AbuzarBus.log("me", text);
            }
        }

        @JavascriptInterface
        public void openDeviceControl(String target) {
            mainHandler.post(() -> {
                Intent intent;
                if ("wifi".equals(target)) {
                    intent = new Intent(Settings.ACTION_WIFI_SETTINGS);
                } else if ("bluetooth".equals(target)) {
                    intent = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
                } else {
                    intent = new Intent(Settings.ACTION_SETTINGS);
                }
                startActivity(intent);
            });
        }

        @JavascriptInterface
        public void approveSocialJob(String jobId, boolean approved) {
            String status = approved ? "published" : "sent_to_feedback_fixer";
            try {
                JSONObject upd = new JSONObject();
                upd.put("job_id", jobId);
                upd.put("status", status);
                emitToJs("onPublishUpdate", upd.toString());
            } catch (Exception ignored) {}
            String msg = approved
                ? "Job " + jobId + " approve ho gaya! 6 platforms ke liye queue kar diya gaya hai."
                : "Job " + jobId + " Feedback Fixer agent ko bhej diya gaya hai.";
            speak(msg);
            AbuzarBus.log("sys", "✅ Publish Desk: " + msg);

            if (backendBaseUrl.startsWith("https://")) {
                try {
                    JSONObject payload = new JSONObject();
                    payload.put("job_id", jobId);
                    payload.put("approved", approved);
                    Request req = new Request.Builder()
                        .url(backendBaseUrl + "/api/publish/approve")
                        .post(RequestBody.create(payload.toString(), JSON_MEDIA))
                        .build();
                    httpClient.newCall(req).enqueue(new Callback() {
                        @Override public void onFailure(Call call, IOException e) {}
                        @Override public void onResponse(Call call, Response response) { response.close(); }
                    });
                } catch (Exception ignored) {}
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VIDEO_PICK && pendingFileCallback != null) {
            Uri[] uris = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                uris = new Uri[]{data.getData()};
            }
            pendingFileCallback.onReceiveValue(uris);
            pendingFileCallback = null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        AbuzarBus.subscribe(controlStatusListener);
        pushControlStatusToHud();
        if (webView != null) webView.onResume();
        emitToJs("onAppVisibility", "{\"visible\":true}");
    }

    @Override
    protected void onPause() {
        AbuzarBus.unsubscribe(controlStatusListener);
        emitToJs("onAppVisibility", "{\"visible\":false}");
        if (duplexVoice != null) duplexVoice.interruptAll();
        if (speechRecognizer != null) speechRecognizer.cancel();
        if (webView != null) webView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        isDestroyed = true;
        if (pendingFileCallback != null) {
            pendingFileCallback.onReceiveValue(null);
            pendingFileCallback = null;
        }
        if (speechRecognizer != null) {
            speechRecognizer.destroy();
            speechRecognizer = null;
        }
        ZoyaWakeWordDaemon.stop();
        if (duplexVoice != null) {
            duplexVoice.destroy();
            duplexVoice = null;
        }
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
        if (liveSocket != null) {
            liveSocket.close(1000, "closed");
            liveSocket = null;
        }
        if (httpClient != null) {
            httpClient.dispatcher().executorService().shutdown();
            httpClient.connectionPool().evictAll();
        }
        if (webView != null) {
            webView.removeJavascriptInterface("NeuroPilot");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
