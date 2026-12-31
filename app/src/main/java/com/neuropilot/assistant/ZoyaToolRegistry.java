package com.neuropilot.assistant;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.provider.AlarmClock;
import com.neuropilot.core.PaymentPolicy;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Production-Grade Native Function-Calling Tool Registry for Zoya + JARVIS Super-Agent.
 * Generates both Gemini functionDeclarations and OpenAI/Groq/NVIDIA/Grok tool schemas,
 * and executes verified Android, Accessibility, PC Bridge, and Second Brain tools with safety gates.
 */
final class ZoyaToolRegistry {
    record ToolResult(boolean ok, String output) {}

    private ZoyaToolRegistry() {}

    static JSONArray buildGeminiTools() {
        try {
            JSONArray decls = new JSONArray();
            decls.put(decl("get_device_telemetry",
                "Get live Android phone telemetry: battery %, current time/date, network type, active app package, Accessibility status, and realtime latency stats.",
                props(), req()));
            decls.put(decl("open_android_app",
                "Launch any installed Android app on the phone by app name (e.g., WhatsApp, YouTube, Chrome, Maps, Camera, Settings, Spotify) or package name.",
                props(prop("app_name", "string", "Human app name or package name to open")),
                req("app_name")));
            decls.put(decl("read_active_screen",
                "Read the currently visible Android screen text and active app package so the agent can see what is on screen before acting.",
                props(), req()));
            decls.put(decl("click_screen_text",
                "Click a visible button or text label on the current Android screen using Accessibility.",
                props(prop("label", "string", "Exact or partial visible text of the button/element to click")),
                req("label")));
            decls.put(decl("tap_screen_normalized",
                "Tap exact screen coordinates in normalized 0-1000 space (x=0..1000 left-to-right, y=0..1000 top-to-bottom).",
                props(
                    prop("x", "number", "Normalized X coordinate from 0 to 1000"),
                    prop("y", "number", "Normalized Y coordinate from 0 to 1000")),
                req("x", "y")));
            decls.put(decl("type_and_send_text",
                "Type text into the currently focused Android input field and optionally submit/press Send.",
                props(
                    prop("text", "string", "Text to type"),
                    prop("press_send", "boolean", "Whether to press Send/Enter after typing")),
                req("text")));
            decls.put(decl("swipe_or_navigate",
                "Perform a swipe gesture (up, down, left, right) or Android system navigation (back, home, recents, notifications).",
                props(prop("action", "string", "One of: up, down, left, right, back, home, recents, notifications")),
                req("action")));
            decls.put(decl("set_alarm",
                "Set an Android alarm at a specific 24-hour time with an optional label.",
                props(
                    prop("hour", "integer", "Hour in 24-hour format (0-23)"),
                    prop("minute", "integer", "Minute (0-59)"),
                    prop("label", "string", "Short alarm label")),
                req("hour", "minute")));
            decls.put(decl("adjust_volume",
                "Adjust Android media volume: up, down, mute, max, or a percentage 0-100.",
                props(prop("level", "string", "up, down, mute, max, or integer percentage like 50")),
                req("level")));
            decls.put(decl("pc_bridge_command",
                "Send a command to the paired Windows PC NeuroPilot bridge over local Wi-Fi.",
                props(
                    prop("action", "string", "PC action name (e.g., open_url, run_cmd, type, screenshot, status)"),
                    prop("target", "string", "Command argument, URL, or payload for the PC")),
                req("action")));
            decls.put(decl("memory_save_note",
                "Save an important fact, plan, or research note permanently into Zoya Second Brain.",
                props(
                    prop("topic", "string", "Short title or topic name"),
                    prop("content", "string", "Detailed note content to remember")),
                req("topic", "content")));
            decls.put(decl("memory_recall_context",
                "Semantically search and recall relevant saved memories, preferences, plans, and Second Brain notes using vector RAG.",
                props(
                    prop("query", "string", "Semantic search query describing what to recall"),
                    prop("limit", "integer", "Maximum memories to retrieve (default 5)")),
                req()));

            decls.put(decl("vision_locate_and_tap",
                "Use multimodal Vision AI (screenshot -> Gemini/GPT-4o Vision) to visually locate ANY icon, button, image, or UI element on the current Android screen even without text labels, and optionally tap it.",
                props(
                    prop("target_description", "string", "Visual description of the icon/button/element to find (e.g., 'red heart like icon', 'magnifying glass search button')"),
                    prop("execute_tap", "boolean", "True to tap immediately once located, false to only report coordinates")),
                req("target_description")));
            decls.put(decl("vision_analyze_screen",
                "Take a live screenshot of the current non-protected Android screen and visually analyze or answer a question about images, UI, products, or content shown on screen.",
                props(prop("question", "string", "Question to answer about what is visually displayed on screen")),
                req("question")));

            decls.put(decl("autonomous_shop_product",
                "Hands-free e-commerce shopping autopilot for Flipkart, Amazon, Myntra, Meesho, Blinkit, Zepto, Swiggy, and Zomato. Searches the product, opens best match, adds to Cart, and stops safely before payment for owner fingerprint confirmation.",
                props(
                    prop("store", "string", "Store name: Flipkart, Amazon, Myntra, Meesho, Blinkit, Zepto, Swiggy, or Zomato"),
                    prop("product_query", "string", "Product name and specs to search"),
                    prop("max_price_inr", "integer", "Optional max budget in INR (0 if none)"),
                    prop("add_to_cart", "boolean", "True to autonomously open top match and add to cart")),
                req("store", "product_query")));
            decls.put(decl("verify_owner_security_status",
                "Check heavy owner security status: Fingerprint/Face Biometric hardware, Voiceprint lock, Owner Face reference, PIN shield, and lock state.",
                props(), req()));

            decls.put(decl("deep_research_topic",
                "Run parallel 3-angle live web Deep Research on any topic, save the full structured report to Second Brain + Semantic RAG Memory, and return a smooth spoken Hinglish executive summary.",
                props(
                    prop("topic", "string", "Topic or question to research deeply"),
                    prop("depth", "string", "quick or deep (default deep)")),
                req("topic")));

            return new JSONArray().put(new JSONObject().put("functionDeclarations", decls));
        } catch (Exception e) {
            ZoyaRealtimeEngine.recordFault("tool_schema_gemini", e);
            return new JSONArray();
        }
    }

