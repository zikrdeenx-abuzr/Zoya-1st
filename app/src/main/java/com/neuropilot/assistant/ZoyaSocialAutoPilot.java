package com.neuropilot.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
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
import org.json.JSONObject;

/**
 * v17.5 Unified Creator & Inbox Auto-Pilot (YouTube · Instagram · WhatsApp · Gmail + n8n MCP).
 * - When n8n MCP server is connected: runs true cloud YouTube Comment Auto-Reply & Gmail Auto-Send/Triage
 *   via ZoyaMcpClient (protected by ZoyaSafetyGate so unattended public posts/emails never misfire).
 * - When n8n is not connected: smoothly falls back to YouTube Data API v3 stats, AI drafts + Clipboard,
 *   YouTube Studio / Gmail Compose, and Smart Message Manager.
 */
final class ZoyaSocialAutoPilot {
    record InboxPing(String app, String sender, String text, String time) {}

    private static final int MAX_PINGS = 25;
    private static final List<InboxPing> RECENT_PINGS = Collections.synchronizedList(new ArrayList<>());
    private static final ExecutorService PILOT_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "zoya-social-pilot");
        t.setDaemon(true);
        return t;
    });

    private ZoyaSocialAutoPilot() {}

    /** Called by MessageListener whenever WhatsApp / Instagram / Gmail notification arrives. */
    static void recordIncomingNotification(String appName, String sender, String body) {
        if (appName == null || sender == null || body == null) return;
        String cleanSender = sender.trim();
        String cleanBody = body.replaceAll("\\s+", " ").trim();
        if (cleanSender.isEmpty() || cleanBody.isEmpty()) return;
        if (cleanBody.length() > 140) cleanBody = cleanBody.substring(0, 139) + "…";
        String ts = new SimpleDateFormat("HH:mm", Locale.US).format(new Date());
        synchronized (RECENT_PINGS) {
            if (!RECENT_PINGS.isEmpty()) {
                InboxPing top = RECENT_PINGS.get(0);
                if (top.app().equalsIgnoreCase(appName) && top.sender().equals(cleanSender) && top.text().equals(cleanBody)) {
                    return;
                }
            }
            RECENT_PINGS.add(0, new InboxPing(appName, cleanSender, cleanBody, ts));
            while (RECENT_PINGS.size() > MAX_PINGS) RECENT_PINGS.remove(RECENT_PINGS.size() - 1);
        }
    }

    static String summarizeRecentMessages(String appFilter) {
        String f = appFilter == null ? "" : appFilter.trim().toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder();
        int count = 0;
        synchronized (RECENT_PINGS) {
            for (InboxPing p : RECENT_PINGS) {
                if (!f.isEmpty() && !p.app().toLowerCase(Locale.ROOT).contains(f)) continue;
                count++;
                sb.append(count).append(". [").append(p.time()).append(" · ").append(p.app()).append("] ")
                  .append(p.sender()).append(": ").append(p.text()).append("\n");
                if (count >= 10) break;
            }
        }
        if (count == 0) {
            String target = f.isEmpty() ? "WhatsApp / Instagram / Gmail" : appFilter;
            return "Abhi " + target + " ke koi naye notifications capture nahi hue hain. Settings mein Notification Access ON rakhein.";
        }
        return "📥 Recent " + (f.isEmpty() ? "Social & Inbox" : appFilter) + " Messages (" + count + "):\n" + sb.toString().trim();
    }

    static String draftSmartReply(Context ctx, AbuzarVault vault, String platform, String sender, String incomingMsg, String toneGoal) {
        if (ctx == null || vault == null) return "Auto-Pilot unavailable.";
        String sys = "You are " + vault.activePersonaName() + ", writing a crisp, human, natural reply on " + platform
            + " on behalf of " + vault.activeSpeakerName() + ". Output ONLY the ready-to-send reply text (no quotes, no explanation).";
        String prompt = "Sender: " + (sender == null || sender.isBlank() ? "Viewer/Contact" : sender.trim())
            + "\nMessage/Comment: " + (incomingMsg == null ? "" : incomingMsg.trim())
            + "\nTone/Goal: " + (toneGoal == null || toneGoal.isBlank() ? "Friendly, helpful, short" : toneGoal.trim());
        AbuzarBrainApi api = new AbuzarBrainApi(ctx, vault);
        AbuzarBrainApi.Reply rep = api.generateWithSystem(sys, prompt, null, false, 240, 0.45, false);
        if (!rep.ok()) return "⚠️ Reply draft error: " + rep.text();
        String draft = rep.text().replaceAll("[*_#`]", "").trim();
        copyToClipboard(ctx, platform + " Reply", draft);
        return "✍️ " + platform + " AI Reply Ready (Clipboard par copy ho gaya):\n" + draft;
    }

    /** Executes YouTube Comment Auto-Reply via n8n MCP if configured (with SafetyGate confirmation). */
    static String triggerN8nYouTubeAutoReply(Context ctx, AbuzarVault vault, String customReplyHint, boolean bypassGate) {
        if (ctx == null) return "Context unavailable.";
        if (!ZoyaMcpClient.hasServer(ctx, ZoyaMcpClient.N8N_DEFAULT_SERVER)) {
            return "🔌 n8n MCP server abhi connect nahi hai. Tools Folder → MCP SERVERS → '⚡ 1-Tap n8n Preset' se apna n8n webhook URL add karein (Workflow JSON app ke andar ready hai).";
        }
        String hint = customReplyHint == null ? "" : customReplyHint.trim();
        if (!bypassGate && vault != null && vault.safetyGateEnabled()) {
            return ZoyaSafetyGate.arm(
                "n8n YouTube Comment Auto-Reply",
                () -> executeN8nYouTubeAutoReplyNow(ctx, vault, hint)
            );
        }
        return executeN8nYouTubeAutoReplyNow(ctx, vault, hint);
    }

    private static String executeN8nYouTubeAutoReplyNow(Context ctx, AbuzarVault vault, String customReplyHint) {
        try {
            JSONObject args = new JSONObject()
                .put("channel_id", vault == null ? "" : vault.youtubeChannelHandle())
                .put("limit", 5)
                .put("reply_text", customReplyHint);
            return ZoyaMcpClient.callTool(ctx, ZoyaMcpClient.N8N_DEFAULT_SERVER, "youtube_auto_reply_comments", args.toString());
        } catch (Exception e) {
            return "FAILED: n8n YouTube Auto-Reply error — " + e.getMessage();
        }
    }

    /** Executes Gmail Auto-Send via n8n MCP (protected by SafetyGate), or falls back to local Gmail Compose. */
    static String triggerN8nGmailAutoSend(Context ctx, AbuzarVault vault, String toEmail, String purpose, boolean bypassGate) {
        if (ctx == null || vault == null) return "Gmail Auto-Send unavailable.";
        if (toEmail == null || !toEmail.contains("@")) {
            return "Valid recipient email address batayein (e.g. client@gmail.com).";
        }
        String sys = "You are an Executive Email Secretary. Output plain text with line 1 as 'SUBJECT: ...' and the rest as the concise email body. No markdown.";
        String prompt = "Write a clean professional email to: " + toEmail.trim()
            + "\nPurpose: " + (purpose == null ? "Quick update" : purpose.trim());
        AbuzarBrainApi.Reply rep = new AbuzarBrainApi(ctx, vault).generateWithSystem(sys, prompt, null, false, 420, 0.35, false);
        if (!rep.ok()) return "⚠️ Email draft error: " + rep.text();

        String raw = rep.text().replaceAll("[*_#`]", "").trim();
        String subject = "Update from " + vault.bossName();
        String body = raw;
        if (raw.toUpperCase(Locale.ROOT).startsWith("SUBJECT:")) {
            int nl = raw.indexOf('\n');
            if (nl > 0) {
                subject = raw.substring(8, nl).trim();
                body = raw.substring(nl + 1).trim();
            }
        }
        final String fTo = toEmail.trim();
        final String fSub = subject;
        final String fBody = body;

        if (!ZoyaMcpClient.hasServer(ctx, ZoyaMcpClient.N8N_DEFAULT_SERVER)) {
            return openLocalGmailCompose(ctx, fTo, fSub, fBody)
                + "\n\n(💡 Unattended Gmail Auto-Send ke liye Tools → MCP SERVERS mein n8n preset connect karein.)";
        }
        if (!bypassGate && vault.safetyGateEnabled()) {
            return ZoyaSafetyGate.arm(
                "n8n Gmail Auto-Send to " + fTo + " (" + fSub + ")",
                () -> executeN8nGmailSendNow(ctx, fTo, fSub, fBody)
            );
        }
        return executeN8nGmailSendNow(ctx, fTo, fSub, fBody);
    }

    private static String executeN8nGmailSendNow(Context ctx, String to, String subject, String body) {
        try {
            JSONObject args = new JSONObject().put("to", to).put("subject", subject).put("body", body);
            return ZoyaMcpClient.callTool(ctx, ZoyaMcpClient.N8N_DEFAULT_SERVER, "gmail_auto_send", args.toString());
        } catch (Exception e) {
            return "FAILED: n8n Gmail Auto-Send error — " + e.getMessage();
        }
    }

    static String triggerN8nGmailTriage(Context ctx) {
        if (ctx == null) return "Context unavailable.";
        if (!ZoyaMcpClient.hasServer(ctx, ZoyaMcpClient.N8N_DEFAULT_SERVER)) {
            return ZoyaGmailVoiceBridge.readInboxSummary(ctx, true);
        }
        return ZoyaMcpClient.callTool(ctx, ZoyaMcpClient.N8N_DEFAULT_SERVER, "gmail_auto_triage_reply", "{\"max_count\":5}");
    }

    static String runYouTubeAction(Context ctx, AbuzarVault vault, String action, String topicOrComment) {
        String act = action == null ? "stats" : action.trim().toLowerCase(Locale.ROOT);
        if (act.contains("auto_reply") || act.contains("n8n")) {
            return triggerN8nYouTubeAutoReply(ctx, vault, topicOrComment, false);
        }
        if (act.contains("stat") || act.contains("sub") || act.contains("channel")) {
            return ZoyaProAgentEngine.fetchYouTubeChannelStats(ctx, vault, "");
        }
        if (act.contains("upload") || act.contains("open_studio")) {
            boolean opened = launchPackageSafe(ctx, "com.google.android.apps.youtube.creator")
                || launchPackageSafe(ctx, "com.google.android.youtube");
            return opened
                ? "🎬 YouTube Studio / YouTube khol diya hai! Upload (+) par tap karke video select karein — title aur tags main AI se ready kar sakti hoon."
                : "YouTube Studio install nahi mila. Play Store se YouTube Studio install karein.";
        }
        if (act.contains("title") || act.contains("seo") || act.contains("edit")) {
            String topic = (topicOrComment == null || topicOrComment.isBlank()) ? "Latest Video" : topicOrComment.trim();
            String sys = "You are an elite YouTube SEO Strategist. Output plain text (no markdown ** or ##) with:\n"
                + "1) 3 High-CTR Titles (under 65 chars)\n2) Crisp 3-line Description\n3) 10 viral comma-separated Tags";
            AbuzarBrainApi.Reply rep = new AbuzarBrainApi(ctx, vault).generateWithSystem(sys, "Video Topic: " + topic, null, false, 480, 0.55, false);
            if (!rep.ok()) return "⚠️ YouTube SEO error: " + rep.text();
            String seo = rep.text().replaceAll("[*_#`]", "").trim();
            copyToClipboard(ctx, "YouTube SEO Pack", seo);
            launchPackageSafe(ctx, "com.google.android.apps.youtube.creator");
            return "🎬 YouTube SEO Title/Description/Tags ready (Clipboard par copy + YT Studio open):\n\n" + seo;
        }
        if (act.contains("comment") || act.contains("reply")) {
            if (ZoyaMcpClient.hasServer(ctx, ZoyaMcpClient.N8N_DEFAULT_SERVER) && (topicOrComment == null || topicOrComment.isBlank())) {
                return triggerN8nYouTubeAutoReply(ctx, vault, "", false);
            }
            String res = draftSmartReply(ctx, vault, "YouTube Comment", "Subscriber", topicOrComment, "Warm, engaging creator reply that boosts engagement");
            launchPackageSafe(ctx, "com.google.android.apps.youtube.creator");
            return res;
        }
        return ZoyaProAgentEngine.fetchYouTubeChannelStats(ctx, vault, "");
    }

    static String composeSmartEmail(Context ctx, AbuzarVault vault, String toEmail, String purpose) {
        if (ctx == null || vault == null) return "Gmail composer unavailable.";
        String sys = "You are an Executive Email Secretary. Output plain text with line 1 as 'SUBJECT: ...' and the rest as the concise email body. No markdown.";
        String prompt = "Write a clean professional email to: " + (toEmail == null ? "" : toEmail.trim())
            + "\nPurpose: " + (purpose == null ? "Quick update" : purpose.trim());
        AbuzarBrainApi.Reply rep = new AbuzarBrainApi(ctx, vault).generateWithSystem(sys, prompt, null, false, 420, 0.35, false);
        if (!rep.ok()) return "⚠️ Email draft error: " + rep.text();

        String raw = rep.text().replaceAll("[*_#`]", "").trim();
        String subject = "Update from " + vault.bossName();
        String body = raw;
        if (raw.toUpperCase(Locale.ROOT).startsWith("SUBJECT:")) {
            int nl = raw.indexOf('\n');
            if (nl > 0) {
                subject = raw.substring(8, nl).trim();
                body = raw.substring(nl + 1).trim();
            }
        }
        return openLocalGmailCompose(ctx, toEmail == null ? "" : toEmail.trim(), subject, body);
    }

    private static String openLocalGmailCompose(Context ctx, String toEmail, String subject, String body) {
        copyToClipboard(ctx, "Gmail Draft", subject + "\n\n" + body);
        try {
            Intent mail = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(toEmail)));
            mail.putExtra(Intent.EXTRA_SUBJECT, subject);
            mail.putExtra(Intent.EXTRA_TEXT, body);
            mail.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(mail);
            return "📧 Smart Email ready! Gmail compose khul gaya hai (Subject + Body pre-filled & copied):\nSubject: " + subject;
        } catch (Exception e) {
            return "📧 Email Draft Clipboard par copy ho gaya:\nSubject: " + subject + "\n\n" + body;
        }
    }

    static String handleToolCommand(Context ctx, AbuzarVault vault, String platform, String action, String target, String content) {
        String p = platform == null ? "" : platform.trim().toLowerCase(Locale.ROOT);
        String a = action == null ? "" : action.trim().toLowerCase(Locale.ROOT);
        if (p.contains("youtube") || p.equals("yt")) {
            return runYouTubeAction(ctx, vault, a.isEmpty() ? "stats" : a, content);
        }
        if (p.contains("instagram") || p.equals("ig")) {
            if (a.contains("reply") || a.contains("draft")) {
                String out = draftSmartReply(ctx, vault, "Instagram", target, content, "Natural friendly reply");
                launchPackageSafe(ctx, "com.instagram.android");
                return out;
            }
            return summarizeRecentMessages("Instagram");
        }
        if (p.contains("whatsapp") || p.equals("wa")) {
            if (a.contains("reply") || a.contains("draft")) {
                return draftSmartReply(ctx, vault, "WhatsApp", target, content, "Quick natural Hinglish reply");
            }
            return summarizeRecentMessages("WhatsApp");
        }
        if (p.contains("gmail") || p.contains("mail")) {
            if (a.contains("auto_send") || a.contains("n8n_send")) {
                return triggerN8nGmailAutoSend(ctx, vault, target, content, false);
            }
            if (a.contains("triage")) {
                return triggerN8nGmailTriage(ctx);
            }
            if (a.contains("compose") || a.contains("send") || a.contains("write")) {
                return composeSmartEmail(ctx, vault, target, content);
            }
            return ZoyaGmailVoiceBridge.readInboxSummary(ctx, a.contains("unread"));
        }
        return summarizeRecentMessages("");
    }

    static void openAutoPilotDialog(Activity act, AbuzarVault vault) {
        if (act == null || act.isFinishing()) return;
        boolean n8nReady = ZoyaMcpClient.hasServer(act, ZoyaMcpClient.N8N_DEFAULT_SERVER);
        String[] opts = {
            "📺 YouTube: Live Channel Stats (Subscribers & Videos)",
            "🤖 YouTube: Auto-Reply Comments via n8n MCP " + (n8nReady ? "(🟢 Ready)" : "(Setup)"),
            "🎬 YouTube Studio: AI SEO Title / Tags + Open Studio",
            "💬 YouTube: Draft Single Comment Reply",
            "📸 Instagram: Recent Alerts + AI DM/Comment Draft",
            "💚 WhatsApp: Recent Incoming Messages Summary",
            "📧 Gmail: AI Compose / n8n Auto-Send " + (n8nReady ? "(🟢 MCP)" : "(Local)"),
            "⚡ Open Smart Message Manager (WhatsApp Direct Reply)",
            "🔌 Setup n8n MCP Preset & Export Workflow JSON"
        };
        new AlertDialog.Builder(act)
            .setTitle("📱 Social & Inbox Auto-Pilot")
            .setItems(opts, (d, which) -> {
                if (which == 0) {
                    Toast.makeText(act, "Fetching live YouTube channel stats…", Toast.LENGTH_SHORT).show();
                    PILOT_EXEC.execute(() -> showResult(act, "📺 YouTube Stats", runYouTubeAction(act, vault, "stats", "")));
                } else if (which == 1) {
                    if (!n8nReady) {
                        ZoyaMcpClient.openN8nPresetDialog(act);
                    } else {
                        promptSingle(act, "🤖 n8n YouTube Auto-Reply", "Optional custom reply text (khali chhodein for default)…", hint ->
                            PILOT_EXEC.execute(() -> showResult(act, "🤖 n8n YouTube Auto-Reply", triggerN8nYouTubeAutoReply(act, vault, hint, true))));
                    }
                } else if (which == 2) {
                    promptSingle(act, "🎬 Video Topic for SEO Title & Tags", "Video ka topic likhein…", topic -> {
                        Toast.makeText(act, "Generating viral YouTube SEO pack…", Toast.LENGTH_SHORT).show();
                        PILOT_EXEC.execute(() -> showResult(act, "🎬 YouTube SEO Pack", runYouTubeAction(act, vault, "title_seo", topic)));
                    });
                } else if (which == 3) {
                    promptSingle(act, "💬 YouTube Comment Paste Karein", "Viewer ka comment likhein…", cmt ->
                        PILOT_EXEC.execute(() -> showResult(act, "💬 YouTube Reply Draft", runYouTubeAction(act, vault, "reply_comment", cmt))));
                } else if (which == 4) {
                    String recent = summarizeRecentMessages("Instagram");
                    new AlertDialog.Builder(act)
                        .setTitle("📸 Instagram Auto-Pilot")
                        .setMessage(recent)
                        .setPositiveButton("Draft AI Reply", (d2, w2) ->
                            promptSingle(act, "📸 Instagram DM/Comment", "Incoming message likhein…", msg ->
                                PILOT_EXEC.execute(() -> showResult(act, "📸 Instagram Reply", handleToolCommand(act, vault, "instagram", "reply", "User", msg)))))
                        .setNeutralButton("Open Instagram", (d2, w2) -> launchPackageSafe(act, "com.instagram.android"))
                        .setNegativeButton("Close", null)
                        .show();
                } else if (which == 5) {
                    showResult(act, "💚 WhatsApp Recent Messages", summarizeRecentMessages("WhatsApp"));
                } else if (which == 6) {
                    LinearLayout box = new LinearLayout(act);
                    box.setOrientation(LinearLayout.VERTICAL);
                    int pad = Math.round(14 * act.getResources().getDisplayMetrics().density);
                    box.setPadding(pad, pad, pad, pad);
                    EditText toEt = new EditText(act);
                    toEt.setHint("Recipient email (e.g. client@gmail.com)");
                    EditText bodyEt = new EditText(act);
                    bodyEt.setHint("Email ka maksad / topic likhein…");
                    bodyEt.setMinLines(3);
                    box.addView(toEt);
                    box.addView(bodyEt);
                    new AlertDialog.Builder(act)
                        .setTitle("📧 AI Smart Gmail Composer / Auto-Send")
                        .setView(box)
                        .setPositiveButton(n8nReady ? "⚡ Auto-Send (n8n)" : "Draft & Open Gmail", (d2, w2) -> {
                            String to = toEt.getText().toString().trim();
                            String purp = bodyEt.getText().toString().trim();
                            if (!purp.isEmpty()) {
                                PILOT_EXEC.execute(() -> {
                                    String r = n8nReady
                                        ? triggerN8nGmailAutoSend(act, vault, to, purp, true)
                                        : composeSmartEmail(act, vault, to, purp);
                                    showResult(act, "📧 Gmail Auto-Pilot", r);
                                });
                            }
                        })
                        .setNeutralButton("Open Gmail AI", (d2, w2) -> act.startActivity(new Intent(act, GmailActivity.class)))
                        .setNegativeButton("Cancel", null)
                        .show();
                } else if (which == 7) {
                    act.startActivity(new Intent(act, MessageActivity.class));
                } else {
                    ZoyaMcpClient.openN8nPresetDialog(act);
                }
            })
            .setNegativeButton("Close", null)
            .show();
    }

    private static void showResult(Activity act, String title, String msg) {
        AbuzarBus.log("ai", msg);
        act.runOnUiThread(() -> {
            if (!act.isFinishing()) {
                new AlertDialog.Builder(act)
                    .setTitle(title)
                    .setMessage(msg)
                    .setPositiveButton("OK", null)
                    .show();
            }
        });
    }

    private static void promptSingle(Activity act, String title, String hint, java.util.function.Consumer<String> onOk) {
        EditText et = new EditText(act);
        et.setHint(hint);
        et.setMinLines(2);
        new AlertDialog.Builder(act)
            .setTitle(title)
            .setView(et)
            .setPositiveButton("Run", (d, w) -> {
                String v = et.getText().toString().trim();
                onOk.accept(v);
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private static boolean launchPackageSafe(Context ctx, String pkgName) {
        try {
            Intent i = ctx.getPackageManager().getLaunchIntentForPackage(pkgName);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void copyToClipboard(Context ctx, String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(label, text));
        } catch (Throwable ignored) {}
    }
}
