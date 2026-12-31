package com.neuropilot.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * v17.0 5-Specialist Background Subagent Crew
 * (ported from EricTechPro/jarvis subagents.mjs + agents.mjs + quote.mjs).
 * Runs up to 3 specialists concurrently on background threads without blocking Live Voice or Chat:
 *   1. Scout    — Web research, fact verification & source cross-checking
 *   2. Builder  — Code, scripts, web apps, fixes & technical implementation
 *   3. Writer   — Polished documents, scripts, emails & proposals
 *   4. Reviewer — Strict bug audit & review (reports real issues first)
 *   5. Tidier   — Organizes files, notes, Second Brain & action checklists (never deletes)
 * Every dispatch carries the verbatim user quote and auto-saves finished reports to _research/.
 */
final class ZoyaSubagentCrew {
    record Specialist(String id, String label, String badge, boolean useSearch, String rolePrompt) {}
    record JobRecord(String id, String specialist, String task, String status, String result, String savedPath, String time) {}

    static final int MAX_CONCURRENT = 3;
    private static final ExecutorService POOL = Executors.newFixedThreadPool(MAX_CONCURRENT, r -> {
        Thread t = new Thread(r, "zoya-subagent");
        t.setDaemon(true);
        return t;
    });
    private static final AtomicInteger ACTIVE = new AtomicInteger(0);
    private static final AtomicInteger JOB_SEQ = new AtomicInteger(0);
    private static final List<JobRecord> HISTORY = Collections.synchronizedList(new ArrayList<>());

    private static final Specialist[] CREW = {
        new Specialist(
            "scout", "Scout", "🔍 Scout · Web Research", true,
            "You are the Scout specialist in the NeuroPilot JARVIS crew. Research thoroughly, cross-check facts, give concrete numbers/dates/sources, and state plainly anything unconfirmed."
        ),
        new Specialist(
            "builder", "Builder", "🛠️ Builder · Code & Systems", false,
            "You are the Builder specialist in the NeuroPilot JARVIS crew. Deliver complete, working, bug-free code, commands, or technical steps rather than vague plans."
        ),
        new Specialist(
            "writer", "Writer", "✍️ Writer · Copy & Docs", false,
            "You are the Writer specialist in the NeuroPilot JARVIS crew. Produce finished, ready-to-send text matching the requested language, tone, and length without fluff."
        ),
        new Specialist(
            "reviewer", "Reviewer", "🧪 Reviewer · Bug Audit", false,
            "You are the Reviewer specialist in the NeuroPilot JARVIS crew. Audit carefully, report real bugs/edge cases first with exact fixes, and do not rewrite what already works."
        ),
        new Specialist(
            "tidier", "Tidier", "🗂️ Tidier · Organizer", false,
            "You are the Tidier specialist in the NeuroPilot JARVIS crew. Create clean structured folders, checklists, or Second Brain organization plans safely without deleting anything."
        )
    };

    private ZoyaSubagentCrew() {}

    static int activeCount() {
        return Math.max(0, ACTIVE.get());
    }

    static Specialist findSpecialist(String raw) {
        if (raw == null || raw.isBlank()) return CREW[0];
        String low = raw.trim().toLowerCase(Locale.ROOT);
        for (Specialist s : CREW) {
            if (low.contains(s.id()) || low.contains(s.label().toLowerCase(Locale.ROOT))) return s;
        }
        if (low.contains("research") || low.contains("search")) return CREW[0];
        if (low.contains("code") || low.contains("build") || low.contains("dev")) return CREW[1];
        if (low.contains("write") || low.contains("script") || low.contains("email")) return CREW[2];
        if (low.contains("review") || low.contains("audit") || low.contains("check")) return CREW[3];
        if (low.contains("tidy") || low.contains("organ") || low.contains("sort")) return CREW[4];
        return CREW[0];
    }

    static String detectSpecialistTrigger(String rawText) {
        if (rawText == null || rawText.isBlank()) return null;
        String low = rawText.trim().toLowerCase(Locale.ROOT);
        for (Specialist s : CREW) {
            if (low.startsWith(s.id() + " agent") || low.contains(s.id() + " agent")
                || low.startsWith("@" + s.id() + " ") || low.startsWith(s.id() + ":")) {
                return s.id();
            }
        }
        return null;
    }

