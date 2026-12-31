package com.neuropilot.assistant;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.TimeUnit;
import rikka.shizuku.Shizuku;

final class ZoyaShizukuBridge {
    static final String SHIZUKU_PKG = "moe.shizuku.privileged.api";
    static final int REQ_CODE = 12301;
    private static volatile Method cachedNewProcess;

    private ZoyaShizukuBridge() {}

    static boolean isInstalled(Context ctx) {
        if (ctx == null) return false;
        try {
            ctx.getPackageManager().getPackageInfo(SHIZUKU_PKG, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static boolean isBinderAlive() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean hasPermission() {
        try {
            if (!Shizuku.pingBinder()) return false;
            if (Shizuku.isPreV11()) return false;
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean isReady() {
        return isBinderAlive() && hasPermission();
    }

    static String requestPermissionNow() {
        try {
            if (!Shizuku.pingBinder()) {
                return "Shizuku service abhi running nahi hai. Pehle Shizuku app khol kar Wireless Debugging se 'Start' karein.";
            }
            if (Shizuku.isPreV11()) {
                return "Shizuku ka naya version (v11+) install karein.";
            }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                return "Shizuku permission pehle se GRANTED hai — Hardware Control 100% ACTIVE hai!";
            }
            Shizuku.requestPermission(REQ_CODE);
            return "Shizuku permission popup bhej diya hai — 'Allow all the time' tap kar dijiye.";
        } catch (Throwable t) {
            return "Shizuku permission request fail: " + t.getMessage();
        }
    }

    static void openShizukuApp(Context ctx) {
        if (ctx == null) return;
        try {
            Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(SHIZUKU_PKG);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(launch);
                return;
            }
        } catch (Exception ignored) {}
        try {
            Intent store = new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + SHIZUKU_PKG));
            store.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(store);
        } catch (Exception ignored) {}
    }

    static String statusSummary(Context ctx) {
        boolean inst = isInstalled(ctx);
        boolean alive = isBinderAlive();
        boolean perm = hasPermission();
        if (alive && perm) {
            return "🟢 Shizuku Hardware Bridge: CONNECTED & AUTHORIZED (UID 2000 ADB Shell Ready — Direct Shutdown, Reboot, Unlock, Wi-Fi/Data & Hardware Tap Active).";
        }
        if (alive) {
            return "🟡 Shizuku Running hai lekin Permission Pending hai — SHIZUKU / POWER tile se 'Grant Permission' tap karein.";
        }
        if (inst) {
            return "🟠 Shizuku installed hai lekin service STOPPED hai — Shizuku app khol kar Wireless Debugging se Start karein.";
        }
        return "🔴 Shizuku app installed nahi hai — Play Store se 'Shizuku' install karke Wireless Debugging se pair karein.";
    }

    static final class ExecResult {
        final boolean ok;
        final int code;
        final String output;
        ExecResult(boolean ok, int code, String output) {
            this.ok = ok;
            this.code = code;
            this.output = output == null ? "" : output;
        }
    }

    static ExecResult execShell(String command, long timeoutMs) {
        if (command == null || command.isBlank()) {
            return new ExecResult(false, -1, "Empty command");
        }
        if (!isReady()) {
            return new ExecResult(false, -2, "Shizuku not authorized");
        }
        Process proc = null;
        try {
            Method m = cachedNewProcess;
            if (m == null) {
                m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
                m.setAccessible(true);
                cachedNewProcess = m;
            }
            proc = (Process) m.invoke(null, new String[]{"sh", "-c", "( " + command + " ) 2>&1"}, null, null);
            if (proc == null) {
                return new ExecResult(false, -3, "Null Shizuku process");
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (sb.length() < 4000) sb.append(line).append('\n');
                }
            }
            boolean done = proc.waitFor(Math.max(1500L, timeoutMs), TimeUnit.MILLISECONDS);
            if (!done) {
                proc.destroyForcibly();
                return new ExecResult(false, -4, "Command timed out");
            }
            int code = proc.exitValue();
            return new ExecResult(code == 0, code, sb.toString().trim());
        } catch (Throwable t) {
            return new ExecResult(false, -5, t.getClass().getSimpleName() + ": " + t.getMessage());
        } finally {
            if (proc != null) {
                try { proc.destroy(); } catch (Exception ignored) {}
            }
        }
    }

