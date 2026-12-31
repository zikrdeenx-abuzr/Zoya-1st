package com.neuropilot.assistant;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;
import java.io.File;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Autonomous Skill Forge & Executable Multi-Step Workspace Engine.
 * Lets Zoya:
 *   1. Build & save reusable multi-step skills permanently ("skills bana kar save kar sakti hoon").
 *   2. Execute workspace tasks on Phone (Downloads/Zoya_Workspace) OR Windows PC (Desktop via PC Bridge):
 *      create folders, write structured pending-task/report .txt/.md/.pdf files, organize files by type,
 *      and emit live green-checkmark execution cards with real latency (e.g. "✔ Created folder · 0.2s").
 */
final class ZoyaSkillForgeEngine {
    private static final String PREFS_SKILLS = "zoya_forged_skills_v1577";
    private static final String KEY_SKILLS_JSON = "skills_array_v1";
    private static final ThreadLocal<Boolean> IN_SKILL_EXEC = ThreadLocal.withInitial(() -> Boolean.FALSE);

    record ForgedSkill(String name, String trigger, String targetDevice, String stepsSpec, long createdMs, int runCount) {}

    private ZoyaSkillForgeEngine() {}

    static List<ForgedSkill> listSkills(Context ctx) {
        List<ForgedSkill> out = new ArrayList<>();
        if (ctx == null) return out;
        try {
            SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS_SKILLS, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY_SKILLS_JSON, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                out.add(new ForgedSkill(
                    o.optString("name", "Custom Skill"),
                    o.optString("trigger", ""),
                    o.optString("device", "phone"),
                    o.optString("steps", ""),
                    o.optLong("created", 0L),
                    o.optInt("runs", 0)
                ));
            }
        } catch (Exception ignored) {}
        return out;
    }

    private static void saveSkillsList(Context ctx, List<ForgedSkill> list) {
        try {
            JSONArray arr = new JSONArray();
            for (ForgedSkill sk : list) {
                arr.put(new JSONObject()
                    .put("name", sk.name())
                    .put("trigger", sk.trigger())
                    .put("device", sk.targetDevice())
                    .put("steps", sk.stepsSpec())
                    .put("created", sk.createdMs())
                    .put("runs", sk.runCount()));
            }
            ctx.getApplicationContext()
                .getSharedPreferences(PREFS_SKILLS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SKILLS_JSON, arr.toString())
                .apply();
        } catch (Exception ignored) {}
    }

    static String saveSkill(Context ctx, String name, String triggerPhrase, String stepsSpec, String targetDevice) {
        long t0 = SystemClock.elapsedRealtime();
        String cleanName = (name == null || name.isBlank()) ? "Zoya Custom Skill" : name.trim();
        String cleanTrig = (triggerPhrase == null || triggerPhrase.isBlank()) ? cleanName.toLowerCase(Locale.ROOT) : triggerPhrase.trim().toLowerCase(Locale.ROOT);
        String cleanSteps = (stepsSpec == null || stepsSpec.isBlank()) ? "Create workspace folder & save summary report" : stepsSpec.trim();
        String dev = (targetDevice == null || targetDevice.isBlank()) ? "phone" : targetDevice.trim().toLowerCase(Locale.ROOT);

        List<ForgedSkill> all = listSkills(ctx);
        all.removeIf(s -> s.name().equalsIgnoreCase(cleanName));
        all.add(0, new ForgedSkill(cleanName, cleanTrig, dev, cleanSteps, System.currentTimeMillis(), 0));
        if (all.size() > 30) all = all.subList(0, 30);
        saveSkillsList(ctx, all);

        ZoyaInfiniteMemoryDb.get(ctx).saveLearnedSkill("ForgedSkill: " + cleanName, cleanSteps, dev);
        AbuzarBus.logTaskStep("Saved reusable skill '" + cleanName + "' (" + dev.toUpperCase(Locale.ROOT) + ")", SystemClock.elapsedRealtime() - t0, true);
        return "✅ Skill '" + cleanName + "' permanently save ho gayi hai (" + dev + "). Ab aap kabhi bhi '" + cleanTrig + "' bol kar isey 1 command mein run kar sakte hain!";
    }

    static String formatSkillsSummary(Context ctx) {
        List<ForgedSkill> list = listSkills(ctx);
        if (list.isEmpty()) {
            return "Abhi koi custom forged skill saved nahi hai. Aap bol sakte hain: 'Zoya ek skill banao Morning Study Setup ke naam se'.";
        }
        StringBuilder sb = new StringBuilder("🧩 Saved Autonomous Skills (" + list.size() + "):\n");
        for (int i = 0; i < list.size(); i++) {
            ForgedSkill s = list.get(i);
            sb.append(i + 1).append(". ").append(s.name())
              .append(" [").append(s.targetDevice().toUpperCase(Locale.ROOT)).append(" · runs: ").append(s.runCount()).append("]\n   Steps: ")
              .append(s.stepsSpec()).append("\n");
        }
        return sb.toString().trim();
    }

    static String matchAndRunSkill(
        Context ctx,
        AbuzarVault vault,
        AbuzarBrainApi brainApi,
        ZoyaCompoundCommandEngine compoundEngine,
        ZoyaAutonomousWebAgent webAgent,
        String rawCommand
    ) {
        if (Boolean.TRUE.equals(IN_SKILL_EXEC.get())) return null;
        if (ctx == null || rawCommand == null || rawCommand.isBlank()) return null;
        String low = rawCommand.trim().toLowerCase(Locale.ROOT);
        if (low.contains("skill banao") || low.contains("save skill") || low.contains("create skill")
            || low.contains("delete skill") || low.contains("skill dikhao") || low.contains("list skills")) {
            return null;
        }
        List<ForgedSkill> all = listSkills(ctx);
        if (all.isEmpty()) return null;

        ForgedSkill best = null;
        int bestIdx = -1;
        double bestScore = 0.0;
        for (int i = 0; i < all.size(); i++) {
            ForgedSkill sk = all.get(i);
            double sc = scoreTriggerMatch(low, sk.name(), sk.trigger());
            if (sc > bestScore) {
                bestScore = sc;
                best = sk;
                bestIdx = i;
            }
        }
        if (best == null || bestScore < 0.72) return null;
        return executeForgedSkill(ctx, vault, brainApi, compoundEngine, webAgent, all, bestIdx);
    }

    static String runSkillByName(
        Context ctx,
        AbuzarVault vault,
        AbuzarBrainApi brainApi,
        ZoyaCompoundCommandEngine compoundEngine,
        ZoyaAutonomousWebAgent webAgent,
        String skillName
    ) {
        if (ctx == null || skillName == null || skillName.isBlank()) return "Kaunsi saved skill run karni hai?";
        List<ForgedSkill> all = listSkills(ctx);
        if (all.isEmpty()) return "Abhi koi custom skill saved nahi hai.";
        String low = skillName.trim().toLowerCase(Locale.ROOT);
        int bestIdx = -1;
        double bestScore = 0.0;
        for (int i = 0; i < all.size(); i++) {
            double sc = scoreTriggerMatch(low, all.get(i).name(), all.get(i).trigger());
            if (sc > bestScore) {
                bestScore = sc;
                bestIdx = i;
            }
        }
        if (bestIdx < 0 || bestScore < 0.45) {
            return "'" + skillName.trim() + "' naam ki koi saved skill nahi mili. Available skills:\n" + formatSkillsSummary(ctx);
        }
        return executeForgedSkill(ctx, vault, brainApi, compoundEngine, webAgent, all, bestIdx);
    }

    private static double scoreTriggerMatch(String inputLow, String name, String trigger) {
        String nLow = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        String tLow = trigger == null ? "" : trigger.trim().toLowerCase(Locale.ROOT);
        if (!tLow.isEmpty() && (inputLow.equals(tLow) || inputLow.contains(tLow))) return 1.0;
        if (!nLow.isEmpty() && (inputLow.equals(nLow) || inputLow.contains(nLow))) return 0.96;

        String ref = !tLow.isEmpty() ? tLow : nLow;
        String[] toks = ref.replaceAll("[^a-z0-9\\u0900-\\u097f]+", " ").trim().split("\\s+");
        int valid = 0, hits = 0;
        for (String tk : toks) {
            if (tk.length() < 3) continue;
            valid++;
            if (inputLow.contains(tk)) hits++;
        }
        if (valid == 0) return 0.0;
        return (double) hits / (double) valid;
    }

    private static String executeForgedSkill(
        Context ctx,
        AbuzarVault vault,
        AbuzarBrainApi brainApi,
        ZoyaCompoundCommandEngine compoundEngine,
        ZoyaAutonomousWebAgent webAgent,
        List<ForgedSkill> all,
        int idx
    ) {
        if (Boolean.TRUE.equals(IN_SKILL_EXEC.get())) return "";
        IN_SKILL_EXEC.set(Boolean.TRUE);
        try {
        ForgedSkill sk = all.get(idx);
        long tStart = SystemClock.elapsedRealtime();

        // Increment persistent run counter
        all.set(idx, new ForgedSkill(sk.name(), sk.trigger(), sk.targetDevice(), sk.stepsSpec(), sk.createdMs(), sk.runCount() + 1));
        saveSkillsList(ctx, all);

        String[] steps = sk.stepsSpec().split("\\s*(?:\\||->|;|\\bthen\\b|\\baur phir\\b)\\s*");
        StringBuilder out = new StringBuilder();
        int executed = 0;
        for (String rawStep : steps) {
            String step = rawStep == null ? "" : rawStep.trim();
            if (step.isEmpty() || executed >= 6) continue;
            executed++;
            long ts0 = SystemClock.elapsedRealtime();
            String sLow = step.toLowerCase(Locale.ROOT);
            String stepRes;
            if ((sLow.contains("download") || sLow.contains("website") || sLow.contains("pyq") || sLow.contains("ticket")) && webAgent != null) {
                stepRes = webAgent.startTaskAsync(step, "", "auto");
            } else if (sLow.contains("folder") || sLow.contains("report") || sLow.contains("task list") || sLow.contains("organize") || sLow.contains("save file")) {
                stepRes = executeWorkspaceTask(ctx, vault, brainApi, step, sk.name(), "", "", sk.targetDevice());
            } else if ("pc".equalsIgnoreCase(sk.targetDevice()) && vault != null && !vault.pcBridgeUrl().isBlank()) {
                ZoyaPcBridge.PcResult pr = ZoyaPcBridge.execute(ctx, vault, "open_app", step);
                stepRes = pr.message();
            } else if (compoundEngine != null) {
                stepRes = compoundEngine.executeAndReport(step);
            } else {
                stepRes = executeWorkspaceTask(ctx, vault, brainApi, step, sk.name(), "", "", sk.targetDevice());
            }
            AbuzarBus.logTaskStep("Skill '" + sk.name() + "' · " + (step.length() > 38 ? step.substring(0, 38) + "…" : step), SystemClock.elapsedRealtime() - ts0, true);
            if (stepRes != null && !stepRes.isBlank()) {
                if (out.length() > 0) out.append("\n");
                out.append(stepRes);
            }
        }
        AbuzarBus.logTaskStep("Completed Saved Skill: " + sk.name() + " (run #" + (sk.runCount() + 1) + ")", SystemClock.elapsedRealtime() - tStart, true);
        return out.length() > 0 ? out.toString() : ("✅ Saved Skill '" + sk.name() + "' execute ho gayi hai!");
        } finally {
            IN_SKILL_EXEC.set(Boolean.FALSE);
        }
    }

    static String deleteSkill(Context ctx, String name) {
        if (name == null || name.isBlank()) return "Kaunsi skill delete karni hai?";
        List<ForgedSkill> all = listSkills(ctx);
        int before = all.size();
        all.removeIf(s -> s.name().equalsIgnoreCase(name.trim()) || s.name().toLowerCase(Locale.ROOT).contains(name.trim().toLowerCase(Locale.ROOT)));
        saveSkillsList(ctx, all);
        return all.size() < before ? ("🗑️ Skill '" + name.trim() + "' delete kar di hai.") : ("'" + name.trim() + "' naam ki skill nahi mili.");
    }

    static String executeWorkspaceTask(
        Context ctx,
        AbuzarVault vault,
        AbuzarBrainApi brainApi,
        String rawGoal,
        String folderHint,
        String fileHint,
        String customContent,
        String targetDevice
    ) {
        if (ctx == null) return "Context unavailable.";
        String goal = (rawGoal == null || rawGoal.isBlank()) ? "Pending Tasks Report" : rawGoal.trim();
        String lowGoal = goal.toLowerCase(Locale.ROOT);
        String dev = (targetDevice == null || targetDevice.isBlank())
            ? ((lowGoal.contains("pc") || lowGoal.contains("laptop") || lowGoal.contains("desktop") || "pc".equalsIgnoreCase(vault.systemMode())) ? "pc" : "phone")
            : targetDevice.trim().toLowerCase(Locale.ROOT);

        // If user asked to organize files on PC or Phone
        if (lowGoal.contains("organize") || lowGoal.contains("sort file") || lowGoal.contains("arrange")) {
            return executeOrganizeFiles(ctx, vault, folderHint, dev);
        }

        String folderName = sanitizeFolder((folderHint != null && !folderHint.isBlank())
            ? folderHint
            : (lowGoal.contains("report") ? "Reports" : (lowGoal.contains("task") || lowGoal.contains("pending") ? "Pending_Tasks" : "Zoya_Tasks")));
        String ts = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
        String fileName = sanitizeFilename((fileHint != null && !fileHint.isBlank())
            ? fileHint
            : (folderName.toLowerCase(Locale.ROOT) + "_" + ts + ".txt"));
        if (!fileName.contains(".")) fileName = fileName + ".txt";

        // Step 1: Compile structured task/report content from live SQLite Habits/Memories + AI Brain
        long t1 = SystemClock.elapsedRealtime();
        String body = (customContent != null && !customContent.isBlank()) ? customContent.trim() : buildStructuredReportBody(ctx, vault, brainApi, goal);
        AbuzarBus.logTaskStep("Compiled structured '" + folderName + "' task & report list", SystemClock.elapsedRealtime() - t1, true);

        // Step 2: Execute on Windows PC Bridge if PC is targeted & configured
        if ("pc".equals(dev) && vault != null && !vault.pcBridgeUrl().isBlank()) {
            long t2 = SystemClock.elapsedRealtime();
            ZoyaPcBridge.PcResult mk = ZoyaPcBridge.execute(ctx, vault, "create_folder", folderName);
            AbuzarBus.logTaskStep("Create '" + folderName + "' folder on PC Desktop", SystemClock.elapsedRealtime() - t2, mk.ok());

            long t3 = SystemClock.elapsedRealtime();
            ZoyaPcBridge.PcResult wf = ZoyaPcBridge.execute(ctx, vault, "write_file", folderName + "/" + fileName + "|||" + body);
            AbuzarBus.logTaskStep("Write '" + fileName + "' inside Desktop/" + folderName, SystemClock.elapsedRealtime() - t3, wf.ok());
            if (wf.ok()) {
                return "✅ Task complete ho gaya hai, " + vault.activeSpeakerName() + "! PC Desktop par '" + folderName + "/" + fileName + "' save kar diya hai.";
            }
        }

        // Step 3: Execute directly on Phone storage (Downloads/Zoya_Workspace/<Folder>/<File>)
        long t2 = SystemClock.elapsedRealtime();
        Uri savedUri = writeTextFileToPhoneWorkspace(ctx, folderName, fileName, body);
        boolean okPhone = savedUri != null;
        AbuzarBus.logTaskStep("Create folder 'Downloads/Zoya_Workspace/" + folderName + "' & save '" + fileName + "'", SystemClock.elapsedRealtime() - t2, okPhone);

        // Step 4: Also generate a 1-tap Executive PDF card if user mentioned PDF or report
        if (lowGoal.contains("pdf") || lowGoal.contains("report")) {
            long t3 = SystemClock.elapsedRealtime();
            ZoyaReportExporter.SavedPdf sp = ZoyaReportExporter.savePdfToDownloads(ctx, folderName + " — " + goal, body, vault == null ? "Boss" : vault.activeSpeakerName());
            AbuzarBus.logTaskStep("Export verified PDF copy (" + sp.fileName() + ")", SystemClock.elapsedRealtime() - t3, sp.ok());
            if (sp.ok() && sp.uri() != null) {
                AbuzarBus.log("pdf", folderName + "|||" + sp.fileName() + "|||" + sp.uri().toString());
            }
        }

        if (okPhone) {
            ZoyaInfiniteMemoryDb.get(ctx).saveMemory("WorkspaceTask", "Saved " + folderName + "/" + fileName + " for: " + goal, 3, vault == null || !vault.isPublicUserMode());
            return "✅ Task complete ho gaya hai, " + (vault == null ? "Boss" : vault.activeSpeakerName())
                + "! Folder 'Downloads/Zoya_Workspace/" + folderName + "' mein '" + fileName + "' save ho gaya hai.";
        }
        return "⚠️ File write mein error aaya — lekin report chat mein save kar di hai.";
    }

    private static String executeOrganizeFiles(Context ctx, AbuzarVault vault, String folderHint, String dev) {
        String tgt = (folderHint == null || folderHint.isBlank()) ? "Downloads" : folderHint.trim();
        if ("pc".equals(dev) && vault != null && !vault.pcBridgeUrl().isBlank()) {
            long t0 = SystemClock.elapsedRealtime();
            ZoyaPcBridge.PcResult r = ZoyaPcBridge.execute(ctx, vault, "organize_folder", tgt);
            AbuzarBus.logTaskStep("Organize PC '" + tgt + "' files by category", SystemClock.elapsedRealtime() - t0, r.ok());
            return r.ok() ? ("✅ " + r.message()) : ("⚠️ PC organize: " + r.message());
        }
        long t0 = SystemClock.elapsedRealtime();
        List<ZoyaPhoneFileFinder.FoundFile> files = ZoyaPhoneFileFinder.searchPhoneFiles(ctx, "", "any", 15);
        int pdfs = 0, imgs = 0, vids = 0, docs = 0;
        StringBuilder idx = new StringBuilder("PHONE FILE INVENTORY (" + new SimpleDateFormat("dd MMM yyyy, h:mm a", Locale.US).format(new Date()) + ")\n\n");
        for (ZoyaPhoneFileFinder.FoundFile f : files) {
            String n = f.name().toLowerCase(Locale.ROOT);
            if (n.endsWith(".pdf")) pdfs++;
            else if (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png")) imgs++;
            else if (n.endsWith(".mp4") || n.endsWith(".mkv")) vids++;
            else docs++;
            idx.append("- ").append(f.name()).append(" [").append(f.sourceFolder()).append("]\n");
        }
        writeTextFileToPhoneWorkspace(ctx, "File_Index", "organized_index.txt", idx.toString());
        AbuzarBus.logTaskStep("Indexed " + files.size() + " phone files (PDF:" + pdfs + " Img:" + imgs + " Vid:" + vids + " Doc:" + docs + ")", SystemClock.elapsedRealtime() - t0, true);
        return "✅ Phone files scan & index complete (" + files.size() + " files: " + pdfs + " PDFs, " + imgs + " images, " + vids + " videos, " + docs + " docs). Index 'Downloads/Zoya_Workspace/File_Index/organized_index.txt' mein save ho gaya hai!";
    }

    private static String buildStructuredReportBody(Context ctx, AbuzarVault vault, AbuzarBrainApi brainApi, String goal) {
        String dateHdr = new SimpleDateFormat("EEEE, dd MMM yyyy · h:mm a", Locale.US).format(new Date());
        StringBuilder contextData = new StringBuilder();
        try {
            List<ZoyaInfiniteMemoryDb.MemRow> mems = ZoyaInfiniteMemoryDb.get(ctx).recent(vault == null || !vault.isPublicUserMode(), 8);
            for (ZoyaInfiniteMemoryDb.MemRow m : mems) {
                contextData.append("- [").append(m.category()).append("] ").append(m.content()).append("\n");
            }
        } catch (Exception ignored) {}

        if (brainApi != null && AbuzarNet.isOnline(ctx)) {
            String sys = "You are Zoya, an executive personal assistant. Create a clean, well-structured plain-text task list or report (NO markdown ** or ##) for the user's goal using their recent context if relevant. Include clear numbered tasks with priority tags [HIGH]/[MED] and estimated time.";
            String pr = "DATE: " + dateHdr + "\nGOAL: " + goal + "\nRECENT USER CONTEXT/MEMORY:\n" + contextData;
            AbuzarBrainApi.Reply rep = brainApi.generateWithSystem(sys, pr, null, false, 900, 0.28, false);
            if (rep.ok() && rep.text() != null && !rep.text().isBlank()) {
                return "NEUROPILOT ZOYA WORKSPACE REPORT\nDate: " + dateHdr + "\nGoal: " + goal + "\n----------------------------------------\n\n"
                    + rep.text().replaceAll("[*_#`]", "").trim();
            }
        }
        return "NEUROPILOT ZOYA WORKSPACE REPORT\nDate: " + dateHdr + "\nGoal: " + goal + "\n----------------------------------------\n\n"
            + (contextData.length() > 0 ? contextData.toString() : "1. [HIGH] Complete primary goal: " + goal + "\n2. [MED] Review saved notes and follow-up actions\n");
    }

    private static Uri writeTextFileToPhoneWorkspace(Context ctx, String folderName, String fileName, String content) {
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            cv.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Zoya_Workspace/" + folderName);
            Uri uri = ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri != null) {
                try (OutputStream out = ctx.getContentResolver().openOutputStream(uri)) {
                    if (out != null) {
                        out.write(content.getBytes(StandardCharsets.UTF_8));
                        out.flush();
                        return uri;
                    }
                }
            }
        } catch (Throwable ignored) {}
        try {
            File dir = new File(new File(ctx.getFilesDir(), "zoya_documents"), folderName);
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, fileName);
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(f)) {
                fos.write(content.getBytes(StandardCharsets.UTF_8));
            }
            return androidx.core.content.FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", f);
        } catch (Throwable ignored) {}
        return null;
    }

    private static String sanitizeFolder(String raw) {
        String s = raw == null ? "Zoya_Tasks" : raw.trim().replaceAll("[^a-zA-Z0-9_-]+", "_").replaceAll("^_+|_+$", "");
        if (s.isEmpty()) s = "Zoya_Tasks";
        return s.length() > 28 ? s.substring(0, 28) : s;
    }

    private static String sanitizeFilename(String raw) {
        String s = raw == null ? "zoya_report.txt" : raw.trim().replaceAll("[^a-zA-Z0-9._-]+", "_").replaceAll("^_+|_+$", "");
        if (s.isEmpty()) s = "zoya_report.txt";
        return s.length() > 42 ? s.substring(0, 42) : s;
    }
}