    /** Launches specialist asynchronously without blocking main chat or voice. */
    static String dispatchAsync(
        Context ctx,
        AbuzarVault vault,
        String specialistRaw,
        String verbatimTask,
        Consumer<String> onCompleteNotify
    ) {
        if (ctx == null || vault == null) return "FAILED: Context unavailable.";
        String task = verbatimTask == null ? "" : verbatimTask.trim();
        if (task.isEmpty()) return "FAILED: Give a clear task for the specialist agent.";
        if (ACTIVE.get() >= MAX_CONCURRENT) {
            return "⏳ Already " + MAX_CONCURRENT + " specialist agents running in parallel. Wait a few seconds for one to finish.";
        }

        final Specialist spec = findSpecialist(specialistRaw);
        final Context app = ctx.getApplicationContext();
        final String jobId = "AG-" + JOB_SEQ.incrementAndGet();
        final String ts = new SimpleDateFormat("HH:mm", Locale.US).format(new Date());

        AbuzarBus.log("sys", "🤖 Dispatched " + spec.badge() + " [" + jobId + "] in background…");
        ACTIVE.incrementAndGet();

        POOL.execute(() -> {
            try {
                AbuzarBrainApi api = new AbuzarBrainApi(app, vault);
                String sbCtx = vault.isPublicUserMode() ? "" : ZoyaSecondBrain.buildPromptContext(app);
                String sys = spec.rolePrompt()
                    + "\nReply in clear, concise Hindi/Hinglish or clean English matching the user's wording."
                    + (sbCtx.isEmpty() ? "" : ("\n" + sbCtx));
                // Verbatim user-quote handoff (quote.mjs pattern) prevents goal drift
                String prompt = "VERBATIM USER REQUEST:\n\"\"\"\n" + task + "\n\"\"\"\n\nDeliver the finished specialist output now.";

                AbuzarBrainApi.Reply rep = api.generateWithSystem(sys, prompt, null, false, 700, 0.35, spec.useSearch());
                if (rep.ok()) {
                    String saved = ZoyaSecondBrain.saveResearchNote(app, spec.id() + "_" + jobId, rep.text());
                    recordHistory(new JobRecord(jobId, spec.label(), task, "DONE", rep.text(), saved, ts));
                    String header = "✅ " + spec.badge() + " [" + jobId + "] finished"
                        + (saved.isEmpty() ? "" : (" · Saved: " + saved)) + ":\n\n" + rep.text();
                    AbuzarBus.log("ai", header);
                    if (onCompleteNotify != null) {
                        onCompleteNotify.accept(spec.label() + " agent ka kaam poora ho gaya hai, report chat aur Second Brain mein save kar di hai.");
                    }
                } else {
                    recordHistory(new JobRecord(jobId, spec.label(), task, "FAILED", rep.text(), "", ts));
                    AbuzarBus.log("sys", "⚠️ " + spec.label() + " [" + jobId + "] failed: " + rep.text());
                }
            } catch (Throwable t) {
                recordHistory(new JobRecord(jobId, spec.label(), task, "ERROR", String.valueOf(t.getMessage()), "", ts));
                AbuzarBus.log("sys", "⚠️ " + spec.label() + " [" + jobId + "] error: " + t.getMessage());
            } finally {
                ACTIVE.decrementAndGet();
            }
        });

        return "🚀 " + spec.badge() + " [" + jobId + "] background mein start ho gaya hai. Aap normal baat jaari rakh sakte hain — result aate hi chat aur Second Brain mein dikhega.";
    }

    private static void recordHistory(JobRecord rec) {
        HISTORY.add(0, rec);
        while (HISTORY.size() > 15) HISTORY.remove(HISTORY.size() - 1);
    }

    static String formatHistorySummary() {
        if (HISTORY.isEmpty()) return "Abhi koi background specialist run nahi hua hai.";
        StringBuilder sb = new StringBuilder();
        synchronized (HISTORY) {
            for (JobRecord r : HISTORY) {
                String shortTask = r.task().length() > 42 ? r.task().substring(0, 41) + "…" : r.task();
                sb.append("• [").append(r.time()).append("] ").append(r.specialist())
                  .append(" (").append(r.status()).append("): ").append(shortTask);
                if (!r.savedPath().isEmpty()) sb.append(" → ").append(r.savedPath());
                sb.append("\n");
            }
        }
        return sb.toString().trim();
    }

    static void openCrewDialog(Activity act, AbuzarVault vault) {
        if (act == null || act.isFinishing()) return;
        String[] items = new String[CREW.length + 1];
        for (int i = 0; i < CREW.length; i++) items[i] = CREW[i].badge();
        items[CREW.length] = "📋 View Recent Specialist Reports (" + HISTORY.size() + ")";

        new AlertDialog.Builder(act)
            .setTitle("🤖 5-Specialist Subagent Crew (" + activeCount() + "/" + MAX_CONCURRENT + " active)")
            .setItems(items, (d, which) -> {
                if (which == CREW.length) {
                    new AlertDialog.Builder(act)
                        .setTitle("📋 Specialist Run History")
                        .setMessage(formatHistorySummary())
                        .setPositiveButton("Close", null)
                        .show();
                    return;
                }
                Specialist picked = CREW[which];
                LinearLayout box = new LinearLayout(act);
                box.setOrientation(LinearLayout.VERTICAL);
                int pad = Math.round(14 * act.getResources().getDisplayMetrics().density);
                box.setPadding(pad, pad, pad, pad);
                EditText taskEt = new EditText(act);
                taskEt.setHint("Give " + picked.label() + " a task…");
                taskEt.setMinLines(3);
                box.addView(taskEt);
                new AlertDialog.Builder(act)
                    .setTitle("Dispatch " + picked.badge())
                    .setView(box)
                    .setPositiveButton("Launch Async", (d2, w2) -> {
                        String t = taskEt.getText().toString().trim();
                        if (!t.isEmpty()) {
                            String res = dispatchAsync(act, vault, picked.id(), t, null);
                            Toast.makeText(act, res, Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            })
            .setNegativeButton("Close", null)
            .show();
    }
}
