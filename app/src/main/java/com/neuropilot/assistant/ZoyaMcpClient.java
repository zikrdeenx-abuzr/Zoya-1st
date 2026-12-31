package com.neuropilot.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * v17.5 Remote MCP (Model Context Protocol) JSON-RPC 2.0 Connector + 1-Tap n8n Workflow Preset.
 * Connects Zoya + JARVIS to remote HTTP/Streamable-HTTP MCP servers (including n8n YouTube Comment
 * Auto-Reply & Gmail Auto-Send workflows) with Zero-Trust URL checks and masked bearer tokens.
 */
final class ZoyaMcpClient {
    static final String N8N_DEFAULT_SERVER = "n8n";
    static final String N8N_WORKFLOW_ASSET = "n8n_workflows/zoya_youtube_gmail_mcp_workflow.json";

    private static final String PREFS = "zoya_mcp_servers_v17";
    private static final String KEY_SERVERS = "mcp_servers_json";
    private static final MediaType JSON_MT = MediaType.parse("application/json; charset=utf-8");

    private static volatile OkHttpClient mcpHttp;

    private ZoyaMcpClient() {}

    private static OkHttpClient client() {
        if (mcpHttp == null) {
            synchronized (ZoyaMcpClient.class) {
                if (mcpHttp == null) {
                    mcpHttp = new OkHttpClient.Builder()
                        .connectTimeout(8, TimeUnit.SECONDS)
                        .readTimeout(18, TimeUnit.SECONDS)
                        .writeTimeout(10, TimeUnit.SECONDS)
                        .build();
                }
            }
        }
        return mcpHttp;
    }

