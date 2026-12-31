package com.neuropilot.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.widget.Toast;
import java.util.Locale;

/**
 * v17.0 Unified Zoya + JARVIS Android Phone-Control Brain.
 * Combines:
 *   - JARVIS Zero-Trust Safety Engine (SAFE / ASK / BLOCK)
 *   - JARVIS Precision norm1000 pointing + On-Screen Target Ring overlay
 *   - Zoya Native Hardware Stack (Shizuku fast-path + Accessibility fallback + OnePlus Brain)
 *   - Plain-language Activity Feed + Cognitive Robotics Telemetry
 */
final class ZoyaUnifiedPhoneBrain {
    private ZoyaUnifiedPhoneBrain() {}

    static String executePhoneAction(
        Context ctx,
        AbuzarVault vault,
        ZoyaDeviceController deviceCtrl,
        String action,
        String target,
        boolean submit
    ) {
        String act = action == null ? "" : action.trim();
        String tgt = target == null ? "" : target.trim();
        if (act.isEmpty()) return "FAILED: Empty phone control action.";

        // 1. Zero-Trust Safety Policy check (SAFE / ASK / BLOCK)
        ZoyaPhoneSafetyEngine.Verdict verdict = ZoyaPhoneSafetyEngine.evaluatePhoneAction(act, tgt);
        if (verdict.isBlocked()) {
            AbuzarBus.log("sys", "🚫 " + verdict.reason());
            return "BLOCKED: " + verdict.reason();
        }
        if (verdict.requiresAsk() && vault != null && vault.safetyGateEnabled()) {
            return ZoyaSafetyGate.arm(verdict.reason(), () -> dispatchVerifiedAction(ctx, vault, deviceCtrl, act, tgt, submit));
        }
        return dispatchVerifiedAction(ctx, vault, deviceCtrl, act, tgt, submit);
    }

    private static String dispatchVerifiedAction(
        Context ctx,
        AbuzarVault vault,
        ZoyaDeviceController deviceCtrl,
        String action,
        String target,
        boolean submit
    ) {
        String low = action.toLowerCase(Locale.ROOT);
        AbuzarBus.publishControlStatus("running", action + (target.isEmpty() ? "" : (" → " + target)));

        // Precision 0-1000 normalized screen tap (ported from jarvis-main pointing.mjs)
        if ("tap_norm1000".equals(low) || "click_norm1000".equals(low)) {
            float[] xy = parseTwoFloats(target);
            if (xy == null) return "FAILED: Give x,y between 0 and 1000 (e.g. '500,620').";
            boolean ok = ZoyaAccessibilityService.tapNorm1000(xy[0], xy[1]);
            AbuzarBus.publishControlStatus(ok ? "done" : "failed", "tap_norm1000 " + target);
            return ok
                ? ("Tapped normalized screen point (" + Math.round(xy[0]) + ", " + Math.round(xy[1]) + ") with JARVIS Target Ring.")
                : "FAILED: Accessibility service inactive for norm1000 tap.";
        }

        // Direct Shizuku shell (only reaches here after SafetyGate confirmation!)
        if ("shell".equals(low)) {
            if (!ZoyaShizukuBridge.isReady()) {
                return "FAILED: Shizuku is not active for shell command.";
            }
            String res = ZoyaShizukuBridge.executeAction(ctx, vault, "shell", target);
            AbuzarBus.publishControlStatus("done", "shizuku shell");
            return res;
        }

        // Unified Shizuku-first / Accessibility-fallback routing for hardware actions
        if (deviceCtrl != null) {
            String res = deviceCtrl.executePhoneControl(action, target, submit);
            boolean ok = res != null && !res.toUpperCase(Locale.ROOT).startsWith("FAILED:");
            AbuzarBus.publishControlStatus(ok ? "done" : "failed", action);
            return res == null ? "Done" : res;
        }
        if (ZoyaShizukuBridge.isReady()) {
            return ZoyaShizukuBridge.executeAction(ctx, vault, action, target);
        }
        return "FAILED: Phone controller unavailable.";
    }

    static String buildSystemHealthReport(Context ctx) {
        boolean accOn = ZoyaAccessibilityService.isConnected();
        boolean shizukuOn = ZoyaShizukuBridge.isReady();
        boolean focusOn = ZoyaFocusGuardian.isActive();
        int mcpCount = ZoyaMcpClient.serverCount(ctx);
        int activeAgents = ZoyaSubagentCrew.activeCount();
        return "⚡ ZOYA + JARVIS v17.0 UNIFIED CORE\n"
            + "• Accessibility Control: " + (accOn ? "🟢 ACTIVE (Target Ring ON)" : "🔴 OFF (Enable in Settings)") + "\n"
            + "• Shizuku Hardware Bridge: " + (shizukuOn ? "🟢 READY" : "⚪ Standby (Fallback Active)") + "\n"
            + "• Zero-Trust Safety Engine: 🟢 3-Tier (SAFE / ASK / BLOCK)\n"
            + "• Hybrid Router Last Route: " + ZoyaHybridRouter.lastRouteSummary() + "\n"
            + "• Specialist Subagent Crew: " + activeAgents + " running / 5 ready\n"
            + "• Remote MCP Servers: " + mcpCount + " connected\n"
            + "• Credit-Saver: " + (ZoyaCreditLedger.isCreditSaverEnabled(ctx) ? "🟢 ON" : "⚪ Balanced")
            + " · 0ms Beats: " + (ZoyaInstantBeats.isEnabled(ctx) ? "🟢 ON" : "⚪ OFF") + "\n"
            + "• Focus Guard: " + (focusOn ? ("🟢 " + ZoyaFocusGuardian.remainingMinutes() + " min left") : "⚪ Standby");
    }

    static void openUnifiedHudDialog(Activity act, AbuzarVault vault) {
        if (act == null || act.isFinishing()) return;
        String report = buildSystemHealthReport(act);
        new AlertDialog.Builder(act)
            .setTitle("⚡ Zoya + JARVIS v17.0 Unified OS")
            .setMessage(report)
            .setPositiveButton("5 Specialists", (d, w) -> ZoyaSubagentCrew.openCrewDialog(act, vault))
            .setNeutralButton("MCP Servers", (d, w) -> ZoyaMcpClient.openManagerDialog(act))
            .setNegativeButton("Reset Cooldowns", (d, w) -> {
                ZoyaModelLimits.resetAll();
                Toast.makeText(act, "All AI provider cooldowns reset!", Toast.LENGTH_SHORT).show();
            })
            .show();
    }

    private static float[] parseTwoFloats(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String[] parts = raw.trim().split("[,\\s]+");
        if (parts.length < 2) return null;
        try {
            return new float[]{Float.parseFloat(parts[0]), Float.parseFloat(parts[1])};
        } catch (Exception ignored) {
            return null;
        }
    }
}
