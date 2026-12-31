package com.neuropilot.assistant;

import android.content.Context;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ZoyaSmartMemory {
    private static final Pattern TIMED_REM_P = Pattern.compile(
        "(?:remind\\s+me|yaad\\s+dilana|reminder).*?(\\d{1,6})\\s*(seconds?|secs?|minutes?|mins?|hours?|ghante)\\s*(?:me|mein|baad|to|ki|for)?\\s*(.*)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern HINGLISH_NOTE_P = Pattern.compile(
        "^(?:yaad\\s+rakhna|yaad\\s+rakh|note\\s+karo|save\\s+karo)(?:\\s+ki)?[\\s:,.-]*(.+)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern AUTO_FACT_P = Pattern.compile(
        "(?:mera\\s+exam|project\\s+deadline|kal\\s+mujhe|interview\\s+hai|meeting\\s+hai|submission\\s+hai)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private final AbuzarVault vault;
    private final Consumer<String> speaker;
    private final BiConsumer<Integer, String> timerScheduler;
    private Context appCtx;

    ZoyaSmartMemory(AbuzarVault vault, Consumer<String> speaker, BiConsumer<Integer, String> timerScheduler) {
        this.vault = vault;
        this.speaker = speaker;
        this.timerScheduler = timerScheduler;
    }

    void setContext(Context ctx) {
        this.appCtx = ctx == null ? null : ctx.getApplicationContext();
    }

    boolean handle(String raw) {
        if (raw == null) return false;
        String t = raw.trim();
        String lower = t.toLowerCase(Locale.ROOT);

        Matcher tm = TIMED_REM_P.matcher(t);
        if (tm.find()) {
            AbuzarBus.log("me", t);
            int n = ZoyaSafeUtil.parseIntClamped(tm.group(1), 5, 1, 86400);
            String u = tm.group(2).toLowerCase(Locale.ROOT);
            String task = tm.group(3) == null ? "" : tm.group(3).trim();
            long rawSec = u.startsWith("sec") ? (long) n : (u.startsWith("hour") || u.startsWith("ghant")) ? (long) n * 3600L : (long) n * 60L;
            int sec = (int) Math.max(5L, Math.min(86400L, rawSec));
            String label = task.isEmpty() ? (n + " " + u + " reminder") : task;
            vault.addNote("Reminder: " + label);
            if (appCtx != null) {
                ZoyaInfiniteMemoryDb.get(appCtx).saveMemory("Reminder", label + " (" + n + " " + u + ")", 4, !vault.isPublicUserMode());
            }
            timerScheduler.accept(sec, label);
            String ans = "Theek hai " + vault.activeSpeakerName() + ", main " + n + " " + u + " baad yaad dila dungi: " + label + ".";
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }

        Matcher hn = HINGLISH_NOTE_P.matcher(t);
        if (hn.find()) {
            AbuzarBus.log("me", t);
            String note = hn.group(1).trim();
            if (!note.isEmpty()) {
                vault.addNote(note);
                if (appCtx != null) {
                    ZoyaInfiniteMemoryDb.get(appCtx).saveMemory("Personal", note, 4, !vault.isPublicUserMode());
                }
                String ans = "Done " + vault.activeSpeakerName() + ", maine permanent memory mein save kar liya hai: " + note;
                AbuzarBus.log("ai", ans);
                speaker.accept(ans);
                return true;
            }
        }

        if (lower.contains("kya yaad hai") || lower.contains("show reminders") || lower.contains("my notes") || lower.contains("saved memory")) {
            AbuzarBus.log("me", t);
            if (appCtx != null) {
                String rich = ZoyaHumanMindMemory.recallLikeHuman(appCtx, vault, t);
                speaker.accept(rich.length() > 300 ? rich.substring(0, 300) : rich);
                return true;
            }
            List<String> notes = vault.notes();
            String ans;
            if (notes.isEmpty()) {
                ans = vault.activeSpeakerName() + ", abhi koi saved reminder ya note nahi hai.";
            } else {
                int start = Math.max(0, notes.size() - 5);
                StringBuilder sb = new StringBuilder("Aapke latest saved notes hain: ");
                for (int i = start; i < notes.size(); i++) {
                    sb.append(i - start + 1).append(". ").append(notes.get(i)).append(". ");
                }
                ans = sb.toString();
            }
            AbuzarBus.log("ai", ans);
            speaker.accept(ans);
            return true;
        }
        return false;
    }

    void passiveScan(String text) {
        if (text == null) return;
        String clean = text.trim();
        if (clean.length() < 12 || clean.length() > 180) return;
        if (AUTO_FACT_P.matcher(clean).find()) {
            List<String> existing = vault.notes();
            for (String n : existing) {
                if (n.equalsIgnoreCase(clean)) return;
            }
            vault.addNote("Auto-Note: " + clean);
            if (appCtx != null) {
                ZoyaInfiniteMemoryDb.get(appCtx).saveMemory("Plan", clean, 3, !vault.isPublicUserMode());
            }
            AbuzarBus.log("sys", "Smart Memory auto-saved: " + clean);
        }
    }
}
