package com.neuropilot.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;

/**
 * v16.8 Structured Second Brain (inspired by EricTechPro/jarvis):
 *   zoya_second_brain/
 *   ├── AGENTS.md          (AI operating rules, loaded first)
 *   ├── _context/index.md  (Owner goals, schedule & preferences)
 *   ├── _raw/              (IMMUTABLE read-only source archive; never overwritten)
 *   ├── _research/         (Auto-saved Deep Research & Ask-the-Globe briefs)
 *   └── projects/index.md  (Active projects tracker)
 * Fixed safety guarantees: rawReadOnly = true, telemetry = false.
 */
final class ZoyaSecondBrain {
    static final boolean RAW_READ_ONLY = true;
    static final boolean TELEMETRY_ENABLED = false;

    private static final String ROOT_DIR = "zoya_second_brain";
    private static volatile boolean seeded = false;

    private ZoyaSecondBrain() {}

    static File rootDir(Context ctx) {
        File dir = new File(ctx.getApplicationContext().getFilesDir(), ROOT_DIR);
        ensureSeeded(dir);
        return dir;
    }

    private static synchronized void ensureSeeded(File root) {
        if (seeded && root.isDirectory()) return;
        try {
            File ctxDir = new File(root, "_context");
            File rawDir = new File(root, "_raw");
            File resDir = new File(root, "_research");
            File projDir = new File(root, "projects");
            ctxDir.mkdirs();
            rawDir.mkdirs();
            resDir.mkdirs();
            projDir.mkdirs();

            File agents = new File(root, "AGENTS.md");
            if (!agents.exists()) {
                writeUtf8(agents,
                    "# AGENTS.md — NeuroPilot Second Brain Rules\n"
                    + "- Always read _context/index.md first to stay aligned with active goals.\n"
                    + "- Cite _raw/ notes when referenced; NEVER edit or delete _raw/ files (rawReadOnly=true).\n"
                    + "- Save all research summaries, Globe intel briefs, and synthesis into _research/.\n"
                    + "- Keep replies crisp, actionable, and zero-telemetry.\n");
            }
            File ctxIndex = new File(ctxDir, "index.md");
            if (!ctxIndex.exists()) {
                writeUtf8(ctxIndex,
                    "# Active Context\n"
                    + "- Primary Focus: NeuroPilot Zoya / JARVIS AI OS & daily productivity.\n"
                    + "- Preferred Style: Fast, direct, practical Hindi/Hinglish or clean English.\n");
            }
            File projIndex = new File(projDir, "index.md");
            if (!projIndex.exists()) {
                writeUtf8(projIndex,
                    "# Active Projects\n"
                    + "1. NeuroPilot Zoya / JARVIS v16.8 — Native Android AI OS + 3D Tactical Globe\n"
                    + "2. Content & Automation Workflows\n");
            }
            File rawReadme = new File(rawDir, "README.md");
            if (!rawReadme.exists()) {
                writeUtf8(rawReadme,
                    "# _raw/ (Read-Only Immutable Archive)\n"
                    + "Files archived here are strictly read-only source truth (rawReadOnly=true).\n");
            }
            seeded = true;
        } catch (Throwable ignored) {}
    }

    static String readFile(Context ctx, String relPath) {
        try {
            File f = safeResolve(rootDir(ctx), relPath);
            if (f == null || !f.isFile()) return "";
            try (FileInputStream fis = new FileInputStream(f)) {
                byte[] buf = new byte[(int) Math.min(24576L, f.length())];
                int n = fis.read(buf);
                return n > 0 ? new String(buf, 0, n, StandardCharsets.UTF_8) : "";
            }
        } catch (Throwable ignored) {
            return "";
        }
    }

