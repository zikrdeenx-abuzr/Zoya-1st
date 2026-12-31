package com.neuropilot.assistant;

import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.PowerManager;
import androidx.core.content.FileProvider;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Dual-Channel Silent Intruder Alert Dispatcher (Telegram Bot + WhatsApp).
 * 1. Telegram Bot API (/sendPhoto): Sends Front + Back camera photos silently in background
 *    even when phone is completely locked / in Sleep Mode.
 * 2. WhatsApp Cloud API (Graph v20.0): Uploads & sends Front + Back photos silently even when locked.
 * 3. Normal WhatsApp App Auto-Send + Unlock Queue: Sends both Front + Back photos immediately
 *    when unlocked, or queues them safely and auto-dispatches the moment phone unlocks!
 */
final class ZoyaIntruderAlertDispatcher {
    private static final MediaType JPEG_MT = MediaType.parse("image/jpeg");
    private static final MediaType JSON_MT = MediaType.parse("application/json; charset=utf-8");
    private static final Object QUEUE_LOCK = new Object();

    record DispatchSummary(String tgStatus, String waStatus, String detailMessage) {}

    private ZoyaIntruderAlertDispatcher() {}

    static DispatchSummary dispatchIncident(Context ctx, AbuzarVault vault, ZoyaIntruderVault.Incident inc) {
        if (ctx == null || vault == null || inc == null) {
            return new DispatchSummary("", "", "Alert dispatcher missing context.");
        }
        String loc = vault.lastLocationCache();
        String baseCaption = "🚨 ZOYA INTRUDER ALERT\n"
            + "⏰ " + inc.timeLabel() + "\n"
            + "👤 " + inc.faceStatus() + " (Owner Match: " + inc.faceMatchPct() + "%)\n"
            + "📌 " + inc.triggerReason()
            + (loc == null || loc.isBlank() ? "" : ("\n📍 " + loc));

        String tgRes = "";
        String waRes = "";
        StringBuilder msg = new StringBuilder();

        // 1. TELEGRAM BOT AUTO-SEND (Works 100% even in Sleep Mode / Locked!)
        if (vault.autoSendTelegramEnabled() && !vault.tgBotToken().isBlank() && !vault.tgChatId().isBlank()) {
            tgRes = sendToTelegram(ctx, vault, inc, baseCaption);
            msg.append("Telegram: ").append(tgRes).append(" | ");
        }

        // 2. WHATSAPP AUTO-SEND (Cloud API when locked/configured, OR Normal WhatsApp + Unlock Queue!)
        if (vault.autoSendWhatsAppEnabled()) {
            boolean hasCloud = !vault.waCloudPhoneId().isBlank()
                && !vault.waCloudToken().isBlank()
                && !vault.waCloudTargetNumber().isBlank();
            boolean hasContact = !vault.waAlertContact().isBlank();
            if (hasCloud) {
                waRes = sendViaWhatsAppCloud(ctx, vault, inc, baseCaption);
                msg.append("WhatsApp Cloud: ").append(waRes);
            } else if (hasContact) {
                waRes = sendOrQueueNormalWhatsApp(ctx, vault, inc, baseCaption);
                msg.append("WhatsApp: ").append(waRes);
            }
        }

        if (!tgRes.isEmpty() || !waRes.isEmpty()) {
            ZoyaIntruderVault.updateDeliveryStatus(ctx, inc.id(), tgRes.isEmpty() ? null : tgRes, waRes.isEmpty() ? null : waRes);
            AbuzarBus.log("sys", "📡 Intruder Auto-Send -> " + msg.toString().trim());
        }
        return new DispatchSummary(tgRes, waRes, msg.toString().trim());
    }