    static String sleepPhone() {
        if (isReady()) {
            ExecResult r = execShell("input keyevent 223", 3000L);
            if (r.ok) {
                AbuzarBus.log("sys", "⚡ Shizuku Hardware Sleep executed.");
                return "Phone ko Shizuku hardware command se lock aur sleep mode par daal diya hai.";
            }
        }
        if (ZoyaAccessibilityService.isConnected() && ZoyaAccessibilityService.performNav("lock_screen")) {
            return "Phone lock aur sleep mode par daal diya hai.";
        }
        return "Phone lock karne ke liye Accessibility ya Shizuku ON karein.";
    }

    static String rebootPhone(AbuzarVault vault) {
        if (vault != null && vault.isPublicUserMode()) {
            return "Direct phone restart sirf Owner Private (Boss) Mode mein allowed hai.";
        }
        if (isReady()) {
            AbuzarBus.log("sys", "⚡ Shizuku Direct Reboot triggered by Boss.");
            ExecResult r = execShell("svc power reboot || reboot", 4000L);
            if (r.ok) return "Phone ko Shizuku se direct restart kiya ja raha hai, Boss.";
        }
        if (ZoyaAccessibilityService.isConnected() && ZoyaAccessibilityService.performNav("power_dialog")) {
            return "Shizuku active nahi hai, isliye Power / Restart menu khol diya hai — bas Restart tap kar dijiye.";
        }
        return "Direct restart ke liye SHIZUKU / POWER tile se Shizuku connect karein ya Accessibility ON karein.";
    }

    static String shutdownPhone(AbuzarVault vault) {
        if (vault != null && vault.isPublicUserMode()) {
            return "Direct phone shutdown sirf Owner Private (Boss) Mode mein allowed hai.";
        }
        if (isReady()) {
            AbuzarBus.log("sys", "⚡ Shizuku Direct Shutdown triggered by Boss.");
            ExecResult r = execShell("svc power shutdown || reboot -p", 4000L);
            if (r.ok) return "Phone ko Shizuku se direct power off (shutdown) kiya ja raha hai, Boss.";
        }
        if (ZoyaAccessibilityService.isConnected() && ZoyaAccessibilityService.performNav("power_dialog")) {
            return "Shizuku active nahi hai, isliye Power Off menu khol diya hai — bas Power Off slide kar dijiye.";
        }
        return "Direct shutdown ke liye SHIZUKU / POWER tile se Shizuku connect karein ya Accessibility ON karein.";
    }

    static String unlockPhone(AbuzarVault vault) {
        if (vault == null || vault.isPublicUserMode()) {
            return "Screen unlock sirf Owner Private (Boss) Mode mein allowed hai.";
        }
        if (!isReady()) {
            return "Phone ko PIN se unlock karne ke liye Shizuku active hona zaroori hai. SHIZUKU / POWER tile se Shizuku authorize karein.";
        }
        String pin = vault.encryptedDevicePin().replaceAll("[^0-9]", "");
        if (pin.isEmpty()) {
            ExecResult r = execShell("input keyevent 224 && sleep 0.35 && input swipe 540 1900 540 550 220", 5000L);
            return r.ok
                ? "Screen jagaa kar swipe-up kar diya hai. Auto PIN unlock ke liye SHIZUKU / POWER vault mein apna Device PIN save karein."
                : ("Screen wake fail: " + r.output);
        }
        String cmd = "input keyevent 224 && sleep 0.35 && input swipe 540 1900 540 550 220 && sleep 0.45 && input text " + pin + " && sleep 0.15 && input keyevent 66";
        ExecResult r = execShell(cmd, 6500L);
        if (r.ok) {
            AbuzarBus.log("sys", "🔓 Shizuku Hardware Screen Wake + PIN Unlock executed.");
            return "Phone screen wake karke Shizuku se unlock kar diya hai, Boss.";
        }
        return "Shizuku unlock attempt fail: " + r.output;
    }

