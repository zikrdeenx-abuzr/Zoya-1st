package com.neuropilot.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * v17.4 Daily Self-Learning Memory & Proactive Benefit/Risk Idea Advisor.
 * Continuously learns from daily conversations, goals, and teachings:
 *   - Persists daily lessons into SQLite (ZoyaInfiniteMemoryDb) AND Second Brain (_context/daily_learning.md)
 *   - Auto-injects learned lessons into future conversations (Owner Mode)
 *   - Proactively generates daily fresh ideas with clear Fayda (Benefits), Nuksaan (Risks), and Next Action Step
 */
final class ZoyaDailyLearner {
    static final String DAILY_LEARNING_FILE = "_context/daily_learning.md";
    private static final int MAX_STORED_LINES = 36;

    private static final ExecutorService LEARN_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "zoya-daily-learner");
        t.setDaemon(true);
        return t;
    });

    private ZoyaDailyLearner() {}

    /** Passively observes daily user messages/voice utterances and stores high-signal lessons. */
    static void observeDaily(Context ctx, AbuzarVault vault, String rawText) {
        if (ctx == null || vault == null || vault.isPublicUserMode() || rawText == null) return;
        final String clean = rawText.replaceAll("\\s+", " ").trim();
        if (clean.length() < 18 || ZoyaHybridRouter.isChitchat(clean)) return;
        final Context app = ctx.getApplicationContext();
        LEARN_EXEC.execute(() -> {
            try {
                String low = clean.toLowerCase(Locale.ROOT);
                boolean highSignal = low.contains("seekh lo") || low.contains("yaad rakh") || low.contains("remember")
                    || low.contains("idea") || low.contains("plan") || low.contains("project") || low.contains("goal")
                    || low.contains("youtube") || low.contains("channel") || low.contains("business")
                    || low.contains("pasand") || low.contains("rule") || low.contains("hamesha")
                    || low.contains("banana hai") || low.contains("karna hai") || low.contains("socha hai")
                    || low.contains("app ") || low.contains("video") || low.contains("study") || low.contains("neet");
                if (!highSignal) return;
                appendDailyLessonLocked(app, clean);
            } catch (Throwable ignored) {}
        });
    }

    /** Explicitly teaches Zoya/JARVIS a new daily lesson or rule. */
    static String learnExplicitLesson(Context ctx, AbuzarVault vault, String lesson) {
        if (ctx == null || lesson == null || lesson.isBlank()) {
            return "Seekhne ke liye koi baat ya rule likhein/bolein.";
        }
        String clean = lesson.replaceAll("\\s+", " ").trim();
        boolean owner = vault == null || !vault.isPublicUserMode();
        ZoyaInfiniteMemoryDb.get(ctx).saveMemory("DailyLearning", clean, 3, owner);
        ZoyaInfiniteMemoryDb.get(ctx).saveLearnedSkill("Daily Lesson", clean, "General");
        if (owner) {
            appendDailyLessonLocked(ctx.getApplicationContext(), clean);
        }
        AbuzarBus.log("sys", "🧠 Daily Learner saved: " + clean);
        return "✅ Maine yeh aaj ki learning mein permanent save kar liya hai: " + clean;
    }

    private static synchronized void appendDailyLessonLocked(Context app, String clean) {
        String existing = ZoyaSecondBrain.readFile(app, DAILY_LEARNING_FILE);
        String clipped = clean.length() > 160 ? clean.substring(0, 159) + "…" : clean;
        if (!existing.isEmpty() && existing.toLowerCase(Locale.ROOT).contains(clipped.toLowerCase(Locale.ROOT))) {
            return;
        }
        String day = new SimpleDateFormat("dd MMM", Locale.US).format(new Date());
        List<String> lines = new ArrayList<>();
        if (existing != null && !existing.isBlank()) {
            for (String l : existing.split("\n")) {
                String t = l.trim();
                if (t.startsWith("- ")) lines.add(t);
            }
        }
        lines.add("- [" + day + "] " + clipped);
        while (lines.size() > MAX_STORED_LINES) {
            lines.remove(0);
        }
        StringBuilder out = new StringBuilder("# Daily Learned Intelligence\n");
        for (String l : lines) out.append(l).append("\n");
        ZoyaSecondBrain.writeEditableFile(app, DAILY_LEARNING_FILE, out.toString());
    }

    /** Generates fresh daily proactive ideas with Benefits (Fayda) vs Risks (Nuksaan) using the best AI brain. */
    static String generateDailyIdeas(Context ctx, AbuzarVault vault, String focusTopic) {
        if (ctx == null || vault == null) return "Daily Learner unavailable.";
        boolean owner = !vault.isPublicUserMode();
        String recentMem = ZoyaInfiniteMemoryDb.get(ctx).buildPromptMemoryBlock(focusTopic, owner);
        String learned = owner ? ZoyaSecondBrain.readFile(ctx, DAILY_LEARNING_FILE) : "";
        if (learned.length() > 900) learned = learned.substring(learned.length() - 900);

        String sys = "You are " + vault.activePersonaName() + ", a sharp Daily Learning AI Strategist & Co-Founder for "
            + vault.activeSpeakerName() + ". Reply in crisp, natural Hinglish (no markdown ** or ##). "
            + "Based on what you have learned about the user's recent talks, projects, and goals, give EXACTLY 3 fresh, practical daily ideas. "
            + "For EACH idea write 4 short lines:\n"
            + "1) IDEA: (specific concrete idea)\n"
            + "2) FAYDA (Benefit): (real measurable benefit)\n"
            + "3) NUKSAAN / RISK (Watch-out): (honest drawback or trap to avoid)\n"
            + "4) AAJ KA STEP: (1 quick step doable today)";

        StringBuilder prompt = new StringBuilder();
        prompt.append("FOCUS TOPIC: ").append(focusTopic == null || focusTopic.isBlank() ? "Daily Growth, Tech, YouTube & Productivity" : focusTopic.trim()).append("\n");
        if (!learned.isEmpty()) prompt.append("RECENT DAILY LEARNINGS:\n").append(learned).append("\n");
        if (!recentMem.isEmpty()) prompt.append("RECENT MEMORIES:\n").append(recentMem).append("\n");
        prompt.append("Give 3 high-signal daily ideas with Fayda, Nuksaan, and today's action step.");

        AbuzarBrainApi api = new AbuzarBrainApi(ctx, vault);
        AbuzarBrainApi.Reply rep = api.generateWithSystem(sys, prompt.toString(), null, false, 900, 0.45, true);
        if (!rep.ok()) return "⚠️ Daily Ideas generate nahi ho paaye: " + rep.text();

        String clean = rep.text().replaceAll("[*_#`]", "").trim();
        String saved = ZoyaSecondBrain.saveResearchNote(ctx, "daily_ideas", clean);
        String header = "🧠 DAILY SELF-LEARNING IDEAS (" + rep.modelUsed() + ")"
            + (saved.isEmpty() ? "" : (" · Saved: " + saved)) + ":\n\n" + clean;
        return header;
    }

    /** Deep Fayda vs Nuksaan verdict for any specific idea or decision. */
    static String analyzeIdeaProsCons(Context ctx, AbuzarVault vault, String idea) {
        if (ctx == null || vault == null) return "Analyzer unavailable.";
        if (idea == null || idea.isBlank()) return "Kis idea ka fayda aur nuksaan check karna hai? Topic batayein.";
        String sys = "You are " + vault.activePersonaName() + ", an honest, data-driven Decision Analyst. "
            + "Write in crisp Hinglish (no markdown ** or ##). Give:\n"
            + "1. SEEDHA VERDICT: Kya yeh cheez sahi hai ya nahi (1-2 lines)\n"
            + "2. BADE FAYDE (3 bullets)\n"
            + "3. NUKSAAN / HIDDEN RISKS (3 honest bullets)\n"
            + "4. SMARTEST EXECUTION PLAN (2 steps)";
        AbuzarBrainApi api = new AbuzarBrainApi(ctx, vault);
        AbuzarBrainApi.Reply rep = api.generateWithSystem(sys, "Analyze this idea deeply: " + idea.trim(), null, false, 850, 0.32, true);
        if (!rep.ok()) return "⚠️ Analysis error: " + rep.text();
        String clean = rep.text().replaceAll("[*_#`]", "").trim();
        ZoyaSecondBrain.saveResearchNote(ctx, "verdict_" + idea.trim(), clean);
        return "⚖️ FAYDA vs NUKSAAN VERDICT (" + rep.modelUsed() + "):\n\n" + clean;
    }

    static String summaryText(Context ctx) {
        String raw = ZoyaSecondBrain.readFile(ctx, DAILY_LEARNING_FILE);
        if (raw == null || raw.isBlank()) {
            return "Abhi Daily Learning diary khaali hai. Aap jo bhi goals, ideas ya rules batayenge, main roz unhe seekh kar yahan save karti rahungi.";
        }
        return raw;
    }

    static void openDailyLearnerDialog(Activity act, AbuzarVault vault) {
        if (act == null || act.isFinishing()) return;
        String[] opts = {
            "💡 Generate Today's 3 Smart Ideas (Fayda + Nuksaan)",
            "⚖️ Check Any Idea's Fayda vs Nuksaan (Verdict)",
            "📝 Teach Zoya/JARVIS Something New Today",
            "📚 View What AI Learned Daily (_context/daily_learning.md)"
        };
        new AlertDialog.Builder(act)
            .setTitle("🧠 Daily Self-Learning AI Brain")
            .setItems(opts, (d, which) -> {
                if (which == 0) {
                    Toast.makeText(act, "Best AI model se aaj ke naye ideas bana rahe hain…", Toast.LENGTH_SHORT).show();
                    LEARN_EXEC.execute(() -> {
                        String res = generateDailyIdeas(act, vault, "");
                        AbuzarBus.log("ai", res);
                        act.runOnUiThread(() -> {
                            if (!act.isFinishing()) {
                                new AlertDialog.Builder(act)
                                    .setTitle("💡 Today's Learned Ideas")
                                    .setMessage(res)
                                    .setPositiveButton("Awesome", null)
                                    .show();
                            }
                        });
                    });
                } else if (which == 1) {
                    promptTextDialog(act, "⚖️ Idea / Decision Likhein", "Jaise: Naya AI SaaS app ya YouTube channel idea…", txt -> {
                        Toast.makeText(act, "Deep Fayda vs Nuksaan analyze ho raha hai…", Toast.LENGTH_SHORT).show();
                        LEARN_EXEC.execute(() -> {
                            String res = analyzeIdeaProsCons(act, vault, txt);
                            AbuzarBus.log("ai", res);
                            act.runOnUiThread(() -> {
                                if (!act.isFinishing()) {
                                    new AlertDialog.Builder(act)
                                        .setTitle("⚖️ Fayda vs Nuksaan")
                                        .setMessage(res)
                                        .setPositiveButton("OK", null)
                                        .show();
                                }
                            });
                        });
                    });
                } else if (which == 2) {
                    promptTextDialog(act, "📝 Teach Something New", "Naya rule, fact, goal ya preference likhein…", txt -> {
                        String res = learnExplicitLesson(act, vault, txt);
                        Toast.makeText(act, res, Toast.LENGTH_LONG).show();
                    });
                } else {
                    new AlertDialog.Builder(act)
                        .setTitle("📚 Daily Learned Memory")
                        .setMessage(summaryText(act))
                        .setPositiveButton("Close", null)
                        .show();
                }
            })
            .setNegativeButton("Close", null)
            .show();
    }

    private static void promptTextDialog(Activity act, String title, String hint, java.util.function.Consumer<String> onSubmit) {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(14 * act.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);
        EditText et = new EditText(act);
        et.setHint(hint);
        et.setMinLines(3);
        box.addView(et);
        new AlertDialog.Builder(act)
            .setTitle(title)
            .setView(box)
            .setPositiveButton("Run", (d, w) -> {
                String v = et.getText().toString().trim();
                if (!v.isEmpty()) onSubmit.accept(v);
            })
            .setNegativeButton("Cancel", null)
            .show();
    }
}