    static String sendToTelegram(Context ctx, AbuzarVault vault, ZoyaIntruderVault.Incident inc, String caption) {
        String token = vault.tgBotToken().trim();
        String chatId = vault.tgChatId().trim();
        if (token.isEmpty() || chatId.isEmpty()) return "TG Not Set";
        if (!AbuzarNet.isOnline(ctx)) return "TG Offline";

        int sent = 0;
        String lastErr = "";
        File front = inc.frontPath().isEmpty() ? null : new File(inc.frontPath());
        File back = inc.backPath().isEmpty() ? null : new File(inc.backPath());

        if (front != null && front.isFile() && front.length() > 500L) {
            String err = postTelegramPhoto(token, chatId, front, "🤳 FRONT CAMERA\n" + caption);
            if (err == null) sent++; else lastErr = err;
        }
        if (back != null && back.isFile() && back.length() > 500L) {
            String err = postTelegramPhoto(token, chatId, back, "📷 BACK CAMERA\n" + caption);
            if (err == null) sent++; else lastErr = err;
        }
        if (sent == 0) {
            String err = postTelegramText(token, chatId, caption);
            if (err == null) return "TG Text ✓";
            return "TG Err: " + (lastErr.isEmpty() ? err : lastErr);
        }
        return sent == 2 ? "TG Front+Back ✓" : "TG Photo ✓";
    }

    static String sendTelegramTestMessage(Context ctx, AbuzarVault vault) {
        String token = vault.tgBotToken().trim();
        String chatId = vault.tgChatId().trim();
        if (token.isEmpty() || chatId.isEmpty()) {
            return "⚠️ Pehle Telegram Bot Token aur Chat ID dono enter karke Save karein.";
        }
        if (!AbuzarNet.isOnline(ctx)) return "📴 Internet OFF hai — Telegram test ke liye Wi-Fi/5G ON karein.";
        String testText = "✅ NeuroPilot Zoya Intruder Shield Connected!\nAb agar aapke alawa koi phone chhuyega toh Front + Back camera photos yahan Telegram par silently aa jayengi (Sleep Mode mein bhi).";
        String err = postTelegramText(token, chatId, testText);
        return err == null
            ? "✅ Telegram Test Message bhej diya gaya hai! Apna Telegram check karein."
            : ("❌ Telegram Error: " + err + " (Bot Token, Chat ID aur Bot ko /start kiya hai ya nahi check karein).");
    }