    static String toggleRadio(String which, boolean enable) {
        if (!isReady()) {
            return "Direct " + which + " toggle ke liye Shizuku active hona chahiye.";
        }
        String w = which == null ? "" : which.trim().toLowerCase(Locale.ROOT);
        String verb = enable ? "enable" : "disable";
        String cmd;
        if (w.contains("wifi")) cmd = "svc wifi " + verb;
        else if (w.contains("bluetooth") || w.equals("bt")) cmd = "svc bluetooth " + verb;
        else if (w.contains("data") || w.contains("mobile")) cmd = "svc data " + verb;
        else return "Unsupported hardware toggle: " + which;

        ExecResult r = execShell(cmd, 3500L);
        if (r.ok) {
            String msg = "⚡ Shizuku Hardware: " + w.toUpperCase(Locale.ROOT) + " " + (enable ? "ON" : "OFF") + " kar diya hai.";
            AbuzarBus.log("sys", msg);
            return msg;
        }
        return "Hardware toggle fail: " + r.output;
    }

    static boolean hardwareTap(float x, float y) {
        if (!isReady()) return false;
        int ix = Math.max(0, Math.round(x));
        int iy = Math.max(0, Math.round(y));
        return execShell("input tap " + ix + " " + iy, 3000L).ok;
    }

    private static final Pattern UI_NODE_P = Pattern.compile("<node\\s+[^>]+>");
    private static final Pattern UI_TEXT_P = Pattern.compile("text=\"([^\"]*)\"");
    private static final Pattern UI_DESC_P = Pattern.compile("content-desc=\"([^\"]*)\"");
    private static final Pattern UI_BOUNDS_P = Pattern.compile("bounds=\"\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]\"");

