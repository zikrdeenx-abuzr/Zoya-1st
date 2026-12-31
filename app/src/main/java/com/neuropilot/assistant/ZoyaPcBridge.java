package com.neuropilot.assistant;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONObject;

final class ZoyaPcBridge {
    record PcResult(boolean ok, String message, String screenshotB64) {}

    private static final MediaType JSON_MT = MediaType.parse("application/json; charset=utf-8");

    private ZoyaPcBridge() {}

    static PcResult execute(Context ctx, AbuzarVault vault, String action, String target) {
        String rawAddr = vault.pcBridgeUrl();
        String pin = vault.pcBridgeToken();
        if (rawAddr.isBlank()) {
            return new PcResult(false, "Windows PC Bridge IP abhi set nahi hai. Apne HP Laptop par pc_bridge/START_ZOYA_PC_AGENT.bat chalayein aur wahan dikha IP + PIN Tools Folder -> PC BRIDGE mein save karein.", "");
        }
        if (pin.isBlank()) {
            return new PcResult(false, "PC Bridge Secret PIN set nahi hai. PC BRIDGE panel mein wahi PIN daalein jo laptop terminal mein dikh raha hai.", "");
        }

        try {
            JSONObject reqJson = new JSONObject()
                .put("action", action == null ? "stats" : action.trim().toLowerCase(java.util.Locale.ROOT))
                .put("target", target == null ? "" : target.trim());
            String jsonBody = reqJson.toString();

            String respBody;
            if (rawAddr.startsWith("https://")) {
                String url = rawAddr.endsWith("/cmd") ? rawAddr : (rawAddr.replaceAll("/+$", "") + "/cmd");
                Request req = new Request.Builder()
                    .url(url)
                    .header("X-Zoya-Token", pin)
                    .post(RequestBody.create(jsonBody, JSON_MT))
                    .build();
                try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                    respBody = resp.body() == null ? "" : resp.body().string();
                    if (!resp.isSuccessful()) {
                        return new PcResult(false, "PC Bridge error (HTTP " + resp.code() + "): " + respBody, "");
                    }
                }
            } else {
                respBody = sendLanHttpPost(rawAddr, pin, jsonBody);
            }

            if (respBody == null || respBody.isBlank()) {
                return new PcResult(false, "Laptop se koi response nahi aaya. Check karein ki phone aur laptop same Wi-Fi par hain aur PC Agent chal raha hai.", "");
            }
            JSONObject j = new JSONObject(respBody);
            boolean ok = j.optBoolean("ok", false);
            String msg = j.optString("message", ok ? "PC command executed." : "PC command failed.");
            String shot = j.optString("screenshot_b64", "");
            if (ok) AbuzarBus.log("sys", "💻 PC: " + msg);
            return new PcResult(ok, msg, shot);
        } catch (Exception e) {
            return new PcResult(false, "Laptop connect nahi ho paaya (" + e.getMessage() + "). Check karein ki same Wi-Fi par zoya_pc_agent.py chal raha hai.", "");
        }
    }

    private static String sendLanHttpPost(String rawAddr, String token, String jsonBody) throws Exception {
        String normalized = rawAddr.startsWith("http://") ? rawAddr : ("http://" + rawAddr);
        URI uri = URI.create(normalized);
        String host = uri.getHost();
        int port = uri.getPort() > 0 ? uri.getPort() : 8765;
        if (host == null || host.isBlank()) throw new IllegalArgumentException("Invalid PC IP address");

        byte[] payloadBytes = jsonBody.getBytes(StandardCharsets.UTF_8);
        String httpReq = "POST /cmd HTTP/1.1\r\n"
            + "Host: " + host + ":" + port + "\r\n"
            + "Content-Type: application/json; charset=utf-8\r\n"
            + "X-Zoya-Token: " + token + "\r\n"
            + "Content-Length: " + payloadBytes.length + "\r\n"
            + "Connection: close\r\n\r\n";

        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 5000);
            socket.setSoTimeout(12000);
            OutputStream out = socket.getOutputStream();
            out.write(httpReq.getBytes(StandardCharsets.UTF_8));
            out.write(payloadBytes);
            out.flush();

            InputStream in = socket.getInputStream();
            ByteArrayOutputStream raw = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                raw.write(buf, 0, n);
                if (raw.size() > 3_500_000) break;
            }
            String full = raw.toString(StandardCharsets.UTF_8.name());
            int sep = full.indexOf("\r\n\r\n");
            if (sep < 0) return full.trim();
            return full.substring(sep + 4).trim();
        }
    }
}
