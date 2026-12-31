package com.neuropilot.assistant;

import java.util.Locale;
import org.json.JSONObject;

/**
 * v16.9 Plain-Language Live Activity Translator (ported from EricTechPro/jarvis activity.mjs).
 * Shows clean human status lines ("Looking at your screen…", "Checking Smart TV…") without leaking
 * sensitive paths, PINs, or raw JSON arguments.
 */
final class ZoyaActivityFeed {
    private ZoyaActivityFeed() {}

    static String describeRunning(String toolName, JSONObject args) {
        if (toolName == null || toolName.isBlank()) return "Working…";
        String t = toolName.trim().toLowerCase(Locale.ROOT);
        String target = args == null ? "" : shortLabel(args.optString("target", args.optString("app_name", args.optString("query", ""))), 20);
        return switch (t) {
            case "read_screen", "see_screen_visual" -> "Looking at your screen…";
            case "control_phone", "run_ui_sequence" -> target.isEmpty() ? "Working on phone…" : ("Working in " + target + "…");
            case "open_app" -> target.isEmpty() ? "Opening app…" : ("Opening " + target + "…");
            case "google_research", "deep_knowledge_query" -> "Searching the web…";
            case "control_tv", "read_tv_screen" -> "Controlling Smart TV…";
            case "control_pc", "pc_generate_code" -> "Talking to Windows PC…";
            case "send_whatsapp", "send_sms" -> "Preparing message…";
            case "make_call" -> "Starting call…";
            case "play_music" -> "Playing music…";
            case "shizuku_hardware_control" -> "Running hardware command…";
            case "start_upi_payment" -> "Opening Secure UPI Vault…";
            case "get_prayer_times", "read_masnoon_azkaar" -> "Checking prayer schedule…";
            case "switch_persona" -> "Switching AI Core…";
            case "dispatch_subagent" -> "Dispatching Specialist Agent…";
            case "call_mcp_tool" -> "Calling Remote MCP Server…";
            case "daily_learning_advisor" -> "Thinking Daily Ideas & Fayda/Nuksaan…";
            case "social_inbox_autopilot" -> "Running Social & Inbox Auto-Pilot…";
            default -> "Running " + t.replace('_', ' ') + "…";
        };
    }

    private static String shortLabel(String s, int max) {
        if (s == null) return "";
        String clean = s.replaceAll("\\s+", " ").trim();
        return clean.length() > max ? clean.substring(0, max - 1) + "…" : clean;
    }
}
