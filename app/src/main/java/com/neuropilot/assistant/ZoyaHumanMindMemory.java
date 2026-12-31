package com.neuropilot.assistant;

import android.content.Context;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Human-Mind Episodic Memory & Proactive Thought Partner Engine.
 * - Remembers what the user said days/weeks ago even when the user forgets
 *   ("Maine us din kya kaha tha...", "Kal maine jo idea bataya tha...").
 * - Combines time-window filtering (today/yesterday/last week/month) + semantic keyword overlap
 *   + human-friendly time labels ("3 din pehle · Monday, 7 Dec").
 * - Generates proactive, thoughtful human-like next-step suggestions from saved ideas, plans,
 *   promises, and study goals.
 */
final class ZoyaHumanMindMemory {
    private static final Pattern RECALL_INTENT_P = Pattern.compile(
        "(?:maine\\s+(?:us\\s+din|kal|parso|pichhle\\s+hafte|last\\s+week|pehle|kuch\\s+din\\s+pehle)\\s+(?:kya|jo)|"
        + "main\\s+bhool\\s+gaya|bhool\\s+gaya\\s+hoon|yaad\\s+dilao|yaad\\s+dila\\s+do|kya\\s+baat\\s+kahi\\s+thi|"
        + "us\\s+din\\s+wali\\s+baat|kya\\s+bola\\s+tha|kya\\s+plan\\s+banaya|what\\s+did\\s+i\\s+say|i\\s+forgot|"
        + "remind\\s+me\\s+what\\s+i\\s+said|मैंने\\s+उस\\s+दिन\\s+क्या|मैं\\s+भूल\\s+गया|याद\\s+दिलाओ)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final Pattern SUGGEST_INTENT_P = Pattern.compile(
        "(?:kuch\\s+naya\\s+(?:soch|idea|suggest)|suggest\\s+karo|kya\\s+karna\\s+chahiye|best\\s+idea\\s+batao|"
        + "tum\\s+soch\\s+kar\\s+batao|apne\\s+dimag\\s+se\\s+batao|give\\s+me\\s+ideas|what\\s+should\\s+i\\s+work\\s+on|"
        + "मेरे\\s+लिए\\s+कुछ\\s+नया\\s+सोचो|आइडिया\\s+बताओ)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private ZoyaHumanMindMemory() {}

    static boolean isRecallQuery(String raw) {
        return raw != null && RECALL_INTENT_P.matcher(raw.trim()).find();
    }

    static boolean isSuggestionQuery(String raw) {
        return raw != null && SUGGEST_INTENT_P.matcher(raw.trim()).find();
    }

    /**
     * Time-aware human episodic recall: filters by temporal hints (yesterday, 2 days ago, last week, etc.)
     * AND topic keywords, returning exact dates, days-ago phrasing, and a proactive follow-up suggestion.
     */
    static String recallLikeHuman(Context ctx, AbuzarVault vault, String query) {
        if (ctx == null) return "Memory unavailable.";
        boolean ownerMode = vault == null || !vault.isPublicUserMode();
        String q = query == null ? "" : query.trim();
        String low = q.toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();

        // Parse temporal window if user mentioned a timeframe
        long minTs = 0L;
        long maxTs = now;
        String timeLabel = "";
        if (low.contains("aaj") || low.contains("today")) {
            minTs = now - 24L * 3600_000L;
            timeLabel = "aaj";
        } else if (low.contains("kal") || low.contains("yesterday")) {
            minTs = now - 48L * 3600_000L;
            maxTs = now - 8L * 3600_000L;
            timeLabel = "kal";
        } else if (low.contains("parso") || low.contains("2 din") || low.contains("do din")) {
            minTs = now - 84L * 3600_000L;
            maxTs = now - 24L * 3600_000L;
            timeLabel = "parso / 2-3 din pehle";
        } else if (low.contains("pichhle hafte") || low.contains("last week") || low.contains("us din") || low.contains("kuch din pehle")) {
            minTs = now - 14L * 86_400_000L;
            timeLabel = "pichhle kuch dino";
        } else if (low.contains("pichhle mahine") || low.contains("last month")) {
            minTs = now - 40L * 86_400_000L;
            timeLabel = "pichhle mahine";
        }

        // Strip conversational recall filler to isolate real topic keywords
        String cleanTopic = low
            .replaceAll("(?:maine|main|us\\s+din|kal|parso|pichhle\\s+hafte|last\\s+week|kya|kaha\\s+tha|bola\\s+tha|baat|kahi\\s+thi|bhool\\s+gaya|yaad\\s+dilao|yaad\\s+dila\\s+do|zoya|jarvis|batao|bata|what|did|i|say|forgot|remind|me|about|that|day|wali|jo|tha|thi|the)", " ")
            .replaceAll("\\s+", " ")
            .trim();

        ZoyaInfiniteMemoryDb db = ZoyaInfiniteMemoryDb.get(ctx);
        List<ZoyaInfiniteMemoryDb.MemRow> pool = cleanTopic.length() >= 3
            ? db.searchRelevant(cleanTopic, ownerMode, 14)
            : db.recent(ownerMode, 16);

        List<ZoyaInfiniteMemoryDb.MemRow> filtered = new ArrayList<>();
        for (ZoyaInfiniteMemoryDb.MemRow r : pool) {
            if (minTs > 0L && (r.createdAt() < minTs || r.createdAt() > maxTs)) continue;
            filtered.add(r);
        }
        // If strict time filter had 0 hits, gracefully widen back to full relevant pool so user never gets empty handed!
        if (filtered.isEmpty()) filtered = pool;

        if (filtered.isEmpty()) {
            return "Boss, meri Infinite Memory mein abhi is topic se judi koi purani baat saved nahi mili. Aap mujhe abhi jo bhi idea ya plan batayenge, main date ke saath hamesha ke liye save kar lungi.";
        }

        StringBuilder sb = new StringBuilder();
        String who = vault == null ? "Boss" : vault.activeSpeakerName();
        sb.append("🧠 ").append(who).append(", mujhe bilkul yaad hai")
          .append(timeLabel.isEmpty() ? "" : (" (" + timeLabel + ")")).append(":\n");

        int show = Math.min(5, filtered.size());
        for (int i = 0; i < show; i++) {
            ZoyaInfiniteMemoryDb.MemRow r = filtered.get(i);
            sb.append(i + 1).append(". [").append(formatHumanAgo(r.createdAt(), now))
              .append(" · ").append(r.category()).append("] ")
              .append(r.content()).append("\n");
        }
        // Proactive human-like follow-up suggestion
        ZoyaInfiniteMemoryDb.MemRow top = filtered.get(0);
        sb.append("\n💡 Suggestion: Kya main '")
          .append(top.content().length() > 55 ? top.content().substring(0, 55) + "…" : top.content())
          .append("' par abhi Deep Research karoon, ya iska Task Plan / PDF bana doon?");

        String out = sb.toString().trim();
        AbuzarBus.log("ai", out);
        return out;
    }

    /**
     * Proactive Human-Mind Thinking & Idea Partner:
     * Reads the user's real stored memories, projects, study goals, and recent context,
     * then thinks like a senior strategic partner to give 3 concrete, actionable next steps!
     */
    static String thinkAndSuggest(Context ctx, AbuzarVault vault, AbuzarBrainApi brainApi, String topicHint) {
        if (ctx == null) return "Brain unavailable.";
        boolean ownerMode = vault == null || !vault.isPublicUserMode();
        List<ZoyaInfiniteMemoryDb.MemRow> recentMems = ZoyaInfiniteMemoryDb.get(ctx).recent(ownerMode, 10);
        long now = System.currentTimeMillis();
        StringBuilder memCtx = new StringBuilder();
        for (ZoyaInfiniteMemoryDb.MemRow r : recentMems) {
            memCtx.append("- [").append(formatHumanAgo(r.createdAt(), now)).append(" / ").append(r.category()).append("] ")
                  .append(r.content()).append("\n");
        }
        String habitsInfo = "Active habits count: " + ZoyaLifeTrackerDb.get(ctx).habitCount();
        String skillsInfo = "Saved skills count: " + ZoyaSkillForgeEngine.listSkills(ctx).size();

        if (brainApi != null && AbuzarNet.isOnline(ctx)) {
            String sys = "You are " + (vault == null ? "Zoya" : vault.activePersonaName())
                + ", a proactive human-mind strategic partner & second brain for " + (vault == null ? "Boss" : vault.activeSpeakerName()) + ". "
                + "Write in crisp, warm, natural Hinglish (plain text, NO markdown ** or ##). "
                + "Look at the user's real saved memories/ideas/plans below and give:\n"
                + "1. REMEMBERED THREAD: Gently remind them of 1 important past idea/plan from memory they might have forgotten.\n"
                + "2. 3 SMART PROACTIVE IDEAS: Concrete, creative, high-leverage next steps tailored to their context.\n"
                + "3. ONE-COMMAND OFFER: Offer 1 immediate action Zoya can execute right now (Deep Research, PDF, Skill, or Phone/PC automation).";
            String prompt = "TOPIC / FOCUS: " + (topicHint == null || topicHint.isBlank() ? "What should I build, study, or improve next?" : topicHint.trim())
                + "\n" + habitsInfo + " | " + skillsInfo
                + "\nRECENT SAVED MEMORIES:\n" + (memCtx.length() == 0 ? "(no memories yet)" : memCtx.toString());
            AbuzarBrainApi.Reply rep = brainApi.generateWithSystem(sys, prompt, null, false, 850, 0.45, false);
            if (rep.ok() && rep.text() != null && !rep.text().isBlank()) {
                String clean = "🧠 ZOYA HUMAN-MIND SUGGESTIONS:\n\n" + rep.text().replaceAll("[*_#`]", "").trim();
                AbuzarBus.log("ai", clean);
                return clean;
            }
        }
        if (!recentMems.isEmpty()) {
            ZoyaInfiniteMemoryDb.MemRow top = recentMems.get(0);
            return "🧠 " + (vault == null ? "Boss" : vault.activeSpeakerName()) + ", " + formatHumanAgo(top.createdAt(), now)
                + " aapne '" + top.content() + "' save kiya tha. Aaj us par 25-minute focus sprint aur Executive PDF plan banakar aage badh sakte hain!";
        }
        return "🧠 Boss, koi bhi idea, project ya study target batayein — main usey yaad rakhungi aur uspe smart action plan bana dungi!";
    }

    static String formatHumanAgo(long tsMs, long nowMs) {
        if (tsMs <= 0L) return "pehle";
        long diffMs = Math.max(0L, nowMs - tsMs);
        long mins = diffMs / 60_000L;
        long hrs = diffMs / 3_600_000L;
        long days = diffMs / 86_400_000L;
        String dateFmt = new SimpleDateFormat("EEE, dd MMM", Locale.US).format(new Date(tsMs));
        if (mins < 5) return "abhi (" + dateFmt + ")";
        if (hrs < 1) return mins + " min pehle";
        if (days == 0) return "aaj " + hrs + "h pehle";
        if (days == 1) return "kal (" + dateFmt + ")";
        return days + " din pehle (" + dateFmt + ")";
    }
}