    static boolean writeEditableFile(Context ctx, String relPath, String content) {
        if (relPath == null || relPath.startsWith("_raw/") || relPath.contains("..")) {
            return false; // Fixed safety rule: _raw/ is never overwritten
        }
        try {
            File f = safeResolve(rootDir(ctx), relPath);
            if (f == null) return false;
            File parent = f.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            writeUtf8(f, content == null ? "" : content);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Creates a brand-new immutable archive file inside _raw/ (never overwrites existing files). */
    static String archiveToRawImmutable(Context ctx, String title, String content) {
        if (content == null || content.isBlank()) return "";
        try {
            File rawDir = new File(rootDir(ctx), "_raw");
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
            String slug = sanitizeSlug(title);
            File target = new File(rawDir, stamp + "_" + slug + ".md");
            if (target.exists()) return ""; // rawReadOnly guarantee
            writeUtf8(target, "# " + (title == null || title.isBlank() ? "Raw Note" : title.trim())
                + "\nArchived: " + stamp + " (IMMUTABLE)\n\n" + content.trim() + "\n");
            return "_raw/" + target.getName();
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** Saves an AI synthesis / Ask-the-Globe brief into _research/. */
    static String saveResearchNote(Context ctx, String topic, String content) {
        if (content == null || content.isBlank()) return "";
        try {
            File resDir = new File(rootDir(ctx), "_research");
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
            String slug = sanitizeSlug(topic);
            File target = new File(resDir, stamp + "_" + slug + ".md");
            writeUtf8(target, "# " + (topic == null || topic.isBlank() ? "Research Brief" : topic.trim())
                + "\nDate: " + stamp + "\n\n" + content.trim() + "\n");
            return "_research/" + target.getName();
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** Compact grounded context injected into AbuzarVault.systemPrompt() (Owner mode only). */
    static String buildPromptContext(Context ctx) {
        if (ctx == null) return "";
        try {
            String rules = compactSnippet(readFile(ctx, "AGENTS.md"), 210);
            String context = compactSnippet(readFile(ctx, "_context/index.md"), 240);
            String projects = compactSnippet(readFile(ctx, "projects/index.md"), 200);
            String daily = compactSnippet(readFile(ctx, ZoyaDailyLearner.DAILY_LEARNING_FILE), 220);
            if (rules.isEmpty() && context.isEmpty() && projects.isEmpty() && daily.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            sb.append("SECOND BRAIN (rawReadOnly=true, telemetry=false): ");
            if (!rules.isEmpty()) sb.append("[AGENTS.md] ").append(rules).append(" ");
            if (!context.isEmpty()) sb.append("[_context] ").append(context).append(" ");
            if (!projects.isEmpty()) sb.append("[projects] ").append(projects).append(" ");
            if (!daily.isEmpty()) sb.append("[daily_learning] ").append(daily).append(" ");
            return sb.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    static int countFolderFiles(Context ctx, String subFolder) {
        File dir = new File(rootDir(ctx), subFolder);
        File[] list = dir.listFiles();
        return list == null ? 0 : list.length;
    }

    static String listLatestResearch(Context ctx, int limit) {
        File dir = new File(rootDir(ctx), "_research");
        File[] list = dir.listFiles();
        if (list == null || list.length == 0) return "Abhi _research/ mein koi saved brief nahi hai.";
        Arrays.sort(list, Comparator.comparingLong(File::lastModified).reversed());
        StringBuilder sb = new StringBuilder();
        int n = Math.min(limit, list.length);
        for (int i = 0; i < n; i++) {
            sb.append(i + 1).append(". ").append(list[i].getName()).append("\n");
        }
        return sb.toString().trim();
    }

    static void openHubDialog(Activity act, AbuzarVault vault) {
        if (act == null || act.isFinishing()) return;
        rootDir(act);
        float d = act.getResources().getDisplayMetrics().density;
        int pad = Math.round(14 * d);

        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad, pad, pad);

        TextView stats = new TextView(act);
        stats.setText(
            "🧠 STRUCTURED SECOND BRAIN (EricTech/JARVIS Architecture)\n"
            + "• Safety Locks: rawReadOnly = ON (fixed) · telemetry = OFF (fixed)\n"
            + "• _raw/ Immutable Notes: " + countFolderFiles(act, "_raw") + " file(s)\n"
            + "• _research/ Briefs: " + countFolderFiles(act, "_research") + " file(s)\n"
            + "• Auto-Grounded: AGENTS.md + _context + projects har chat mein active hain."
        );
        stats.setTextSize(12.5f);
        stats.setPadding(0, 0, 0, Math.round(10 * d));
        box.addView(stats);

        Button bAgents = new Button(act);
        bAgents.setText("📜 Edit AGENTS.md (AI Operating Rules)");
        bAgents.setOnClickListener(v -> openEditorDialog(act, "AGENTS.md", "Edit AGENTS.md"));
        box.addView(bAgents);

        Button bContext = new Button(act);
        bContext.setText("🎯 Edit _context/index.md (Goals & Context)");
        bContext.setOnClickListener(v -> openEditorDialog(act, "_context/index.md", "Edit _context/index.md"));
        box.addView(bContext);

        Button bProjects = new Button(act);
        bProjects.setText("🚀 Edit projects/index.md (Active Projects)");
        bProjects.setOnClickListener(v -> openEditorDialog(act, "projects/index.md", "Edit projects/index.md"));
        box.addView(bProjects);

        Button bRaw = new Button(act);
        bRaw.setText("🔒 Archive Read-Only Note into _raw/");
        bRaw.setOnClickListener(v -> openRawArchiveDialog(act));
        box.addView(bRaw);

        Button bRes = new Button(act);
        bRes.setText("📚 View _research/ Saved Briefs (" + countFolderFiles(act, "_research") + ")");
        bRes.setOnClickListener(v -> new AlertDialog.Builder(act)
            .setTitle("📚 _research/ Saved Intelligence Briefs")
            .setMessage(listLatestResearch(act, 12))
            .setPositiveButton("Close", null)
            .show());
        box.addView(bRes);

        ScrollView sc = new ScrollView(act);
        sc.addView(box);
        new AlertDialog.Builder(act)
            .setTitle("🧠 Second Brain (AGENTS.md · _context · _raw)")
            .setView(sc)
            .setNegativeButton("Close", null)
            .show();
    }

    private static void openEditorDialog(Activity act, String relPath, String title) {
        EditText et = new EditText(act);
        et.setText(readFile(act, relPath));
        et.setMinLines(8);
        et.setTypeface(Typeface.MONOSPACE);
        et.setTextSize(12.5f);
        new AlertDialog.Builder(act)
            .setTitle(title)
            .setView(et)
            .setPositiveButton("Save", (d, w) -> {
                boolean ok = writeEditableFile(act, relPath, et.getText().toString());
                Toast.makeText(act, ok ? ("Saved " + relPath) : "Save failed", Toast.LENGTH_SHORT).show();
                if (ok) AbuzarBus.log("sys", "🧠 Second Brain updated: " + relPath);
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private static void openRawArchiveDialog(Activity act) {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(14 * act.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);
        EditText titleEt = new EditText(act);
        titleEt.setHint("Title (e.g. Client Meeting / Idea)");
        EditText bodyEt = new EditText(act);
        bodyEt.setHint("Source note (saved strictly read-only in _raw/)");
        bodyEt.setMinLines(5);
        box.addView(titleEt);
        box.addView(bodyEt);
        new AlertDialog.Builder(act)
            .setTitle("🔒 Archive to _raw/ (Read-Only)")
            .setView(box)
            .setPositiveButton("Archive", (d, w) -> {
                String saved = archiveToRawImmutable(act, titleEt.getText().toString(), bodyEt.getText().toString());
                if (!saved.isEmpty()) {
                    Toast.makeText(act, "Archived read-only: " + saved, Toast.LENGTH_SHORT).show();
                    AbuzarBus.log("sys", "🔒 Second Brain _raw archived: " + saved);
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private static File safeResolve(File root, String relPath) {
        if (relPath == null || relPath.isBlank() || relPath.contains("..")) return null;
        return new File(root, relPath);
    }

    private static String sanitizeSlug(String raw) {
        if (raw == null || raw.isBlank()) return "note";
        String s = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
        if (s.length() > 28) s = s.substring(0, 28);
        return s.isEmpty() ? "note" : s;
    }

    private static String compactSnippet(String s, int maxLen) {
        if (s == null || s.isBlank()) return "";
        String clean = s.replaceAll("#+\\s*", "").replaceAll("\\s+", " ").trim();
        return clean.length() > maxLen ? clean.substring(0, maxLen) + "…" : clean;
    }

    private static void writeUtf8(File f, String text) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(text.getBytes(StandardCharsets.UTF_8));
            fos.flush();
        }
    }
}