    static JSONArray buildOpenAiTools() {
        JSONArray out = new JSONArray();
        try {
            JSONArray gem = buildGeminiTools();
            if (gem.length() == 0) return out;
            JSONArray decls = gem.getJSONObject(0).getJSONArray("functionDeclarations");
            for (int i = 0; i < decls.length(); i++) {
                JSONObject d = decls.getJSONObject(i);
                JSONObject fn = new JSONObject()
                    .put("name", d.getString("name"))
                    .put("description", d.getString("description"))
                    .put("parameters", d.getJSONObject("parameters"));
                out.put(new JSONObject().put("type", "function").put("function", fn));
            }
        } catch (Exception e) {
            ZoyaRealtimeEngine.recordFault("tool_schema_openai", e);
        }
        return out;
    }

    static ToolResult execute(Context ctx, AbuzarVault vault, String name, JSONObject args) {
        if (ctx == null || name == null) return new ToolResult(false, "Invalid context or tool name.");
        Context appCtx = ctx.getApplicationContext();
        JSONObject safeArgs = args == null ? new JSONObject() : args;

        try {
            switch (name) {
                case "get_device_telemetry":
                    return execTelemetry(appCtx);
                case "open_android_app":
                    return execOpenApp(appCtx, safeArgs.optString("app_name", ""));
                case "read_active_screen":
                    return execReadScreen();
                case "click_screen_text":
                    return execClickText(safeArgs.optString("label", ""));
                case "tap_screen_normalized":
                    return execTapNorm((float) safeArgs.optDouble("x", -1), (float) safeArgs.optDouble("y", -1));
                case "type_and_send_text":
                    return execTypeText(safeArgs.optString("text", ""), safeArgs.optBoolean("press_send", false));
                case "swipe_or_navigate":
                    return execSwipeOrNav(safeArgs.optString("action", ""));
                case "set_alarm":
                    return execSetAlarm(appCtx, safeArgs.optInt("hour", -1), safeArgs.optInt("minute", 0), safeArgs.optString("label", "Zoya Alarm"));
                case "adjust_volume":
                    return execVolume(appCtx, safeArgs.optString("level", "up"));
                case "pc_bridge_command":
                    return execPcBridge(appCtx, vault, safeArgs.optString("action", "status"), safeArgs.optString("target", ""));
                case "memory_save_note":
                    return execSaveNote(appCtx, safeArgs.optString("topic", "Note"), safeArgs.optString("content", ""));
                case "memory_recall_context":
                    return execRecallMemory(appCtx, safeArgs.optString("query", ""), safeArgs.optInt("limit", 5));
                case "vision_locate_and_tap": {
                    ZoyaVisionScreenAgent.VisionResult vr = ZoyaVisionScreenAgent.locateAndOptionallyTap(
                        appCtx, vault, safeArgs.optString("target_description", ""), safeArgs.optBoolean("execute_tap", true));
                    return new ToolResult(vr.ok(), vr.summary());
                }
                case "autonomous_shop_product": {
                    ZoyaShoppingAutopilot.ShopResult sr = ZoyaShoppingAutopilot.runAutonomousShopping(
                        appCtx, vault,
                        safeArgs.optString("store", "Flipkart"),
                        safeArgs.optString("product_query", ""),
                        safeArgs.optInt("max_price_inr", 0),
                        safeArgs.optBoolean("add_to_cart", true));
                    return new ToolResult(sr.ok(), sr.summary());
                }
                case "deep_research_topic": {
                    ZoyaParallelDeepResearch.ResearchResult rr = ZoyaParallelDeepResearch.runDeepResearch(
                        appCtx, safeArgs.optString("topic", ""), safeArgs.optString("depth", "deep"));
                    return new ToolResult(rr.ok(), rr.spokenSummary());
                }
                case "verify_owner_security_status":
                    return new ToolResult(true, ZoyaOwnerSecurityGate.securityPostureSummary(appCtx, vault));
                case "vision_analyze_screen": {
                    ZoyaVisionScreenAgent.VisionResult vr = ZoyaVisionScreenAgent.analyzeScreen(
                        appCtx, vault, safeArgs.optString("question", ""));
                    return new ToolResult(vr.ok(), vr.summary());
                }
                default:
                    return new ToolResult(false, "Unknown tool: " + name);
            }
        } catch (Throwable t) {
            ZoyaRealtimeEngine.recordFault("tool_exec_" + name, t);
            return new ToolResult(false, "Tool execution error (" + name + "): " + t.getMessage());
        }
    }

