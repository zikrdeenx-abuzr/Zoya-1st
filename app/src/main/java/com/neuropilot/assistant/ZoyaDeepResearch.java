package com.neuropilot.assistant;

import android.content.Context;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ZoyaDeepResearch {
    private static final Pattern MODE_ON_P = Pattern.compile(
        "(?:deep\\s+)?(?:research|रिसर्च|डीप\\s+रिसर्च)\\s+(?:mode|मोड)\\s+(?:on|start|chalu|shuru|activate|enable|ऑन|चालू|शुरू)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern MODE_OFF_P = Pattern.compile(
        "(?:deep\\s+)?(?:research|रिसर्च|डीप\\s+रिसर्च)\\s+(?:mode|मोड)\\s+(?:off|stop|band|close|disable|ऑफ|बंद)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern RES_PREFIX_P = Pattern.compile(
        "^(?:please\\s+|zoya\\s+|jarvis\\s+|friday\\s+|ultron\\s+)?(?:deep\\s+research|full\\s+research|new\\s+research|detailed\\s+research|research|recharge|investigate|study\\s+topic|deeply\\s+batao|detail\\s+mein\\s+research|डीप\\s+रिसर्च|रिसर्च)(?:\\s+(?:on|about|karo|kro|karke\\s+batao|par|pe|ke\\s+baare\\s+mein|करो|बताओ|पर))?[\\s:,.-]+(.+)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern RES_SUFFIX_P = Pattern.compile(
        "^(.+?)\\s+(?:par|pe|ke\\s+baare\\s+mein|ke\\s+bare\\s+mein|ka|ki|पर|के\\s+बारे\\s+में)\\s+(?:ek\\s+|poori\\s+|puri\\s+|full\\s+|detail\\s+mein\\s+)?(?:deep\\s+)?(?:research|recharge|डीप\\s+रिसर्च|रिसर्च)(?:\\s+(?:karo|kro|karke\\s+batao|batao|do|de|करो|करके\\s+बताओ|बताओ))?[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern PDF_MAKE_P = Pattern.compile(
        "(?:pdf\\s+(?:banao|bana\\s*do|bana\\s*kar|create|generate|ready|banwai|bhej)|(?:banao|bana\\s*do|create|make|generate).*?\\bpdf\\b|पीडीएफ\\s*(?:बनाओ|बना\\s*दो|भेजो))",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern QUICK_SKIP_P = Pattern.compile(
        "^(?:hi|hello|hey|ok|okay|haan|han|thanks|thank you|shukriya|bye|good night|good morning|sorry|stop|chup|ruko)[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );

    private final Context ctx;
    private final AbuzarVault vault;
    private final AbuzarBrainApi brainApi;
    private final Consumer<String> speaker;
    private final Runnable onFinishIdle;
    private final ExecutorService exec = Executors.newSingleThreadExecutor();

    ZoyaDeepResearch(Context ctx, AbuzarVault vault, AbuzarBrainApi brainApi, Consumer<String> speaker, Runnable onFinishIdle) {
        this.ctx = ctx.getApplicationContext();
        this.vault = vault;
        this.brainApi = brainApi;
        this.speaker = speaker;
        this.onFinishIdle = onFinishIdle;
    }

    boolean handle(String raw) {
        if (raw == null) return false;
        String t = raw.trim();
        if (t.isEmpty()) return false;

        if (MODE_ON_P.matcher(t).find()) {
            AbuzarBus.log("me", t);
            vault.setResearchModeActive(true);
            AbuzarBus.researchModeActive = true;
            String msg = "🔬 Deep Research Mode ON ho gaya hai, " + vault.activeSpeakerName() + ". Ab aap jo bhi topic puchenge, main us par poori verified research, risks aur action plan bana kar dungi.";
            AbuzarBus.log("ai", msg);
            AbuzarBus.notifyListeners();
            if (!AbuzarBus.liveActive) speaker.accept(msg);
            return true;
        }
        if (MODE_OFF_P.matcher(t).find()) {
            AbuzarBus.log("me", t);
            vault.setResearchModeActive(false);
            AbuzarBus.researchModeActive = false;
            String msg = "Deep Research Mode OFF kar diya hai. Ab hum normal baat kar sakte hain.";
            AbuzarBus.log("ai", msg);
            AbuzarBus.notifyListeners();
            if (!AbuzarBus.liveActive) speaker.accept(msg);
            return true;
        }

        String topic = extractTopic(t);
        if (topic != null && topic.length() >= 2) {
            AbuzarBus.log("me", t);
            runResearch(topic);
            return true;
        }
        return false;
    }

    boolean shouldAutoResearchInMode(String text) {
        if (text == null || !vault.researchModeActive()) return false;
        String t = text.trim();
        if (t.length() < 5 || QUICK_SKIP_P.matcher(t).matches()) return false;
        String low = t.toLowerCase(Locale.ROOT);
        if (low.contains("love you") || low.contains("pyaar") || low.contains("kiss") || low.contains("hug") || low.contains("gale lag")) return false;
        return true;
    }

    private String extractTopic(String text) {
        Matcher m1 = RES_PREFIX_P.matcher(text);
        if (m1.find()) return cleanTopicString(m1.group(1));
        Matcher m2 = RES_SUFFIX_P.matcher(text);
        if (m2.find()) return cleanTopicString(m2.group(1));
        if (PDF_MAKE_P.matcher(text).find()) {
            String stripped = text
                .replaceAll("(?i)(?:zoya|jarvis|please|mujhe|mere\\s+liye|ek|ki|ka|ke|pdf|banao|bana\\s*do|bana\\s*kar\\s*do|create|make|generate|strategy\\s+pdf|bhej\\s*do|send\\s*kar\\s*do|whatsapp\\s*par|gmail\\s*par|पीडीएफ|बनाओ|बना\\s*दो|भेजो)", " ")
                .replaceAll("\\s+", " ")
                .trim();
            return stripped.length() >= 2 ? cleanTopicString(stripped) : cleanTopicString(text);
        }
        return null;
    }

    private static String cleanTopicString(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        t = t.replaceFirst("(?i)^(?:mujhe|mere\\s+liye|zara|ek|please)\\s+", "").trim();
        t = t.replaceAll("[?!.]+$", "").trim();
        return t;
    }

    void runResearch(String topic) {
        if (topic == null || topic.isBlank()) return;
        String cleanTopic = topic.trim();
        AbuzarBus.update(AbuzarBus.OrbState.THINK, "Deep Researching: " + cleanTopic);
        String ack = vault.activeSpeakerName() + ", main " + cleanTopic + " par deep research aur risk analysis shuru kar rahi hoon, bas kuch seconds dijiye.";
        AbuzarBus.log("sys", "🔬 Deep Research started: " + cleanTopic);
        if (!AbuzarBus.liveActive) speaker.accept(ack);

        exec.execute(() -> {
            String spoken = executeResearchInternal(cleanTopic);
            if (spoken != null && !spoken.isBlank()) {
                if (!AbuzarBus.liveActive) {
                    speaker.accept(spoken);
                }
            } else {
                onFinishIdle.run();
            }
        });
    }

    String runResearchSync(String topic) {
        if (topic == null || topic.isBlank()) return "Research ke liye koi topic nahi mila.";
        String cleanTopic = topic.trim();
        AbuzarBus.update(AbuzarBus.OrbState.THINK, "Deep Researching: " + cleanTopic);
        AbuzarBus.log("sys", "🔬 Deep Research started (Voice Command): " + cleanTopic);
        String spoken = executeResearchInternal(cleanTopic);
        if (spoken == null || spoken.isBlank()) {
            return "Abhi AI server busy hone ki wajah se '" + cleanTopic + "' par deep research complete nahi ho paayi. Multi-Brain backup key check karein ya 5 second baad bolen.";
        }
        return "Deep Research complete on " + cleanTopic + ". Full 4-section report chat aur PDF export ke liye save ho gayi hai. Key summary: " + spoken;
    }

    private String executeResearchInternal(String cleanTopic) {
        long t0 = android.os.SystemClock.elapsedRealtime();
        ZoyaRoboticsCore.setPhase(ZoyaRoboticsCore.CognitivePhase.PLAN, "Deep Research Stage 1");
        try {
            String persona = vault.activePersonaName();
            String speakerName = vault.activeSpeakerName();

            // STAGE 1: Generate 4 sharp investigative sub-questions & comparison axes (Claude/ChatGPT Deep Research pattern)
            AbuzarBus.update(AbuzarBus.OrbState.THINK, "Stage 1/3 · Research Plan…");
            String planSys = "You are a Principal Research Planner. Output ONLY 4 numbered sharp investigative angles "
                + "(facts/benchmarks, comparison axes, hidden risks/costs, execution roadmap) in plain text (no markdown) for researching the topic deeply.";
            AbuzarBrainApi.Reply planRep = brainApi.generateWithSystem(
                planSys, "Topic: " + cleanTopic, null, false, 360, 0.25, false
            );
            String researchAngles = (planRep.ok() && planRep.text() != null)
                ? planRep.text().replaceAll("[*_#`]", "").trim()
                : "1. Latest verified facts & numbers\n2. Direct options comparison\n3. Hidden risks & traps\n4. Step-by-step execution roadmap";

            // STAGE 2: Search-Grounded Multi-Section Executive Synthesis + Pipe Table + Copyable Master Prompt
            ZoyaRoboticsCore.setPhase(ZoyaRoboticsCore.CognitivePhase.ACT, "Deep Research Stage 2");
            AbuzarBus.update(AbuzarBus.OrbState.THINK, "Stage 2/3 · Web Synthesis…");
            String sys = "You are " + persona + ", an elite Deep Research Analyst & Prompt Engineer assisting " + speakerName + " (Claude / ChatGPT Deep Research standard). "
                + "Write in clear, high-signal, natural Hinglish (Roman Hindi + crisp English). Do NOT use markdown bold **, ## headings, or backticks. "
                + "Structure your report into EXACTLY 7 labeled plain-text sections:\n"
                + "1. EXECUTIVE SUMMARY: 3 crisp high-impact sentences giving the bottom-line verdict and numbers.\n"
                + "2. KEY COMPARISON TABLE: Include 3 to 5 compact pipe-separated rows (NO markdown --- divider) formatted as: Option / Factor | Best Strength | Key Metric / Cost | Watch-Out\n"
                + "3. DEEP VERIFIED FACTS & INSIGHTS: 6 to 8 detailed bullet points (start each with '- ') with fresh data, benchmarks, real-world evidence, and explicit source/certainty notes.\n"
                + "4. PEHLE SE WARNING (HIDDEN RISKS & MISTAKES): 4 to 5 sharp warnings (start with '- ') covering hidden traps, common failures, costs, and technical risks BEFORE starting.\n"
                + "5. STEP-BY-STEP EXECUTION ROADMAP: 5 to 6 concrete numbered practical execution steps.\n"
                + "6. READY-TO-USE MASTER PROMPT: Write ONE complete, self-contained, copy-paste-ready expert AI prompt (in clean English) tailored to '" + cleanTopic + "' so " + speakerName + " can directly paste it into ChatGPT, Claude, or Gemini to execute or expand this topic with role, context, constraints, and deliverable format.\n"
                + "7. SPOKEN_BRIEF: A warm, crisp 3-sentence voice summary giving the main verdict, top warning, and confirming that the Master Prompt card and Executive PDF are ready in chat.";

            String prompt = "Conduct a thorough, latest, publication-grade Deep Research report on: " + cleanTopic
                + "\n\nCover these 4 investigative angles completely:\n" + researchAngles;
            AbuzarBrainApi.Reply reply = brainApi.generateWithSystem(sys, prompt, null, false, 2400, 0.28, true);
            if (!reply.ok()) {
                AbuzarBus.log("sys", "Research error: " + reply.text());
                ZoyaRoboticsCore.recordEvent(ZoyaRoboticsCore.LoopTier.SYSTEM_2_PLANNER, "deep_research", android.os.SystemClock.elapsedRealtime() - t0, false, reply.text());
                return null;
            }

            // STAGE 3: Extract Master Prompt Card + Generate Executive Styled PDF + Log Memory
            ZoyaRoboticsCore.setPhase(ZoyaRoboticsCore.CognitivePhase.VERIFY_AND_LEARN, "Deep Research Stage 3");
            AbuzarBus.update(AbuzarBus.OrbState.THINK, "Stage 3/3 · Executive PDF…");
            String full = reply.text().replaceAll("[*_#`]", "").trim();
            String spoken = extractSpokenBrief(full, cleanTopic);
            String reportDisplay = stripSpokenMarker(full);
            String masterPrompt = extractMasterPrompt(reportDisplay);
            String modelTag = reply.modelUsed() == null || reply.modelUsed().isBlank() ? "" : (" [" + reply.modelUsed() + "]");

            AbuzarBus.log("ai", "🔬 DEEP RESEARCH (3-STAGE)" + modelTag + ": " + cleanTopic.toUpperCase(Locale.ROOT) + "\n\n" + reportDisplay);
            vault.setLastResearchTopic(cleanTopic);
            vault.setLastResearchReport(reportDisplay);

            if (!masterPrompt.isEmpty()) {
                AbuzarBus.log("prompt", "Master Prompt: " + cleanTopic + "|||" + masterPrompt);
            }

            ZoyaReportExporter.SavedPdf savedPdf = ZoyaReportExporter.savePdfToDownloads(ctx, cleanTopic, reportDisplay, speakerName);
            if (savedPdf.ok() && savedPdf.uri() != null) {
                AbuzarBus.log("pdf", cleanTopic + "|||" + savedPdf.fileName() + "|||" + savedPdf.uri().toString());
            }

            String memBrief = "Researched '" + cleanTopic + "': " + (spoken.length() > 180 ? spoken.substring(0, 180) : spoken);
            vault.addNote(memBrief);
            ZoyaInfiniteMemoryDb.get(ctx).saveMemory("DeepResearch", cleanTopic + " — " + spoken, 4, !vault.isPublicUserMode());
            ZoyaRoboticsCore.recordEvent(ZoyaRoboticsCore.LoopTier.SYSTEM_2_PLANNER, "deep_research_3stage", android.os.SystemClock.elapsedRealtime() - t0, true, cleanTopic);
            ZoyaRoboticsCore.setPhase(ZoyaRoboticsCore.CognitivePhase.IDLE, "Ready");
            return spoken;
        } catch (Exception e) {
            AbuzarBus.log("sys", "Deep Research failed: " + e.getMessage());
            ZoyaRoboticsCore.setPhase(ZoyaRoboticsCore.CognitivePhase.IDLE, "Ready");
            return null;
        }
    }

    private String extractMasterPrompt(String report) {
        if (report == null || report.isBlank()) return "";
        String up = report.toUpperCase(Locale.ROOT);
        int idx = up.indexOf("6. READY-TO-USE MASTER PROMPT");
        if (idx < 0) idx = up.indexOf("READY-TO-USE MASTER PROMPT");
        if (idx < 0) idx = up.indexOf("MASTER PROMPT");
        if (idx < 0) return "";
        String tail = report.substring(idx).replaceFirst("(?i)^(?:6\\.\\s*)?(?:READY-TO-USE\\s+)?MASTER\\s+PROMPT[:\\s-]*", "").trim();
        int endIdx = tail.toUpperCase(Locale.ROOT).indexOf("7. SPOKEN_BRIEF");
        if (endIdx < 0) endIdx = tail.toUpperCase(Locale.ROOT).indexOf("SPOKEN_BRIEF");
        if (endIdx > 20) tail = tail.substring(0, endIdx).trim();
        return tail.length() >= 30 ? tail : "";
    }

    private String extractSpokenBrief(String full, String topic) {
        int idx = full.toUpperCase(Locale.ROOT).indexOf("SPOKEN_BRIEF");
        if (idx >= 0) {
            String tail = full.substring(idx).replaceFirst("(?i)SPOKEN_BRIEF[:\\s-]*", "").trim();
            if (!tail.isEmpty()) return tail.length() > 540 ? tail.substring(0, 540) : tail;
        }
        String fallback = full.length() > 380 ? full.substring(0, 380) : full;
        return vault.activeSpeakerName() + ", " + topic + " par deep research complete ho gayi hai. " + fallback;
    }

    private String stripSpokenMarker(String full) {
        int idx = full.toUpperCase(Locale.ROOT).indexOf("7. SPOKEN_BRIEF");
        if (idx < 0) idx = full.toUpperCase(Locale.ROOT).indexOf("6. SPOKEN_BRIEF");
        if (idx < 0) idx = full.toUpperCase(Locale.ROOT).indexOf("5. SPOKEN_BRIEF");
        if (idx < 0) idx = full.toUpperCase(Locale.ROOT).indexOf("4. SPOKEN_BRIEF");
        if (idx < 0) idx = full.toUpperCase(Locale.ROOT).indexOf("SPOKEN_BRIEF");
        return idx > 40 ? full.substring(0, idx).trim() : full;
    }

    void shutdown() {
        exec.shutdownNow();
    }
}
