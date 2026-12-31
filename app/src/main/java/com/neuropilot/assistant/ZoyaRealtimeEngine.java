package com.neuropilot.assistant;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Deque;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Dual-System Robotics-Grade Nervous System for Zoya + JARVIS Super-Agent:
 * - System 1 (<5ms): Local Spinal Reflex Engine (time, battery, latency telemetry) with zero network wait.
 * - System 2 (Streaming): SSE Token-by-Token Multi-Provider Brain (Gemini 2.5, Groq, NVIDIA NIM, OpenAI, Grok, DeepSeek).
 * - Telemetry Ring Buffer: Structured fault/latency observability replacing silent catch blocks.
 */
final class ZoyaRealtimeEngine {
    interface BrainCallback {
        void onReply(AbuzarBrainApi.Reply reply, long latencyMs);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AtomicInteger THREAD_SEQ = new AtomicInteger(1);

    private static final ThreadFactory FAST_FACTORY = r -> {
        Thread t = new Thread(r, "zoya-rt-fast-" + THREAD_SEQ.getAndIncrement());
        t.setDaemon(true);
        t.setPriority(Thread.MAX_PRIORITY - 1);
        return t;
    };

    private static final ThreadFactory NET_FACTORY = r -> {
        Thread t = new Thread(r, "zoya-rt-net-" + THREAD_SEQ.getAndIncrement());
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY + 1);
        return t;
    };

    private static final ExecutorService FAST_LANE = Executors.newFixedThreadPool(2, FAST_FACTORY);
    private static final ExecutorService NET_LANE = Executors.newFixedThreadPool(4, NET_FACTORY);
    private static final ScheduledExecutorService SCHEDULER = Executors.newScheduledThreadPool(2, FAST_FACTORY);

    private static volatile AbuzarVault sharedVault;
    private static volatile AbuzarBrainApi sharedBrain;
    private static final AtomicLong lastLatencyMs = new AtomicLong(0L);
    private static final AtomicLong lastTtftMs = new AtomicLong(0L);
    private static final AtomicLong totalRequests = new AtomicLong(0L);
    private static final Deque<String> faultRing = new ArrayDeque<>();

    private ZoyaRealtimeEngine() {}

    static AbuzarVault vault(Context ctx) {
        if (sharedVault == null && ctx != null) {
            synchronized (ZoyaRealtimeEngine.class) {
                if (sharedVault == null) {
                    sharedVault = new AbuzarVault(ctx.getApplicationContext());
                }
            }
        }
        return sharedVault;
    }

    static AbuzarBrainApi brain(Context ctx) {
        if (sharedBrain == null && ctx != null) {
            synchronized (ZoyaRealtimeEngine.class) {
                if (sharedBrain == null) {
                    sharedBrain = new AbuzarBrainApi(ctx.getApplicationContext(), vault(ctx));
                }
            }
        }
        return sharedBrain;
    }

    static void runFast(Runnable task) {
        if (task != null) FAST_LANE.execute(task);
    }

    static void runNet(Runnable task) {
        if (task != null) NET_LANE.execute(task);
    }

    static void runMain(Runnable task) {
        if (task == null) return;
        if (Looper.myLooper() == Looper.getMainLooper()) task.run();
        else MAIN.post(task);
    }

    static ScheduledFuture<?> scheduleMs(Runnable task, long delayMs) {
        return SCHEDULER.schedule(task, Math.max(0L, delayMs), TimeUnit.MILLISECONDS);
    }

    static long nowNanos() {
        return SystemClock.elapsedRealtimeNanos();
    }

    static long recordLatencyNanos(String tag, long startNanos) {
        long ms = Math.max(0L, (SystemClock.elapsedRealtimeNanos() - startNanos) / 1_000_000L);
        lastLatencyMs.set(ms);
        totalRequests.incrementAndGet();
        if (ms > 1500L) {
            AbuzarBus.log("sys", "⚡ [" + tag + "] latency: " + ms + "ms");
        }
        return ms;
    }

    static synchronized void recordFault(String tag, Throwable t) {
        String msg = "[" + tag + "] " + (t == null ? "unknown" : t.getClass().getSimpleName() + ": " + t.getMessage());
        faultRing.addLast(msg);
        while (faultRing.size() > 20) faultRing.removeFirst();
    }