    private static ToolResult execTelemetry(Context ctx) {
        int pct = -1;
        try {
            Intent bi = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bi != null) {
                int lvl = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                pct = Math.round((lvl * 100f) / Math.max(1, scale));
            }
        } catch (Throwable ignored) {}
        String timeStr = new SimpleDateFormat("hh:mm a, EEE d MMM yyyy", Locale.getDefault()).format(new Date());
        String net = AbuzarNet.networkTypeLabel(ctx);
        boolean acc = ZoyaAccessibilityService.isConnected();
        String pkg = acc ? ZoyaAccessibilityService.activePackageName() : "unknown";
        String out = "Time: " + timeStr
            + " | Battery: " + (pct >= 0 ? pct + "%" : "unknown")
            + " | Network: " + net
            + " | Accessibility: " + (acc ? "ON" : "OFF")
            + " | ActiveApp: " + pkg
            + " | WakeDaemon: " + (ZoyaWakeWordDaemon.isRunning() ? "ON" : "OFF") + " | RAG Memories: " + ZoyaSemanticMemoryEngine.countMemories(ctx) + " | " + ZoyaRealtimeEngine.diagnosticsSummary();
        return new ToolResult(true, out);
    }

    private static ToolResult execOpenApp(Context ctx, String appName) {
        String q = appName == null ? "" : appName.trim();
        if (q.isEmpty()) return new ToolResult(false, "app_name is required.");
        PackageManager pm = ctx.getPackageManager();
        // Direct package check first
        Intent direct = pm.getLaunchIntentForPackage(q);
        if (direct != null) {
            direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(direct);
            return new ToolResult(true, "Opened package: " + q);
        }
        String lower = q.toLowerCase(Locale.ROOT);
        List<ApplicationInfo> apps = pm.getInstalledApplications(PackageManager.GET_META_DATA);
        for (ApplicationInfo info : apps) {
            CharSequence lbl = pm.getApplicationLabel(info);
            String label = lbl == null ? "" : lbl.toString().toLowerCase(Locale.ROOT);
            if (label.equals(lower) || label.contains(lower) || info.packageName.toLowerCase(Locale.ROOT).contains(lower)) {
                Intent launch = pm.getLaunchIntentForPackage(info.packageName);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(launch);
                    return new ToolResult(true, "Opened app: " + lbl + " (" + info.packageName + ")");
                }
            }
        }
        return new ToolResult(false, "App not found on device: " + q);
    }

    private static ToolResult execReadScreen() {
        if (!ZoyaAccessibilityService.isConnected()) {
            return new ToolResult(false, "Accessibility Service is OFF. Enable NeuroPilot Zoya Android Control in Settings.");
        }
        String pkg = ZoyaAccessibilityService.activePackageName();
        if (PaymentPolicy.isProtectedPaymentPackage(pkg)) {
            return new ToolResult(false, "Blocked by Safety Gate: protected payment app is active (" + pkg + ").");
        }
        String text = ZoyaAccessibilityService.extractCleanScreenText();
        if (text == null || text.isBlank()) text = ZoyaAccessibilityService.readScreenSummary();
        if (text != null && text.length() > 1400) text = text.substring(0, 1400) + "...";
        return new ToolResult(true, "ActiveApp: " + pkg + "\nScreenText:\n" + (text == null ? "(empty)" : text));
    }

    private static ToolResult execClickText(String label) {
        if (!ZoyaAccessibilityService.isConnected()) return new ToolResult(false, "Accessibility Service is OFF.");
        String pkg = ZoyaAccessibilityService.activePackageName();
        if (PaymentPolicy.isProtectedPaymentPackage(pkg)) return new ToolResult(false, "Blocked by Safety Gate on payment app: " + pkg);
        if (label == null || label.isBlank()) return new ToolResult(false, "label is required.");
        boolean ok = ZoyaAccessibilityService.clickTextOnScreen(label.trim());
        return new ToolResult(ok, ok ? ("Clicked element: " + label) : ("Element not found on screen: " + label));
    }

    private static ToolResult execTapNorm(float x, float y) {
        if (!ZoyaAccessibilityService.isConnected()) return new ToolResult(false, "Accessibility Service is OFF.");
        String pkg = ZoyaAccessibilityService.activePackageName();
        if (PaymentPolicy.isProtectedPaymentPackage(pkg)) return new ToolResult(false, "Blocked by Safety Gate on payment app: " + pkg);
        if (x < 0 || x > 1000 || y < 0 || y > 1000) return new ToolResult(false, "Coordinates must be between 0 and 1000.");
        boolean ok = ZoyaAccessibilityService.tapNorm1000(x, y);
        return new ToolResult(ok, ok ? ("Tapped normalized (" + x + ", " + y + ")") : "Tap gesture failed.");
    }

    private static ToolResult execTypeText(String text, boolean pressSend) {
        if (!ZoyaAccessibilityService.isConnected()) return new ToolResult(false, "Accessibility Service is OFF.");
        String pkg = ZoyaAccessibilityService.activePackageName();
        if (PaymentPolicy.isProtectedPaymentPackage(pkg)) return new ToolResult(false, "Blocked by Safety Gate on payment app: " + pkg);
        if (text == null || text.isEmpty()) return new ToolResult(false, "text is required.");
        boolean ok = ZoyaAccessibilityService.typeTextIntoActiveField(text, pressSend);
        return new ToolResult(ok, ok ? ("Typed text" + (pressSend ? " and pressed Send." : ".")) : "No active input field found.");
    }

    private static ToolResult execSwipeOrNav(String action) {
        if (!ZoyaAccessibilityService.isConnected()) return new ToolResult(false, "Accessibility Service is OFF.");
        String a = action == null ? "" : action.trim().toLowerCase(Locale.ROOT);
        if ("up".equals(a) || "down".equals(a) || "left".equals(a) || "right".equals(a)) {
            boolean ok = ZoyaAccessibilityService.performSwipe(a);
            return new ToolResult(ok, ok ? ("Swiped " + a) : ("Swipe failed: " + a));
        }
        if ("back".equals(a) || "home".equals(a) || "recents".equals(a) || "notifications".equals(a)) {
            boolean ok = ZoyaAccessibilityService.performNav(a);
            return new ToolResult(ok, ok ? ("Navigated: " + a) : ("Nav failed: " + a));
        }
        return new ToolResult(false, "Unsupported action: " + a);
    }

    private static ToolResult execSetAlarm(Context ctx, int hour, int minute, String label) {
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            return new ToolResult(false, "Invalid alarm time: " + hour + ":" + minute);
        }
        Intent i = new Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label == null || label.isBlank() ? "Zoya Alarm" : label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
        return new ToolResult(true, String.format(Locale.US, "Alarm set for %02d:%02d (%s)", hour, minute, label));
    }

    private static ToolResult execVolume(Context ctx, String level) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return new ToolResult(false, "AudioManager unavailable.");
        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        String lv = level == null ? "up" : level.trim().toLowerCase(Locale.ROOT);
        if ("up".equals(lv)) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0);
            return new ToolResult(true, "Media volume increased.");
        } else if ("down".equals(lv)) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0);
            return new ToolResult(true, "Media volume decreased.");
        } else if ("mute".equals(lv)) {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
            return new ToolResult(true, "Media volume muted.");
        } else if ("max".equals(lv)) {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0);
            return new ToolResult(true, "Media volume set to maximum.");
        } else {
            try {
                int pct = Math.max(0, Math.min(100, Integer.parseInt(lv.replace("%", ""))));
                int target = Math.round((pct / 100f) * max);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
                return new ToolResult(true, "Media volume set to " + pct + "%.");
            } catch (NumberFormatException e) {
                return new ToolResult(false, "Invalid volume level: " + level);
            }
        }
    }

    private static ToolResult execPcBridge(Context ctx, AbuzarVault vault, String action, String target) {
        if (vault == null) return new ToolResult(false, "Vault unavailable.");
        ZoyaPcBridge.PcResult res = ZoyaPcBridge.execute(ctx, vault, action, target == null ? "" : target);
        return new ToolResult(res.ok(), res.message());
    }

    private static ToolResult execSaveNote(Context ctx, String topic, String content) {
        if (content == null || content.isBlank()) return new ToolResult(false, "content is required.");
        String path = ZoyaSecondBrain.saveResearchNote(ctx, topic, content);
        long vecId = ZoyaSemanticMemoryEngine.remember(ctx, topic, content, 0.85f);
        boolean ok = !path.isEmpty() || vecId > 0L;
        return new ToolResult(ok, ok ? ("Saved to Second Brain (" + path + ") + Semantic Vector Index #" + vecId) : "Failed to save note.");
    }

    private static ToolResult execRecallMemory(Context ctx, String query, int limit) {
        int safeLim = Math.max(1, Math.min(10, limit));
        StringBuilder sb = new StringBuilder();
        if (query != null && !query.isBlank()) {
            String rag = ZoyaSemanticMemoryEngine.buildRagContextBlock(ctx, query, safeLim);
            if (!rag.isEmpty()) sb.append(rag).append("\n");
        }
        String latest = ZoyaSecondBrain.listLatestResearch(ctx, safeLim);
        String ctxBlock = ZoyaSecondBrain.buildPromptContext(ctx);
        if (latest != null && !latest.isBlank()) sb.append(latest).append("\n");
        if (ctxBlock != null && !ctxBlock.isBlank()) sb.append(ctxBlock);
        String combined = sb.toString().trim();
        if (combined.length() > 1600) combined = combined.substring(0, 1600) + "...";
        return new ToolResult(true, combined.isEmpty() ? "No saved memories found." : combined);
    }

    private static JSONObject decl(String name, String desc, JSONObject properties, JSONArray required) throws Exception {
        JSONObject params = new JSONObject().put("type", "object").put("properties", properties);
        if (required != null && required.length() > 0) params.put("required", required);
        return new JSONObject().put("name", name).put("description", desc).put("parameters", params);
    }

    private static JSONObject prop(String name, String type, String desc) throws Exception {
        return new JSONObject().put("_name", name).put("type", type).put("description", desc);
    }

    private static JSONObject props(JSONObject... items) throws Exception {
        JSONObject obj = new JSONObject();
        for (JSONObject item : items) {
            String k = item.getString("_name");
            item.remove("_name");
            obj.put(k, item);
        }
        return obj;
    }

    private static JSONArray req(String... names) {
        JSONArray arr = new JSONArray();
        for (String n : names) arr.put(n);
        return arr;
    }
}
