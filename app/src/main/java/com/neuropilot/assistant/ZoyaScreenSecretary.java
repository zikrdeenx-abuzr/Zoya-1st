package com.neuropilot.assistant;

import android.content.Context;
import android.content.Intent;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

final class ZoyaScreenSecretary {
    private final Context ctx;
    private final AbuzarVault vault;
    private final Consumer<String> speaker;

    ZoyaScreenSecretary(Context ctx, AbuzarVault vault, Consumer<String> speaker) {
        this.ctx = ctx.getApplicationContext();
        this.vault = vault;
        this.speaker = speaker;
    }

    private void reply(String text) {
        AbuzarBus.log("ai", text);
        speaker.accept(text);
    }

    void readUnreadMessages() {
        MessageListener ml = MessageListener.current();
        if (ml == null) {
            reply(vault.activeSpeakerName() + ", Message Access ON nahi hai. Main Message Secretary screen khol rahi hoon taaki aap permission enable kar sakein.");
            try {
                ctx.startActivity(new Intent(ctx, MessageActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {}
            return;
        }
        List<MessageListener.Item> list = ml.items();
        if (list == null || list.isEmpty()) {
            reply(vault.activeSpeakerName() + ", abhi koi naya unread message nahi hai.");
            return;
        }
        int count = Math.min(3, list.size());
        StringBuilder sb = new StringBuilder(vault.activeSpeakerName() + ", " + list.size() + " unread messages hain. ");
        for (int i = 0; i < count; i++) {
            MessageListener.Item it = list.get(i);
            String snippet = it.text().length() > 90 ? it.text().substring(0, 90) : it.text();
            sb.append(it.sender()).append(" ne kaha: ").append(snippet).append(". ");
        }
        sb.append("Reply bhejne ke liye Message Secretary screen par tap karein.");
        reply(sb.toString());
    }

    void openScreenAssistant() {
        try {
            ctx.startActivity(new Intent(ctx, VisionActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            reply("Screen Vision Assistant khol diya hai, " + vault.activeSpeakerName() + ". Ab aap screen capture ya analyze kar sakte hain.");
        } catch (Exception e) {
            reply("Screen Assistant open nahi ho paaya.");
        }
    }

    boolean handle(String raw) {
        if (raw == null) return false;
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("unread message") || lower.contains("read message") || lower.contains("kiska message") || lower.contains("messages padho") || lower.contains("inbox padho")) {
            AbuzarBus.log("me", raw);
            readUnreadMessages();
            return true;
        }
        if (lower.contains("reply message") || lower.contains("secretary mode") || lower.contains("auto reply")) {
            AbuzarBus.log("me", raw);
            try {
                ctx.startActivity(new Intent(ctx, MessageActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                reply("Smart Secretary aur Auto-Reply panel khol diya hai, " + vault.activeSpeakerName() + ".");
            } catch (Exception ignored) {}
            return true;
        }
        if (lower.contains("screen padho") || lower.contains("read screen") || lower.contains("screen explain") || lower.contains("screen vision")) {
            AbuzarBus.log("me", raw);
            openScreenAssistant();
            return true;
        }
        return false;
    }
}