    private static String postTelegramPhoto(String token, String chatId, File photoFile, String caption) {
        try {
            String url = "https://api.telegram.org/bot" + token + "/sendPhoto";
            MultipartBody body = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("chat_id", chatId)
                .addFormDataPart("caption", caption.length() > 950 ? caption.substring(0, 950) : caption)
                .addFormDataPart("photo", photoFile.getName(), RequestBody.create(photoFile, JPEG_MT))
                .build();
            Request req = new Request.Builder().url(url).post(body).build();
            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                if (resp.isSuccessful()) return null;
                String errBody = resp.body() == null ? "" : resp.body().string();
                return "HTTP " + resp.code() + (errBody.isEmpty() ? "" : (" " + errBody.substring(0, Math.min(80, errBody.length()))));
            }
        } catch (Throwable e) {
            return e.getMessage() == null ? "Network error" : e.getMessage();
        }
    }

    private static String postTelegramText(String token, String chatId, String text) {
        try {
            String url = "https://api.telegram.org/bot" + token + "/sendMessage";
            JSONObject payload = new JSONObject().put("chat_id", chatId).put("text", text);
            Request req = new Request.Builder()
                .url(url)
                .post(RequestBody.create(payload.toString(), JSON_MT))
                .build();
            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                if (resp.isSuccessful()) return null;
                return "HTTP " + resp.code();
            }
        } catch (Throwable e) {
            return e.getMessage() == null ? "Network error" : e.getMessage();
        }
    }

    // =========================================================================
    // WHATSAPP CLOUD API (100% WORKS EVEN WHEN PHONE IS LOCKED / SLEEP MODE)
    // =========================================================================
    static String sendViaWhatsAppCloud(Context ctx, AbuzarVault vault, ZoyaIntruderVault.Incident inc, String caption) {
        String phoneId = vault.waCloudPhoneId().trim();
        String token = vault.waCloudToken().trim();
        String targetNum = vault.waCloudTargetNumber().trim();
        if (phoneId.isEmpty() || token.isEmpty() || targetNum.isEmpty()) return "WA Cloud Not Set";
        if (!AbuzarNet.isOnline(ctx)) return "WA Offline";

        int sent = 0;
        String lastErr = "";
        File front = inc.frontPath().isEmpty() ? null : new File(inc.frontPath());
        File back = inc.backPath().isEmpty() ? null : new File(inc.backPath());

        if (front != null && front.isFile() && front.length() > 500L) {
            String err = uploadAndSendWaCloudPhoto(phoneId, token, targetNum, front, "🤳 FRONT CAM\n" + caption);
            if (err == null) sent++; else lastErr = err;
        }
        if (back != null && back.isFile() && back.length() > 500L) {
            String err = uploadAndSendWaCloudPhoto(phoneId, token, targetNum, back, "📷 BACK CAM\n" + caption);
            if (err == null) sent++; else lastErr = err;
        }
        if (sent == 0) return "WA Cloud Err: " + lastErr;
        return sent == 2 ? "WA Cloud Front+Back ✓" : "WA Cloud ✓";
    }

    private static String uploadAndSendWaCloudPhoto(String phoneId, String token, String toNumber, File photo, String caption) {
        try {
            // 1. Upload JPEG to Graph Media API
            String upUrl = "https://graph.facebook.com/v20.0/" + phoneId + "/media";
            MultipartBody upBody = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("messaging_product", "whatsapp")
                .addFormDataPart("type", "image/jpeg")
                .addFormDataPart("file", photo.getName(), RequestBody.create(photo, JPEG_MT))
                .build();
            Request upReq = new Request.Builder()
                .url(upUrl)
                .header("Authorization", "Bearer " + token)
                .post(upBody)
                .build();
            String mediaId;
            try (Response upResp = AbuzarNet.client().newCall(upReq).execute()) {
                String raw = upResp.body() == null ? "" : upResp.body().string();
                if (!upResp.isSuccessful()) return "Upload HTTP " + upResp.code();
                mediaId = new JSONObject(raw).optString("id", "");
                if (mediaId.isEmpty()) return "No media_id";
            }

            // 2. Send Image Message using media_id
            String msgUrl = "https://graph.facebook.com/v20.0/" + phoneId + "/messages";
            JSONObject msgJson = new JSONObject()
                .put("messaging_product", "whatsapp")
                .put("to", toNumber)
                .put("type", "image")
                .put("image", new JSONObject()
                    .put("id", mediaId)
                    .put("caption", caption.length() > 950 ? caption.substring(0, 950) : caption));
            Request msgReq = new Request.Builder()
                .url(msgUrl)
                .header("Authorization", "Bearer " + token)
                .post(RequestBody.create(msgJson.toString(), JSON_MT))
                .build();
            try (Response msgResp = AbuzarNet.client().newCall(msgReq).execute()) {
                if (msgResp.isSuccessful()) return null;
                return "Send HTTP " + msgResp.code();
            }
        } catch (Throwable e) {
            return e.getMessage() == null ? "Cloud error" : e.getMessage();
        }
    }

    // =========================================================================
    // NORMAL WHATSAPP APP AUTO-SEND + LOCKED-PHONE AUTO-QUEUE ON UNLOCK
    // =========================================================================
    static String sendOrQueueNormalWhatsApp(Context ctx, AbuzarVault vault, ZoyaIntruderVault.Incident inc, String caption) {
        String contact = vault.waAlertContact().trim();
        if (contact.isEmpty()) return "WA Contact Not Set";
        if (isDeviceLockedOrAsleep(ctx)) {
            enqueuePendingWhatsApp(vault, inc.id(), caption);
            return "WA Queued (On Unlock)";
        }
        return dispatchNormalWhatsAppNow(ctx, contact, inc, caption);
    }

    static String dispatchNormalWhatsAppNow(Context ctx, String contact, ZoyaIntruderVault.Incident inc, String caption) {
        String waPkg = resolveInstalledWhatsApp(ctx);
        if (waPkg == null) return "WhatsApp Not Installed";

        ArrayList<Uri> uris = new ArrayList<>();
        addFileProviderUriIfValid(ctx, inc.frontPath(), uris);
        addFileProviderUriIfValid(ctx, inc.backPath(), uris);
        if (uris.isEmpty()) return "No Photo File";

        try {
            Intent send;
            if (uris.size() > 1) {
                send = new Intent(Intent.ACTION_SEND_MULTIPLE);
                send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            } else {
                send = new Intent(Intent.ACTION_SEND);
                send.putExtra(Intent.EXTRA_STREAM, uris.get(0));
            }
            send.setType("image/jpeg");
            send.putExtra(Intent.EXTRA_TEXT, caption);
            send.setPackage(waPkg);
            ClipData clip = ClipData.newRawUri("IntruderPhoto", uris.get(0));
            for (int i = 1; i < uris.size(); i++) {
                clip.addItem(new ClipData.Item(uris.get(i)));
            }
            send.setClipData(clip);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);

            if (contact != null && !contact.isBlank() && ZoyaAccessibilityService.isConnected()) {
                ZoyaAccessibilityService.armWhatsAppFileForward(contact.trim(), caption, 16_000L);
            }
            ctx.startActivity(send);
            return (contact != null && !contact.isBlank() && ZoyaAccessibilityService.isConnected())
                ? ("WA Auto-Sent (" + uris.size() + " pic) ✓")
                : ("WA Ready (" + uris.size() + " pic)");
        } catch (Throwable e) {
            return "WA Err: " + e.getMessage();
        }
    }

    static int pendingQueueCount(AbuzarVault vault) {
        if (vault == null) return 0;
        synchronized (QUEUE_LOCK) {
            try {
                return new JSONArray(vault.pendingWaIntruderQueue()).length();
            } catch (Throwable ignored) {
                return 0;
            }
        }
    }

    private static void enqueuePendingWhatsApp(AbuzarVault vault, String incidentId, String caption) {
        synchronized (QUEUE_LOCK) {
            try {
                JSONArray arr = new JSONArray(vault.pendingWaIntruderQueue());
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null && incidentId.equals(o.optString("id"))) return;
                }
                arr.put(new JSONObject().put("id", incidentId).put("caption", caption));
                while (arr.length() > 5) arr.remove(0);
                vault.setPendingWaIntruderQueue(arr.toString());
            } catch (Throwable ignored) {}
        }
    }

    static void flushPendingWhatsAppOnUnlock(Context ctx, AbuzarVault vault) {
        if (ctx == null || vault == null || isDeviceLockedOrAsleep(ctx)) return;
        String contact = vault.waAlertContact().trim();
        if (contact.isEmpty() || !vault.autoSendWhatsAppEnabled()) return;

        JSONObject job = null;
        synchronized (QUEUE_LOCK) {
            try {
                JSONArray arr = new JSONArray(vault.pendingWaIntruderQueue());
                if (arr.length() == 0) return;
                // Send latest queued incident immediately on unlock
                job = arr.optJSONObject(arr.length() - 1);
                vault.setPendingWaIntruderQueue("[]");
            } catch (Throwable ignored) {}
        }
        if (job == null) return;
        String incId = job.optString("id", "");
        String cap = job.optString("caption", "🚨 Zoya Intruder Alert");
        ZoyaIntruderVault.Incident inc = ZoyaIntruderVault.findById(ctx, incId);
        if (inc == null) return;

        String res = dispatchNormalWhatsAppNow(ctx, contact, inc, cap);
        ZoyaIntruderVault.updateDeliveryStatus(ctx, incId, null, res);
        AbuzarBus.log("sys", "🔓 Phone Unlocked -> Auto-sent queued Intruder photos to WhatsApp (" + contact + "): " + res);
    }

    private static boolean isDeviceLockedOrAsleep(Context ctx) {
        try {
            KeyguardManager km = (KeyguardManager) ctx.getSystemService(Context.KEYGUARD_SERVICE);
            if (km != null && km.isKeyguardLocked()) return true;
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            if (pm != null && !pm.isInteractive()) return true;
        } catch (Throwable ignored) {}
        return false;
    }

    private static void addFileProviderUriIfValid(Context ctx, String path, ArrayList<Uri> out) {
        if (path == null || path.isBlank()) return;
        try {
            File f = new File(path);
            if (f.isFile() && f.length() > 500L) {
                out.add(FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", f));
            }
        } catch (Throwable ignored) {}
    }

    private static String resolveInstalledWhatsApp(Context ctx) {
        for (String p : new String[]{"com.whatsapp", "com.whatsapp.w4b"}) {
            try {
                if (ctx.getPackageManager().getLaunchIntentForPackage(p) != null) return p;
            } catch (Throwable ignored) {}
        }
        return null;
    }
}
