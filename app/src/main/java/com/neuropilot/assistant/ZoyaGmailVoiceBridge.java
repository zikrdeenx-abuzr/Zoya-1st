package com.neuropilot.assistant;

import android.content.Context;
import android.content.Intent;
import java.util.ArrayList;
import java.util.List;

final class ZoyaGmailVoiceBridge {
    private static volatile String sessionToken = "";
    private static volatile boolean sessionCanDraft = false;
    private static volatile String sessionEmail = "";
    private static volatile List<GmailApi.Mail> cachedInbox = new ArrayList<>();

    private ZoyaGmailVoiceBridge() {}

    static void setSession(String token, boolean canDraft, String email) {
        sessionToken = token == null ? "" : token.trim();
        sessionCanDraft = canDraft;
        sessionEmail = email == null ? "" : email.trim();
    }

    static void clearSession() {
        sessionToken = "";
        sessionCanDraft = false;
        sessionEmail = "";
        cachedInbox = new ArrayList<>();
    }

    static boolean isConnected() {
        return sessionToken != null && !sessionToken.isBlank();
    }

    static String connectedEmail() {
        return sessionEmail;
    }

    static String readInboxSummary(Context ctx, boolean unreadOnly) {
        if (!isConnected()) {
            try {
                Intent i = new Intent(ctx, GmailActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
            } catch (Exception ignored) {}
            return "Gmail abhi connected nahi hai. Maine Gmail Manager screen khol di hai — wahan 'Connect' dabayein, phir main voice se saare emails padh aur draft kar sakti hoon.";
        }
        if (!AbuzarNet.isOnline(ctx)) {
            return "Internet OFF hai, Gmail inbox load nahi ho paaya.";
        }
        try {
            GmailApi api = new GmailApi(sessionToken);
            List<GmailApi.Mail> mails = api.inbox(false, unreadOnly);
            cachedInbox = new ArrayList<>(mails);
            if (mails.isEmpty()) {
                return unreadOnly
                    ? ("Gmail (" + sessionEmail + ") mein koi unread email nahi hai.")
                    : ("Gmail (" + sessionEmail + ") inbox abhi khaali hai.");
            }
            int limit = Math.min(5, mails.size());
            StringBuilder sb = new StringBuilder();
            sb.append("Gmail (").append(sessionEmail.isEmpty() ? "Connected" : sessionEmail).append(") latest ").append(limit).append(" emails: ");
            for (int i = 0; i < limit; i++) {
                GmailApi.Mail m = mails.get(i);
                if (i > 0) sb.append(" | ");
                String from = m.from() == null ? "Unknown" : m.from().replaceAll("<[^>]+>", "").trim();
                String sub = m.subject() == null ? "(No subject)" : m.subject().trim();
                String snip = m.snippet() == null ? "" : m.snippet().trim();
                if (snip.length() > 75) snip = snip.substring(0, 75) + "…";
                sb.append(i + 1).append(") From ").append(from).append(": ").append(sub);
                if (!snip.isEmpty()) sb.append(" — ").append(snip);
            }
            String out = sb.toString();
            AbuzarBus.log("sys", "📧 " + out);
            return out;
        } catch (Exception e) {
            return "Gmail session expire ho gaya ya error aaya (" + e.getMessage() + "). Tools Folder -> GMAIL AI se dobara Connect karein.";
        }
    }

    static String createVoiceDraftReply(Context ctx, int emailNumber1Based, String replyBody) {
        if (!isConnected()) {
            return "Pehle Tools Folder -> GMAIL AI mein 'Connect · read + draft permission' ON karein.";
        }
        if (!sessionCanDraft) {
            return "Gmail abhi read-only mode mein connected hai. Reply draft banane ke liye GMAIL AI mein 'Connect · read + draft permission' chunein.";
        }
        if (replyBody == null || replyBody.isBlank()) {
            return "Reply ka text khaali hai. Batayein email mein kya likhna hai.";
        }
        List<GmailApi.Mail> list = cachedInbox;
        if (list == null || list.isEmpty()) {
            readInboxSummary(ctx, false);
            list = cachedInbox;
        }
        int idx = Math.max(0, emailNumber1Based - 1);
        if (list == null || idx >= list.size()) {
            return "Email number " + emailNumber1Based + " inbox mein nahi mila. Pehle emails padhwa lein.";
        }
        try {
            GmailApi.Mail m = list.get(idx);
            GmailApi api = new GmailApi(sessionToken);
            api.draft(m, replyBody.trim());
            String ok = "Email #" + (idx + 1) + " (" + m.subject() + ") ke liye Gmail Draft save kar diya hai! Aap Gmail Drafts mein review karke send kar sakte hain.";
            AbuzarBus.log("sys", "✉️ " + ok);
            return ok;
        } catch (Exception e) {
            return "Draft create nahi ho paaya: " + e.getMessage();
        }
    }
}