    static synchronized String telemetryReport(Context ctx) {
        String[] provs = {"gemini", "groq", "nvidia", "openai", "grok", "deepseek", "gemini_tts"};
        StringBuilder circuits = new StringBuilder();
        for (int i = 0; i < provs.length; i++) {
            if (i > 0) circuits.append(" · ");
            circuits.append(provs[i]).append(ZoyaStreamingBrain.isCircuitClosed(provs[i]) ? ":OK" : ":COOLDOWN");
        }
        int ragCount = ctx != null ? ZoyaSemanticMemoryEngine.countMemories(ctx) : 0;
        String net = ctx != null ? AbuzarNet.networkTypeLabel(ctx) : "Unknown";
        StringBuilder sb = new StringBuilder();
        sb.append("Requests: ").append(totalRequests.get())
          .append(" | TTFT: ").append(lastTtftMs.get()).append("ms")
          .append(" | Total: ").append(lastLatencyMs.get()).append("ms\n")
          .append("Network: ").append(net)
          .append(" | Accessibility: ").append(ZoyaAccessibilityService.isConnected() ? "ON" : "OFF")
          .append(" | WakeDaemon: ").append(ZoyaWakeWordDaemon.isRunning() ? "ON" : "OFF")
          .append(" | RAG Memories: ").append(ragCount).append("\n")
          .append("Circuits: ").append(circuits).append("\n")
          .append("Recent Faults: ").append(faultRing.size());
        if (!faultRing.isEmpty()) {
            sb.append(" (Latest: ").append(faultRing.peekLast()).append(")");
        }
        return sb.toString();
    }

    static synchronized String telemetryJson(Context ctx) {
        try {
            org.json.JSONObject obj = new org.json.JSONObject();
            obj.put("requests", totalRequests.get());
            obj.put("ttftMs", lastTtftMs.get());
            obj.put("totalMs", lastLatencyMs.get());
            obj.put("ragMemories", ctx != null ? ZoyaSemanticMemoryEngine.countMemories(ctx) : 0);
            obj.put("wakeDaemon", ZoyaWakeWordDaemon.isRunning());
            obj.put("accessibility", ZoyaAccessibilityService.isConnected());
            obj.put("network", ctx != null ? AbuzarNet.networkTypeLabel(ctx) : "Unknown");
            obj.put("faultCount", faultRing.size());
            obj.put("report", telemetryReport(ctx));
            return obj.toString();
        } catch (Exception e) {
            return "{\"report\":\"Telemetry unavailable\"}";
        }
    }

    static synchronized String diagnosticsSummary() {
        return "Requests: " + totalRequests.get()
            + " | Last TTFT: " + lastTtftMs.get() + "ms"
            + " | Last Total: " + lastLatencyMs.get() + "ms"
            + " | Recent Faults: " + faultRing.size();
    }

    static long getLastLatencyMs() { return lastLatencyMs.get(); }
    static long getLastTtftMs() { return lastTtftMs.get(); }
    static long getTotalRequests() { return totalRequests.get(); }