    private static JSONObject loadServers(Context ctx) {
        if (ctx == null) return new JSONObject();
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            return new JSONObject(sp.getString(KEY_SERVERS, "{}"));
        } catch (Exception ignored) {
            return new JSONObject();
        }
    }

    private static void saveServers(Context ctx, JSONObject obj) {
        if (ctx == null || obj == null) return;
        ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_SERVERS, obj.toString()).apply();
    }

    static int serverCount(Context ctx) {
        return loadServers(ctx).length();
    }

    static boolean hasServer(Context ctx, String serverName) {
        if (ctx == null || serverName == null || serverName.isBlank()) return false;
        return loadServers(ctx).has(sanitizeName(serverName));
    }

    static String addServer(Context ctx, String rawName, String rawUrl, String bearerToken) {
        String name = sanitizeName(rawName);
        if (name.isEmpty()) return "FAILED: Give a short server name (e.g. n8n, github).";
        ZoyaPhoneSafetyEngine.Verdict v = ZoyaPhoneSafetyEngine.evaluateRemoteUrl(rawUrl);
        if (v.isBlocked()) return "BLOCKED: " + v.reason();
        try {
            JSONObject all = loadServers(ctx);
            JSONObject entry = new JSONObject()
                .put("url", rawUrl.trim())
                .put("token", bearerToken == null ? "" : bearerToken.trim())
                .put("enabled", true);
            all.put(name, entry);
            saveServers(ctx, all);
            return "✅ MCP Server '" + name + "' saved.";
        } catch (Exception e) {
            return "FAILED: " + e.getMessage();
        }
    }

    static boolean removeServer(Context ctx, String name) {
        JSONObject all = loadServers(ctx);
        if (all.remove(sanitizeName(name)) != null) {
            saveServers(ctx, all);
            return true;
        }
        return false;
    }

    static String listTools(Context ctx, String serverName) {
        JSONObject entry = loadServers(ctx).optJSONObject(sanitizeName(serverName));
        if (entry == null) return "FAILED: MCP server '" + serverName + "' not found.";
        try {
            JSONObject rpc = new JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", 1)
                .put("method", "tools/list")
                .put("params", new JSONObject());
            String resp = postJsonRpc(entry.optString("url", ""), entry.optString("token", ""), rpc);
            JSONObject j = new JSONObject(resp);
            JSONObject result = j.optJSONObject("result");
            JSONArray tools = result == null ? null : result.optJSONArray("tools");
            if (tools == null || tools.length() == 0) return "Connected, no tools listed by '" + serverName + "'.";
            StringBuilder sb = new StringBuilder("🔌 MCP '" + serverName + "' tools (" + tools.length() + "):\n");
            for (int i = 0; i < Math.min(20, tools.length()); i++) {
                JSONObject t = tools.optJSONObject(i);
                if (t == null) continue;
                sb.append("• ").append(t.optString("name", "?"))
                  .append(" — ").append(t.optString("description", "")).append("\n");
            }
            return sb.toString().trim();
        } catch (Exception e) {
            return "FAILED: MCP listTools error (" + e.getMessage() + ")";
        }
    }

    static String callTool(Context ctx, String serverName, String toolName, String argsJson) {
        String sName = sanitizeName(serverName);
        JSONObject entry = loadServers(ctx).optJSONObject(sName);
        if (entry == null) return "FAILED: MCP server '" + serverName + "' is not configured. Add it in Tools → MCP SERVERS.";
        String url = entry.optString("url", "");
        ZoyaPhoneSafetyEngine.Verdict v = ZoyaPhoneSafetyEngine.evaluateRemoteUrl(url);
        if (v.isBlocked()) return "BLOCKED: " + v.reason();
        try {
            JSONObject parsedArgs = (argsJson == null || argsJson.isBlank()) ? new JSONObject() : new JSONObject(argsJson);
            JSONObject rpc = new JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", 2)
                .put("method", "tools/call")
                .put("params", new JSONObject()
                    .put("name", toolName == null ? "" : toolName.trim())
                    .put("arguments", parsedArgs));
            String raw = postJsonRpc(url, entry.optString("token", ""), rpc);
            JSONObject j = new JSONObject(raw);
            if (j.has("error")) {
                JSONObject err = j.optJSONObject("error");
                return "FAILED: MCP error — " + (err != null ? err.optString("message", raw) : raw);
            }
            JSONObject res = j.optJSONObject("result");
            if (res == null) return raw.length() > 800 ? raw.substring(0, 800) + "…" : raw;
            JSONArray content = res.optJSONArray("content");
            if (content != null && content.length() > 0) {
                StringBuilder out = new StringBuilder();
                for (int i = 0; i < content.length(); i++) {
                    JSONObject item = content.optJSONObject(i);
                    if (item != null && !item.optString("text", "").isEmpty()) {
                        out.append(item.optString("text")).append("\n");
                    }
                }
                String txt = out.toString().trim();
                if (!txt.isEmpty()) return txt.length() > 1400 ? txt.substring(0, 1400) + "…" : txt;
            }
            String s = res.toString();
            return s.length() > 1000 ? s.substring(0, 1000) + "…" : s;
        } catch (Exception e) {
            return "FAILED: MCP call error — " + e.getMessage();
        }
    }

    static String exportN8nWorkflowJson(Context ctx) {
        if (ctx == null) return "Context unavailable.";
        try (InputStream in = ctx.getAssets().open(N8N_WORKFLOW_ASSET);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            String json = new String(bos.toByteArray(), StandardCharsets.UTF_8);

            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("n8n Zoya MCP Workflow", json));

            File outDir = ctx.getExternalFilesDir(null);
            if (outDir == null) outDir = ctx.getFilesDir();
            File outFile = new File(outDir, "zoya_youtube_gmail_mcp_workflow.json");
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                fos.write(json.getBytes(StandardCharsets.UTF_8));
            }
            return "✅ n8n YouTube + Gmail MCP Workflow JSON Clipboard par copy ho gaya aur save bhi ho gaya:\n"
                + outFile.getAbsolutePath()
                + "\n\nUse kaise karein:\n1) n8n kholein → New Workflow → Import from JSON (Paste)\n"
                + "2) YouTube OAuth2 + Gmail OAuth2 credentials jodein aur Activate karein\n"
                + "3) Webhook Production URL (/webhook/zoya-mcp) yahan '⚡ 1-Tap n8n Preset' mein paste kar dein!";
        } catch (Exception e) {
            return "FAILED: Export error — " + e.getMessage();
        }
    }

    static void openN8nPresetDialog(Activity act) {
        if (act == null || act.isFinishing()) return;
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(14 * act.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        JSONObject existing = loadServers(act).optJSONObject(N8N_DEFAULT_SERVER);
        EditText urlEt = new EditText(act);
        urlEt.setHint("https://your-n8n-host/webhook/zoya-mcp");
        if (existing != null) urlEt.setText(existing.optString("url", ""));

        EditText tokEt = new EditText(act);
        tokEt.setHint("Bearer Secret Token (from n8n Header Auth)");
        if (existing != null) tokEt.setText(existing.optString("token", ""));

        box.addView(urlEt);
        box.addView(tokEt);

        new AlertDialog.Builder(act)
            .setTitle("⚡ 1-Tap n8n YouTube + Gmail MCP Setup")
            .setMessage("n8n mein zoya_youtube_gmail_mcp_workflow.json import karke uska Production Webhook URL yahan save karein:")
            .setView(box)
            .setPositiveButton("Save & Test", (d, w) -> {
                String res = addServer(act, N8N_DEFAULT_SERVER, urlEt.getText().toString(), tokEt.getText().toString());
                Toast.makeText(act, res, Toast.LENGTH_SHORT).show();
                AbuzarBus.log("sys", res);
                if (res.startsWith("✅")) {
                    new Thread(() -> {
                        String tools = listTools(act, N8N_DEFAULT_SERVER);
                        AbuzarBus.log("sys", tools);
                        act.runOnUiThread(() -> {
                            if (!act.isFinishing()) {
                                new AlertDialog.Builder(act)
                                    .setTitle("🔌 n8n MCP Connection Test")
                                    .setMessage(tools)
                                    .setPositiveButton("OK", null)
                                    .show();
                            }
                        });
                    }, "zoya-n8n-test").start();
                }
            })
            .setNeutralButton("📋 Copy Workflow JSON", (d, w) -> {
                String exp = exportN8nWorkflowJson(act);
                new AlertDialog.Builder(act)
                    .setTitle("📋 n8n Workflow Exported")
                    .setMessage(exp)
                    .setPositiveButton("OK", null)
                    .show();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private static String postJsonRpc(String url, String token, JSONObject rpc) throws Exception {
        Request.Builder rb = new Request.Builder()
            .url(url)
            .header("Accept", "application/json, text/event-stream")
            .post(RequestBody.create(rpc.toString(), JSON_MT));
        if (token != null && !token.isBlank()) {
            rb.header("Authorization", token.startsWith("Bearer ") ? token : ("Bearer " + token));
        }
        try (Response resp = client().newCall(rb.build()).execute()) {
            String body = resp.body() == null ? "" : resp.body().string();
            if (!resp.isSuccessful()) {
                throw new IllegalStateException("HTTP " + resp.code() + ": " + (body.length() > 120 ? body.substring(0, 120) : body));
            }
            return body;
        }
    }

    static void openManagerDialog(Activity act) {
        if (act == null || act.isFinishing()) return;
        JSONObject all = loadServers(act);
        List<String> names = new ArrayList<>();
        Iterator<String> it = all.keys();
        while (it.hasNext()) names.add(it.next());

        String[] rows = new String[names.size() + 3];
        rows[0] = "⚡ 1-Tap n8n Preset (YouTube Auto-Reply + Gmail Auto-Send)";
        rows[1] = "📋 Export Ready n8n MCP Workflow JSON (Copy & Save)";
        rows[2] = "➕ Add Custom Remote MCP Server";
        for (int i = 0; i < names.size(); i++) {
            String n = names.get(i);
            JSONObject e = all.optJSONObject(n);
            String u = e == null ? "" : e.optString("url", "");
            rows[i + 3] = "🔌 " + n + " (" + (u.length() > 34 ? u.substring(0, 33) + "…" : u) + ")";
        }

        new AlertDialog.Builder(act)
            .setTitle("🔌 Remote MCP & n8n Servers (" + names.size() + ")")
            .setItems(rows, (d, which) -> {
                if (which == 0) {
                    openN8nPresetDialog(act);
                    return;
                }
                if (which == 1) {
                    String exp = exportN8nWorkflowJson(act);
                    new AlertDialog.Builder(act)
                        .setTitle("📋 n8n Workflow JSON Ready")
                        .setMessage(exp)
                        .setPositiveButton("OK", null)
                        .show();
                    return;
                }
                if (which == 2) {
                    openAddDialog(act);
                    return;
                }
                String picked = names.get(which - 3);
                new AlertDialog.Builder(act)
                    .setTitle("🔌 MCP: " + picked)
                    .setItems(new String[]{"🧪 Discover Tools (tools/list)", "🗑️ Remove Server"}, (d2, actIdx) -> {
                        if (actIdx == 0) {
                            Toast.makeText(act, "Discovering MCP tools…", Toast.LENGTH_SHORT).show();
                            new Thread(() -> {
                                String res = listTools(act, picked);
                                act.runOnUiThread(() -> {
                                    if (!act.isFinishing()) {
                                        new AlertDialog.Builder(act)
                                            .setTitle("🔌 " + picked + " Tools")
                                            .setMessage(res)
                                            .setPositiveButton("OK", null)
                                            .show();
                                    }
                                });
                            }, "zoya-mcp-list").start();
                        } else {
                            removeServer(act, picked);
                            Toast.makeText(act, "Removed MCP server: " + picked, Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton("Close", null)
                    .show();
            })
            .setNegativeButton("Close", null)
            .show();
    }

    private static void openAddDialog(Activity act) {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(14 * act.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        EditText nameEt = new EditText(act);
        nameEt.setHint("Server name (e.g. github, custom)");
        EditText urlEt = new EditText(act);
        urlEt.setHint("https://your-mcp-server.example/mcp");
        EditText tokEt = new EditText(act);
        tokEt.setHint("Optional Bearer Token (stored locally)");

        box.addView(nameEt);
        box.addView(urlEt);
        box.addView(tokEt);

        new AlertDialog.Builder(act)
            .setTitle("➕ Add Remote MCP Server")
            .setView(box)
            .setPositiveButton("Save", (d, w) -> {
                String res = addServer(act, nameEt.getText().toString(), urlEt.getText().toString(), tokEt.getText().toString());
                Toast.makeText(act, res, Toast.LENGTH_LONG).show();
                AbuzarBus.log("sys", res);
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private static String sanitizeName(String raw) {
        if (raw == null) return "";
        return raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "");
    }
}
