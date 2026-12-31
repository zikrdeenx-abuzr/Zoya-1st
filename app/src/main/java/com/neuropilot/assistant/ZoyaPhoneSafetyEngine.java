package com.neuropilot.assistant;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * v17.0 Zero-Trust Android Phone-Control Safety Engine
 * (ported from EricTechPro/jarvis safety.mjs and tailored for Android + Shizuku + Accessibility + MCP).
 * Evaluates every phone action, shell command, file path, and remote MCP URL into:
 *   - SAFE  : Executes immediately with zero friction
 *   - ASK   : Arms 18-second confirmation in ZoyaSafetyGate ("Confirm karo" / "Cancel")
 *   - BLOCK : Hardcoded refusal (never executed even if requested by AI)
 */
final class ZoyaPhoneSafetyEngine {
    enum Level { SAFE, ASK, BLOCK }

    record Verdict(Level level, String reason) {
        boolean isBlocked() { return level == Level.BLOCK; }
        boolean requiresAsk() { return level == Level.ASK; }
    }

    private static final Pattern BLOCK_SHELL_P = Pattern.compile(
        "(?:rm\\s+-[rf]+|mkfs|dd\\s+if=|format\\s|pm\\s+uninstall|pm\\s+clear|factory\\s*reset|wipe\\s+data|fastboot|recovery|chmod\\s+777\\s+/system|setprop\\s+persist\\.|sqlite3\\s+/data/data/|cat\\s+/data/data/|su\\s+-c)",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern SECRET_PATH_P = Pattern.compile(
        "(?:(^|/)\\.ssh(/|$)|(^|/)\\.env(\\.[\\w-]+)?$|(^|/)\\.aws(/|$)|\\.(?:pem|p12|pfx|key|keystore|jks)$|shared_prefs/.*vault|secrets\\.json$|cookies|login\\s+data)",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern CRITICAL_PKG_P = Pattern.compile(
        "(?:android\\.systemui|com\\.android\\.phone|com\\.android\\.settings|com\\.android\\.vending|com\\.google\\.android\\.gms|com\\.neuropilot\\.assistant)",
        Pattern.CASE_INSENSITIVE
    );

    private ZoyaPhoneSafetyEngine() {}

    static Verdict evaluatePhoneAction(String action, String target) {
        String a = action == null ? "" : action.trim().toLowerCase(Locale.ROOT);
        String t = target == null ? "" : target.trim();
        String tLow = t.toLowerCase(Locale.ROOT);

        // 1. Hardcoded BLOCK rules (never allowed)
        if (a.contains("shell") || a.equals("run_command")) {
            if (BLOCK_SHELL_P.matcher(t).find() || SECRET_PATH_P.matcher(t).find()) {
                return new Verdict(Level.BLOCK, "Blocked by Zero-Trust Safety Engine: destructive or secret-exfiltration command.");
            }
            return new Verdict(Level.ASK, "Arbitrary Shizuku shell command: " + compact(t, 48));
        }
        if (a.contains("factory_reset") || a.contains("wipe_device") || a.contains("uninstall")) {
            return new Verdict(Level.BLOCK, "Blocked by Zero-Trust Safety Engine: device wipe / uninstall is permanently disabled.");
        }
        if ((a.equals("disable") || a.equals("force_stop")) && CRITICAL_PKG_P.matcher(tLow).find()) {
            return new Verdict(Level.BLOCK, "Blocked: cannot disable or force-stop critical system/assistant package.");
        }

        // 2. ASK rules (require explicit Boss confirmation via ZoyaSafetyGate)
        if (a.contains("shutdown") || a.contains("power_off") || a.contains("poweroff") || a.contains("switch_off")) {
            return new Verdict(Level.ASK, "Phone Shutdown");
        }
        if (a.contains("reboot") || a.contains("restart")) {
            return new Verdict(Level.ASK, "Phone Reboot");
        }
        if (a.equals("airplane_on")) {
            return new Verdict(Level.ASK, "Turn ON Airplane Mode (disconnects network/calls)");
        }
        if (a.equals("disable")) {
            return new Verdict(Level.ASK, "Disable App (" + compact(t, 32) + ")");
        }

        // 3. SAFE everyday phone control actions
        return new Verdict(Level.SAFE, "Allowed");
    }

    static Verdict evaluateFilePath(String path, boolean isWrite) {
        String p = path == null ? "" : path.replace('\\', '/').trim();
        if (p.isEmpty()) return new Verdict(Level.BLOCK, "Empty path.");
        if (SECRET_PATH_P.matcher(p).find()) {
            return new Verdict(Level.BLOCK, "Blocked: private keys, credentials, or encrypted vault files cannot be accessed.");
        }
        if (isWrite && (p.contains("/_raw/") || p.startsWith("_raw/"))) {
            return new Verdict(Level.BLOCK, "Blocked: Second Brain _raw/ archive is strictly read-only.");
        }
        return new Verdict(Level.SAFE, "Allowed");
    }

    static Verdict evaluateRemoteUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return new Verdict(Level.BLOCK, "Empty URL.");
        }
        String u = rawUrl.trim().toLowerCase(Locale.ROOT);
        if (!u.startsWith("https://") && !u.startsWith("http://")) {
            return new Verdict(Level.BLOCK, "Only http:// or https:// remote MCP endpoints are allowed.");
        }
        if (u.contains("169.254.169.254") || u.contains("metadata.google.internal")) {
            return new Verdict(Level.BLOCK, "Blocked: cloud metadata endpoint access denied.");
        }
        return new Verdict(Level.SAFE, "Allowed");
    }

    private static String compact(String s, int max) {
        if (s == null) return "";
        String c = s.replaceAll("\\s+", " ").trim();
        return c.length() > max ? c.substring(0, max - 1) + "…" : c;
    }
}