    /**
     * System-1 Spinal Reflex (<5ms): resolves instant local queries without touching the cloud.
     */
    static String tryLocalReflex(Context ctx, String query) {
        if (ctx == null || query == null) return null;
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.equals("time") || q.equals("kitne baje") || q.equals("time kya hua") || q.equals("samay")) {
            return "Abhi time hai " + new SimpleDateFormat("hh:mm a, EEE d MMM", Locale.getDefault()).format(new Date()) + ".";
        }
        if (q.equals("battery") || q.equals("battery kitni hai") || q.equals("battery status")) {
            try {
                Intent bi = ctx.getApplicationContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if (bi != null) {
                    int lvl = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                    int scale = bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                    int pct = Math.round((lvl * 100f) / Math.max(1, scale));
                    return "Phone battery " + pct + "% hai.";
                }
            } catch (Throwable t) {
                recordFault("reflex_battery", t);
            }
        }
        if (q.equals("status") || q.equals("diagnostics") || q.equals("latency")) {
            return "NeuroPilot Realtime Telemetry — " + diagnosticsSummary();
        }
        return null;
    }

    static void runSmartAgent(
            Context ctx,
            String systemPrompt,
            String query,
            int maxTokens,
            double temperature,
            ZoyaStreamingBrain.StreamListener streamListener,
            ZoyaAutonomousReActEngine.AgentListener agentListener) {
        final long t0 = nowNanos();
        String reflex = tryLocalReflex(ctx, query);
        if (reflex != null) {
            long ms = recordLatencyNanos("reflex", t0);
            lastTtftMs.set(ms);
            if (streamListener != null) {
                streamListener.onToken(reflex, reflex, ms);
                streamListener.onSentence(reflex, true);
                streamListener.onComplete(new AbuzarBrainApi.Reply(true, reflex, "local-reflex", 200), ms, ms);
            }
            return;
        }
        String ragHint = ZoyaSemanticMemoryEngine.buildRagContextBlock(ctx, query, 3);
        String enrichedSys = (systemPrompt == null ? "" : systemPrompt) + ragHint;
        if (ZoyaMultiAgentOrchestrator.shouldOrchestrate(query) && agentListener != null) {
            runNet(() -> ZoyaMultiAgentOrchestrator.orchestrate(ctx, systemPrompt, query, new ZoyaMultiAgentOrchestrator.OrchestratorListener() {
                @Override public void onStep(int step, String statusText) { agentListener.onStep(step, statusText); }
                @Override public void onComplete(AbuzarBrainApi.Reply reply, int stepsUsed, long totalMs) { agentListener.onComplete(reply, stepsUsed, totalMs); }
            }));
            return;
        }
        streamUnified(ctx, enrichedSys, query, maxTokens, temperature, streamListener);
    }

    static void streamUnified(
            Context ctx,
            String systemPrompt,
            String query,
            int maxTokens,
            double temperature,
            ZoyaStreamingBrain.StreamListener listener) {
        final long t0 = nowNanos();
        // System-1 Reflex Check (<5ms)
        String reflex = tryLocalReflex(ctx, query);
        if (reflex != null) {
            long ms = recordLatencyNanos("reflex", t0);
            lastTtftMs.set(ms);
            if (listener != null) {
                listener.onToken(reflex, reflex, ms);
                listener.onSentence(reflex, true);
                listener.onComplete(new AbuzarBrainApi.Reply(true, reflex, "local-reflex", 200), ms, ms);
            }
            return;
        }
        // System-2 SSE Streaming Cloud/Offline Brain
        runNet(() -> ZoyaStreamingBrain.stream(ctx, vault(ctx), systemPrompt, query, maxTokens, temperature,
            new ZoyaStreamingBrain.StreamListener() {
                @Override
                public void onToken(String delta, String fullSoFar, long ttftMs) {
                    lastTtftMs.set(ttftMs);
                    if (listener != null) listener.onToken(delta, fullSoFar, ttftMs);
                }

                @Override
                public void onSentence(String sentence, boolean isFirst) {
                    if (listener != null) listener.onSentence(sentence, isFirst);
                }

                @Override
                public void onComplete(AbuzarBrainApi.Reply reply, long ttftMs, long totalMs) {
                    lastTtftMs.set(ttftMs);
                    lastLatencyMs.set(totalMs);
                    totalRequests.incrementAndGet();
                    if (listener != null) listener.onComplete(reply, ttftMs, totalMs);
                }
            }));
    }

    static void askUnified(
            Context ctx,
            String systemPrompt,
            String query,
            boolean keepHistory,
            int maxTokens,
            double temperature,
            boolean enableSearch,
            BrainCallback cb) {
        final long t0 = nowNanos();
        String reflex = tryLocalReflex(ctx, query);
        if (reflex != null) {
            long ms = recordLatencyNanos("reflex", t0);
            if (cb != null) cb.onReply(new AbuzarBrainApi.Reply(true, reflex, "local-reflex", 200), ms);
            return;
        }
        runNet(() -> {
            AbuzarBrainApi.Reply rep;
            try {
                AbuzarBrainApi api = brain(ctx);
                rep = api.generateWithSystem(systemPrompt, query, null, keepHistory, maxTokens, temperature, enableSearch);
            } catch (Throwable t) {
                recordFault("ask_unified", t);
                rep = new AbuzarBrainApi.Reply(false, "Error: " + t.getMessage(), "error", 500);
            }
            long ms = recordLatencyNanos("unified_brain", t0);
            if (cb != null) cb.onReply(rep, ms);
        });
    }
}