    static String dumpScreenUiNodes() {
        if (!isReady()) return "";
        ExecResult r = execShell("uiautomator dump /data/local/tmp/zoya_ui.xml >/dev/null 2>&1 && cat /data/local/tmp/zoya_ui.xml", 5000L);
        if (!r.ok || r.output == null || r.output.isBlank()) return "";
        List<String> lines = new ArrayList<>();
        Matcher nm = UI_NODE_P.matcher(r.output);
        while (nm.find() && lines.size() < 65) {
            String tag = nm.group();
            Matcher tm = UI_TEXT_P.matcher(tag);
            Matcher dm = UI_DESC_P.matcher(tag);
            Matcher bm = UI_BOUNDS_P.matcher(tag);
            if (!bm.find()) continue;
            String txt = tm.find() ? tm.group(1).trim() : "";
            String desc = dm.find() ? dm.group(1).trim() : "";
            String label = !txt.isEmpty() ? txt : desc;
            if (label.isEmpty() || label.length() > 80) continue;
            int x1 = ZoyaSafeUtil.parseIntClamped(bm.group(1), 0, 0, 10000);
            int y1 = ZoyaSafeUtil.parseIntClamped(bm.group(2), 0, 0, 10000);
            int x2 = ZoyaSafeUtil.parseIntClamped(bm.group(3), 0, 0, 10000);
            int y2 = ZoyaSafeUtil.parseIntClamped(bm.group(4), 0, 0, 10000);
            if (x2 <= x1 || y2 <= y1) continue;
            int cx = (x1 + x2) / 2;
            int cy = (y1 + y2) / 2;
            String item = label + " (tap " + cx + "," + cy + ")";
            if (!lines.contains(item)) lines.add(item);
        }
        if (lines.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("SHIZUKU UIAutomator SCREEN ITEMS:\n");
        for (String it : lines) sb.append("• ").append(it).append("\n");
        return sb.toString().trim();
    }

    static boolean findAndTapTextViaShizuku(String targetText) {
        if (!isReady() || targetText == null || targetText.isBlank()) return false;
        ExecResult r = execShell("uiautomator dump /data/local/tmp/zoya_ui.xml >/dev/null 2>&1 && cat /data/local/tmp/zoya_ui.xml", 5000L);
        if (!r.ok || r.output == null || r.output.isBlank()) return false;
        String q = targetText.trim().toLowerCase(Locale.ROOT);
        Matcher nm = UI_NODE_P.matcher(r.output);
        int bestX = -1;
        int bestY = -1;
        while (nm.find()) {
            String tag = nm.group();
            Matcher tm = UI_TEXT_P.matcher(tag);
            Matcher dm = UI_DESC_P.matcher(tag);
            Matcher bm = UI_BOUNDS_P.matcher(tag);
            if (!bm.find()) continue;
            String txt = tm.find() ? tm.group(1).trim().toLowerCase(Locale.ROOT) : "";
            String desc = dm.find() ? dm.group(1).trim().toLowerCase(Locale.ROOT) : "";
            if (txt.isEmpty() && desc.isEmpty()) continue;
            int cx = (ZoyaSafeUtil.parseIntClamped(bm.group(1), 0, 0, 10000) + ZoyaSafeUtil.parseIntClamped(bm.group(3), 0, 0, 10000)) / 2;
            int cy = (ZoyaSafeUtil.parseIntClamped(bm.group(2), 0, 0, 10000) + ZoyaSafeUtil.parseIntClamped(bm.group(4), 0, 0, 10000)) / 2;
            if (txt.equals(q) || desc.equals(q)) {
                return hardwareTap(cx, cy);
            }
            if (bestX < 0 && (txt.contains(q) || desc.contains(q))) {
                bestX = cx;
                bestY = cy;
            }
        }
        return bestX >= 0 && hardwareTap(bestX, bestY);
    }

    static boolean hardwareTypeText(String text, boolean pressEnter) {
        if (!isReady() || text == null || text.isEmpty()) return false;
        String safe = text.replace("\\", "\\\\").replace("'", "").replace("\"", "").replace(";", "").replace("|", "").replace("&", "").replace("`", "").replace("$", "").replace(" ", "%s");
        if (safe.isEmpty()) return false;
        String cmd = pressEnter ? ("input text " + safe + " && input keyevent 66") : ("input text " + safe);
        return execShell(cmd, 3500L).ok;
    }

    static String executeAction(Context ctx, AbuzarVault vault, String action, String target) {
        String a = action == null ? "" : action.trim().toLowerCase(Locale.ROOT);
        if (a.isEmpty() || a.equals("status")) return statusSummary(ctx);
        if (a.contains("unlock")) return unlockPhone(vault);
        if (a.contains("shutdown") || a.contains("power_off") || a.contains("poweroff") || a.contains("switch_off")) return shutdownPhone(vault);
        if (a.contains("reboot") || a.contains("restart")) return rebootPhone(vault);
        if (a.contains("sleep") || a.contains("lock")) return sleepPhone();
        if (a.equals("wifi_on")) return toggleRadio("wifi", true);
        if (a.equals("wifi_off")) return toggleRadio("wifi", false);
        if (a.equals("bluetooth_on") || a.equals("bt_on")) return toggleRadio("bluetooth", true);
        if (a.equals("bluetooth_off") || a.equals("bt_off")) return toggleRadio("bluetooth", false);
        if (a.equals("data_on")) return toggleRadio("data", true);
        if (a.equals("data_off")) return toggleRadio("data", false);
        if (a.contains("tap_xy") && target != null) {
            String[] xy = target.replaceAll("[^0-9.,]", "").split(",");
            if (xy.length >= 2) {
                try {
                    boolean ok = hardwareTap(Float.parseFloat(xy[0].trim()), Float.parseFloat(xy[1].trim()));
                    return ok ? ("Shizuku hardware tap (" + target + ") done.") : "Shizuku hardware tap fail.";
                } catch (Exception ignored) {}
            }
            return "Valid x,y coordinate dein.";
        }
        if (a.contains("type") && target != null) {
            return hardwareTypeText(target, false) ? "Shizuku hardware text typed." : "Shizuku hardware type fail.";
        }
        if (a.equals("shell")) {
            if (vault != null && vault.isPublicUserMode()) {
                return "Raw shell commands sirf Owner Private Mode mein allowed hain.";
            }
            String cmd = target == null ? "" : target.trim();
            if (cmd.isEmpty()) return "Shell command empty hai.";
            ZoyaPhoneSafetyEngine.Verdict sv = ZoyaPhoneSafetyEngine.evaluatePhoneAction("shell", cmd);
            if (sv.isBlocked()) {
                return sv.reason();
            }
            ExecResult r = execShell(cmd, 6000L);
            return r.ok ? (r.output.isEmpty() ? "Shell command done." : r.output) : ("Shell error (" + r.code + "): " + r.output);
        }
        return statusSummary(ctx);
    }
}
