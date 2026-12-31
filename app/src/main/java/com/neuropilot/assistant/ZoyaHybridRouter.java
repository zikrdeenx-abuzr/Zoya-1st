package com.neuropilot.assistant;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * v17.0 Zero-Cost Hybrid Job Router & Adaptive Effort Engine
 * (ported from EricTechPro/jarvis route.mjs + effort.mjs and fused with Android Phone Control).
 * Classifies every request locally in <1ms (0 extra API calls, 0ms latency) and selects:
 *   - Job tier: PHONE_CONTROL | CODE | SUBAGENT | WEB | VISUAL | CHAT
 *   - Model preference: FAST_LITE (instant greetings/chitchat) vs PRIMARY_FLAGSHIP (complex work)
 *   - Safe thinkingBudget: 0 for chat/fast replies, 512 for phone/web planning, 1024 for deep coding
 */
final class ZoyaHybridRouter {
    enum JobKind {
        PHONE_CONTROL("Phone Control", 512, false),
        CODE("Code & Tech", 1024, false),
        SUBAGENT("Specialist Agent", 1024, false),
        WEB("Web Research", 512, false),
        VISUAL("Visual / Diagram", 512, false),
        CHAT("Fast Chat", 0, true);

        final String label;
        final int thinkingBudget;
        final boolean preferFastLite;

        JobKind(String label, int thinkingBudget, boolean preferFastLite) {
            this.label = label;
            this.thinkingBudget = thinkingBudget;
            this.preferFastLite = preferFastLite;
        }
    }

    record RouteDecision(JobKind kind, boolean chitchat, int thinkingBudget, boolean preferFastLite) {}

    private static final Pattern CHITCHAT_P = Pattern.compile(
        "^(?:hi+|hello+|hey+|hlo|hola|namaste|salam|assalam\\w*|ok|okay|haan|han|ji|yes|no|nahi|thanks?|thank you|shukriya|bye|good\\s*(?:morning|night|evening|afternoon)|kaise\\s*ho|kya\\s*haal|theek\\s*hai|nice|cool|awesome|hmm+)[\\s!.?,]*$",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final Pattern PHONE_P = Pattern.compile(
        "\\b(?:click|tap|double.?click|scroll|swipe|open\\s+app|launch|wifi|wi-fi|bluetooth|hotspot|flashlight|torch|volume|brightness|battery|silent|vibration|airplane|shizuku|unlock|lock\\s+screen|reboot|restart|shutdown|whatsapp|call\\s+karo|sms|screenshot|screen\\s+dekho|screen\\s+padho|upi|pay\\s+karo|smart\\s+tv|cast\\s+screen|alarm|timer|settings\\s+kholo)\\b",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern CODE_P = Pattern.compile(
        "\\b(?:code|script|function|program|bug|debug|refactor|compile|syntax\\s+error|stack\\s*trace|gradle|android|java|kotlin|python|javascript|typescript|html|css|sql|json|yaml|regex|api|github|git|docker|supabase|netlify|shader|agsl|apk|xml)\\b",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern SUBAGENT_P = Pattern.compile(
        "\\b(?:scout\\s+agent|builder\\s+agent|writer\\s+agent|reviewer\\s+agent|tidier\\s+agent|specialist\\s+agent|background\\s+agent|send\\s+an?\\s+agent|audit\\s+karo|review\\s+karo|organize\\s+karo)\\b",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern WEB_P = Pattern.compile(
        "\\b(?:search\\s+online|google\\s+karo|latest\\s+news|today'?s\\s+news|current\\s+price|live\\s+score|weather|aqi|forecast|compare\\s+prices|research\\s+karo|internet\\s+se|taza\\s+khabar)\\b",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern VISUAL_P = Pattern.compile(
        "\\b(?:diagram|flow\\s*chart|mind\\s*map|chart|graph|timeline|table\\s+banao|visuali[sz]e|sketch|infographic)\\b",
        Pattern.CASE_INSENSITIVE
    );

    private static volatile String lastRouteSummary = "Fast Chat (0ms)";

    private ZoyaHybridRouter() {}

    static boolean isChitchat(String raw) {
        if (raw == null) return true;
        String t = raw.trim();
        if (t.isEmpty()) return true;
        if (t.length() <= 38 && CHITCHAT_P.matcher(t).matches()) return true;
        return false;
    }

    static RouteDecision classify(String prompt, boolean hasImage) {
        String p = prompt == null ? "" : prompt.trim();
        if (hasImage) {
            lastRouteSummary = "Visual / Screen Analysis (Flagship)";
            return new RouteDecision(JobKind.VISUAL, false, 512, false);
        }
        if (isChitchat(p)) {
            lastRouteSummary = "Fast Chat · Chitchat (0-think)";
            return new RouteDecision(JobKind.CHAT, true, 0, true);
        }
        if (PHONE_P.matcher(p).find()) {
            lastRouteSummary = "Phone Control (Flagship)";
            return new RouteDecision(JobKind.PHONE_CONTROL, false, 0, false);
        }
        if (SUBAGENT_P.matcher(p).find()) {
            lastRouteSummary = "Specialist Subagent (Flagship)";
            return new RouteDecision(JobKind.SUBAGENT, false, 512, false);
        }
        if (CODE_P.matcher(p).find()) {
            lastRouteSummary = "Code & Tech (Flagship + Think)";
            return new RouteDecision(JobKind.CODE, false, 1024, false);
        }
        if (WEB_P.matcher(p).find()) {
            lastRouteSummary = "Web Research (Flagship)";
            return new RouteDecision(JobKind.WEB, false, 0, false);
        }
        if (VISUAL_P.matcher(p).find()) {
            lastRouteSummary = "Visual / Structured (Flagship)";
            return new RouteDecision(JobKind.VISUAL, false, 512, false);
        }
        // Short conversational prompts stay ultra-fast (0 thinking delay)
        boolean shortPrompt = p.length() < 90;
        lastRouteSummary = shortPrompt ? "Fast Chat (Instant)" : "Balanced Chat (Flagship)";
        return new RouteDecision(JobKind.CHAT, false, 0, shortPrompt);
    }

    static String lastRouteSummary() {
        return lastRouteSummary;
    }

    static boolean supportsThinkingConfig(String model) {
        if (model == null) return false;
        String low = model.toLowerCase(Locale.ROOT);
        return low.contains("2.5-flash") || low.contains("3.5-flash") || low.contains("3.8-flash");
    }
}
