package com.neuropilot.assistant;

import android.content.Context;
import android.os.SystemClock;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Parallel Multi-Angle Deep Research Engine (Gemini/Perplexity Deep Research Architecture).
 * Runs 3 live web-grounded research angles concurrently on ZoyaRealtimeEngine.NET_LANE,
 * synthesizes an executive report, saves it to Second Brain + Semantic RAG Memory,
 * and returns a smooth spoken Hinglish summary.
 */
final class ZoyaParallelDeepResearch {
    record ResearchResult(boolean ok, String spokenSummary, String savedPath, long totalMs) {}

    private ZoyaParallelDeepResearch() {}

    static ResearchResult runDeepResearch(Context ctx, String topic, String depth) {
        if (ctx == null || topic == null || topic.isBlank()) {
            return new ResearchResult(false, "Deep research ke liye topic batayein.", "", 0L);
        }
        if (!AbuzarNet.isOnline(ctx)) {
            return new ResearchResult(false, "Deep research ke liye internet connection chahiye.", "", 0L);
        }

        final long t0 = SystemClock.elapsedRealtimeNanos();
        final String cleanTopic = topic.trim();
        final AbuzarBrainApi api = ZoyaRealtimeEngine.brain(ctx);

        final String[] angles = {
            "Latest 2026-2027 verified facts, key figures, and current status of: " + cleanTopic,
            "Best options, top comparisons, pros/cons, and practical costs/steps for: " + cleanTopic,
            "Hidden risks, common mistakes, and expert insider tips about: " + cleanTopic
        };
        final String[] findings = new String[3];
        final CountDownLatch latch = new CountDownLatch(3);

        for (int i = 0; i < 3; i++) {
            final int idx = i;
            ZoyaRealtimeEngine.runNet(() -> {
                try {
                    AbuzarBrainApi.Reply r = api.generateWithSystem(
                        "You are a factual Deep Research analyst. Return 4-5 concise bullet points with verified numbers, dates, and concrete facts. No fluff.",
                        angles[idx], null, false, 360, 0.25, true);
                    findings[idx] = (r != null && r.ok()) ? r.text() : "";
                } catch (Throwable t) {
                    ZoyaRealtimeEngine.recordFault("deep_research_angle_" + idx, t);
                    findings[idx] = "";
                } finally {
                    latch.countDown();
                }
            });
        }

        try {
            latch.await(22L, TimeUnit.SECONDS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }

        StringBuilder rawSynthesis = new StringBuilder();
        rawSynthesis.append("# Deep Research: ").append(cleanTopic).append("\n\n");
        String[] headers = {"## 1. Latest Facts & Status", "## 2. Best Options & Comparison", "## 3. Risks & Insider Tips"};
        boolean anyOk = false;
        for (int i = 0; i < 3; i++) {
            if (findings[i] != null && !findings[i].isBlank()) {
                anyOk = true;
                rawSynthesis.append(headers[i]).append("\n").append(findings[i].trim()).append("\n\n");
            }
        }

        if (!anyOk) {
            long ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000L;
            return new ResearchResult(false, "Deep research complete nahi ho paya — API key ya internet check karein.", "", ms);
        }

        String fullReport = rawSynthesis.toString().trim();
        String savedPath = ZoyaSecondBrain.saveResearchNote(ctx, "DeepResearch_" + cleanTopic, fullReport);
        ZoyaSemanticMemoryEngine.remember(ctx, "Deep Research: " + cleanTopic,
            fullReport.length() > 900 ? fullReport.substring(0, 900) : fullReport, 0.92f);

        // Synthesize a ultra-smooth, natural spoken Hinglish executive briefing (no markdown stars!)
        AbuzarBrainApi.Reply brief = api.generateWithSystem(
            "Summarize this research into a smooth, natural 4-line spoken Hinglish briefing for Boss. Conversational human tone, concrete facts/numbers, zero markdown stars or bullets.",
            fullReport, null, false, 220, 0.35, false);

        long totalMs = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000L;
        String spoken = (brief != null && brief.ok() && !brief.text().isBlank())
            ? brief.text().trim()
            : ("Boss, '" + cleanTopic + "' par deep research complete ho gayi hai aur report Second Brain mein save kar di hai.");
        if (!savedPath.isEmpty()) {
            spoken = spoken + " (Report saved: " + savedPath + ")";
        }
        return new ResearchResult(true, spoken, savedPath, totalMs);
    }
}
