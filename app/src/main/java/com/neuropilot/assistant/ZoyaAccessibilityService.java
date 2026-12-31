package com.neuropilot.assistant;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ZoyaAccessibilityService extends AccessibilityService {
    private static volatile ZoyaAccessibilityService instance;
    private static volatile long waAutoSendUntilMs = 0L;
    private static volatile boolean waClickScheduled = false;
    private static volatile String pendingWaTypeText = null;
    private static volatile String pendingWaFileRecipient = "";
    private static volatile String pendingWaFileCaption = "";
    private static volatile long waFileForwardUntilMs = 0L;
    private static volatile int waFileStage = 0;
    private static volatile long ytAutoPlayUntilMs = 0L;
    private static volatile boolean ytPlayScheduled = false;
    private static volatile int ytAutoPlayAttempts = 0;
    private static volatile long ytAdSkipUntilMs = 0L;
    private static volatile String pendingSettingLabel = "";
    private static volatile String pendingSettingDesired = "toggle";
    private static volatile String pendingSettingSearch = "";
    private static volatile int pendingSettingStage = 0;
    private static volatile String[] pendingSettingPath = new String[0];
    private static volatile int pendingSettingPathIdx = 0;
    private static volatile int pendingSettingScrolls = 0;
    private static volatile String pendingSettingValueChoice = "";
    private static volatile String pendingAiPromptText = "";
    private static volatile long aiPromptUntilMs = 0L;
    private static volatile String pendingYtQuery = "";
    private static volatile boolean pendingYtPreferLong = true;
    private static volatile boolean pendingYtAllowShorts = false;
    private static volatile int pendingYtStage = 0;
    private static volatile String pendingFilesSong = "";
    private static volatile long filesAudioUntilMs = 0L;
    private static volatile int filesAudioStage = 0;
    private static volatile boolean ytAdSkipScheduled = false;
    private static volatile long settingsToggleUntilMs = 0L;
    private static volatile boolean settingsToggleScheduled = false;
    private static volatile long castSelectUntilMs = 0L;
    private static volatile boolean castSelectScheduled = false;
    private static volatile String castTargetTvName = "";
    private static volatile long upiAssistUntilMs = 0L;
    private static volatile boolean upiAssistScheduled = false;
    private static volatile String upiTarget = "";
    private static volatile String upiAmount = "";
    private static volatile String upiPin = "";
    private static volatile boolean upiDirectUri = false;
    private static volatile int upiStage = 0;
    private static volatile long appInfoAutoUntilMs = 0L;
    private static volatile boolean appInfoAutoScheduled = false;
    private static volatile String appInfoWantAction = "";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService uiExec = java.util.concurrent.Executors.newSingleThreadExecutor();

    static boolean isConnected() {
        return instance != null;
    }

    static void armWhatsAppAutoSend(long windowMs) {
        waAutoSendUntilMs = SystemClock.elapsedRealtime() + Math.max(3000L, windowMs);
        waClickScheduled = false;
        ZoyaAccessibilityService svc = instance;
        if (svc != null) {
            svc.main.postDelayed(() -> svc.pollWhatsAppAutoSendIfArmed(), 260L);
        }
    }

    static void armWhatsAppTypeAndSend(String text, long windowMs) {
        pendingWaTypeText = text;
        waAutoSendUntilMs = SystemClock.elapsedRealtime() + Math.max(3000L, windowMs);
        waClickScheduled = false;
        ZoyaAccessibilityService svc = instance;
        if (svc != null) {
            svc.main.postDelayed(() -> svc.pollWhatsAppAutoSendIfArmed(), 260L);
        }
    }

    static void disarmWhatsAppAutoSend() {
        waAutoSendUntilMs = 0L;
        waClickScheduled = false;
        pendingWaTypeText = null;
    }

    static void armWhatsAppFileForward(String recipientName, String caption, long windowMs) {
        pendingWaFileRecipient = recipientName == null ? "" : recipientName.trim();
        pendingWaFileCaption = caption == null ? "" : caption.trim();
        waFileStage = 0;
        waFileForwardUntilMs = SystemClock.elapsedRealtime() + Math.max(6000L, windowMs);
        ZoyaAccessibilityService svc = instance;
        if (svc != null) {
            svc.main.postDelayed(() -> svc.pollWhatsAppFileForwardIfArmed(), 320L);
        }
    }

    private void pollWhatsAppFileForwardIfArmed() {
        long now = SystemClock.elapsedRealtime();
        if (now > waFileForwardUntilMs || pendingWaFileRecipient.isEmpty()) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            main.postDelayed(this::pollWhatsAppFileForwardIfArmed, 900L);
            return;
        }
        try {
            String pkg = root.getPackageName() == null ? "" : root.getPackageName().toString();
            if ("com.whatsapp".equals(pkg) || "com.whatsapp.w4b".equals(pkg)) {
                if (waFileStage == 0) {
                    // Stage 0: Tap Search icon or find recipient directly in WhatsApp "Send to..." picker
                    AccessibilityNodeInfo hit = findNodeByQueryRecursive(root, new String[]{pendingWaFileRecipient}, false);
                    if (hit != null && hit.isVisibleToUser()) {
                        if (clickOrGestureTapNode(hit)) {
                            waFileStage = 2;
                            main.postDelayed(this::pollWhatsAppFileForwardIfArmed, 900L);
                            return;
                        }
                    }
                    AccessibilityNodeInfo searchBtn = findFirstByViewId(root, pkg + ":id/menuitem_search");
                    if (searchBtn == null) searchBtn = findNodeByQueryRecursive(root, new String[]{"search", "खोजें"}, true);
                    if (searchBtn != null && searchBtn.isVisibleToUser() && clickOrGestureTapNode(searchBtn)) {
                        waFileStage = 1;
                        main.postDelayed(this::pollWhatsAppFileForwardIfArmed, 750L);
                        return;
                    }
                } else if (waFileStage == 1) {
                    // Stage 1: Type recipient name into search bar
                    AccessibilityNodeInfo srcInput = findFirstByViewId(root, pkg + ":id/search_src_text");
                    if (srcInput != null) {
                        Bundle b = new Bundle();
                        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, pendingWaFileRecipient);
                        srcInput.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
                        waFileStage = 15;
                        main.postDelayed(this::pollWhatsAppFileForwardIfArmed, 950L);
                        return;
                    }
                } else if (waFileStage == 15) {
                    // Stage 1.5: Tap matching contact row
                    AccessibilityNodeInfo hit = findNodeByQueryRecursive(root, new String[]{pendingWaFileRecipient}, false);
                    if (hit != null && hit.isVisibleToUser() && clickOrGestureTapNode(hit)) {
                        waFileStage = 2;
                        main.postDelayed(this::pollWhatsAppFileForwardIfArmed, 900L);
                        return;
                    }
                } else if (waFileStage == 2) {
                    // Stage 2: Tap Send / Forward arrow in contact picker or media preview screen
                    AccessibilityNodeInfo sendBtn = findWhatsAppSendNode(root, pkg);
                    if (sendBtn != null && sendBtn.isVisibleToUser() && clickOrGestureTapNode(sendBtn)) {
                        waFileStage = 3;
                        main.postDelayed(this::pollWhatsAppFileForwardIfArmed, 1000L);
                        return;
                    }
                } else if (waFileStage == 3) {
                    // Stage 3: Final Send tap on preview screen if WhatsApp opens caption preview
                    AccessibilityNodeInfo sendBtn = findWhatsAppSendNode(root, pkg);
                    if (sendBtn != null && sendBtn.isVisibleToUser() && clickOrGestureTapNode(sendBtn)) {
                        waFileForwardUntilMs = 0L;
                        pendingWaFileRecipient = "";
                        AbuzarBus.log("sys", "✅ Phone file WhatsApp par automatically send ho gayi!");
                        return;
                    }
                    // If no second send button appeared after 2s, assume already sent
                    waFileForwardUntilMs = 0L;
                    pendingWaFileRecipient = "";
                    return;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            try { root.recycle(); } catch (Exception ignored) {}
        }
        if (SystemClock.elapsedRealtime() < waFileForwardUntilMs) {
            main.postDelayed(this::pollWhatsAppFileForwardIfArmed, 950L);
        }
    }

    static void armCastAutoSelect(String tvName, long windowMs) {
        castTargetTvName = tvName == null ? "" : tvName.trim();
        castSelectUntilMs = SystemClock.elapsedRealtime() + Math.max(4000L, windowMs);
        castSelectScheduled = false;
    }

    static void armSettingSwitchToggle(long windowMs) {
        armSmartSettingAction("", "toggle", "", windowMs);
    }

    static void armOnePlusSettingPath(
        String[] pathSteps,
        String targetLabel,
        String desiredState,
        String valueChoice,
        String searchQuery,
        long windowMs
    ) {
        pendingSettingPath = pathSteps == null ? new String[0] : pathSteps;
        pendingSettingPathIdx = 0;
        pendingSettingScrolls = 0;
        pendingSettingValueChoice = valueChoice == null ? "" : valueChoice.trim();
        pendingSettingLabel = targetLabel == null ? "" : targetLabel.trim();
        pendingSettingDesired = (desiredState == null || desiredState.isBlank()) ? "open" : desiredState.trim().toLowerCase(Locale.ROOT);
        pendingSettingSearch = searchQuery == null ? "" : searchQuery.trim();
        pendingSettingStage = 0;
        settingsToggleUntilMs = SystemClock.elapsedRealtime() + Math.max(6000L, windowMs);
        settingsToggleScheduled = false;
        ZoyaAccessibilityService svc = instance;
        if (svc != null) {
            svc.main.postDelayed(() -> svc.pollSmartSettingIfArmed(), 650L);
        }
    }

    static void armAiPromptPasteAndSend(String promptText, long windowMs) {
        pendingAiPromptText = promptText == null ? "" : promptText.trim();
        aiPromptUntilMs = SystemClock.elapsedRealtime() + Math.max(5000L, windowMs);
        ZoyaAccessibilityService svc = instance;
        if (svc != null) {
            svc.main.postDelayed(() -> svc.pollAiPromptPasteIfArmed(), 1200L);
        }
    }

    static void armSmartSettingAction(String targetLabel, String desiredState, String searchQuery, long windowMs) {
        pendingSettingPath = new String[0];
        pendingSettingPathIdx = 0;
        pendingSettingScrolls = 0;
        pendingSettingValueChoice = "";
        pendingSettingLabel = targetLabel == null ? "" : targetLabel.trim();
        pendingSettingDesired = (desiredState == null || desiredState.isBlank()) ? "toggle" : desiredState.trim().toLowerCase(Locale.ROOT);
        pendingSettingSearch = searchQuery == null ? "" : searchQuery.trim();
        pendingSettingStage = 0;
        settingsToggleUntilMs = SystemClock.elapsedRealtime() + Math.max(4500L, windowMs);
        settingsToggleScheduled = false;
        ZoyaAccessibilityService svc = instance;
        if (svc != null) {
            svc.main.postDelayed(() -> svc.pollSmartSettingIfArmed(), 650L);
        }
    }

    static void armGoogleFilesAudioPlay(String songQuery, long windowMs) {
        pendingFilesSong = songQuery == null ? "" : songQuery.trim();
        filesAudioStage = 0;
        filesAudioUntilMs = SystemClock.elapsedRealtime() + Math.max(6000L, windowMs);
        ZoyaAccessibilityService svc = instance;
        if (svc != null) {
            svc.main.postDelayed(() -> svc.pollGoogleFilesAudioIfArmed(), 850L);
        }
    }

    static void armUpiAssistedFlow(String target, String amount, String pin, boolean directUri, long windowMs) {
        upiTarget = "";
        upiAmount = "";
        upiPin = "";
        upiDirectUri = false;
        upiStage = 0;
        upiAssistUntilMs = 0L;
        upiAssistScheduled = false;
    }

    static void armAppInfoAutoAction(String actionLabel, long windowMs) {
        appInfoWantAction = actionLabel == null ? "enable" : actionLabel.trim().toLowerCase(Locale.ROOT);
        appInfoAutoUntilMs = SystemClock.elapsedRealtime() + Math.max(4000L, windowMs);
        appInfoAutoScheduled = false;
    }

    static void armYouTubeAutoPlay(long windowMs) {
        armYouTubeSearchAndPlay("", true, false, windowMs);
    }

    static void armYouTubeSearchAndPlay(String query, boolean preferLong, boolean allowShorts, long windowMs) {
        pendingYtQuery = query == null ? "" : query.trim();
        pendingYtPreferLong = preferLong;
        pendingYtAllowShorts = allowShorts;
        pendingYtStage = 0;
        ytAutoPlayUntilMs = SystemClock.elapsedRealtime() + Math.max(6000L, windowMs);
        ytAutoPlayAttempts = 0;
        ytPlayScheduled = false;
        ZoyaAccessibilityService svc = instance;
        if (svc != null) {
            svc.main.postDelayed(() -> svc.pollYouTubeSearchAndPlayIfArmed(), 800L);
        }
    }

    static void armYouTubeAdSkip(long windowMs) {
        ytAdSkipUntilMs = SystemClock.elapsedRealtime() + Math.max(5000L, windowMs);
        ytAdSkipScheduled = false;
        ZoyaAccessibilityService svc = instance;
        if (svc != null) {
            svc.main.postDelayed(() -> svc.pollYouTubeAdSkipIfArmed(), 1200L);
        }
    }

    @Override
    protected void onServiceConnected() {
        try {
            super.onServiceConnected();
            instance = this;
            new AbuzarVault(this).setAccessibilityEverEnabled(true);
            AbuzarBus.log("sys", "✅ Zoya Android Control (Accessibility) connected.");
        } catch (Throwable ignored) {}
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        main.removeCallbacksAndMessages(null);
        uiExec.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        try {
            long now = SystemClock.elapsedRealtime();
            CharSequence pkgCs = event.getPackageName();
            String pkg = pkgCs == null ? "" : pkgCs.toString();
            if (!pkg.isEmpty()) ZoyaFocusGuardian.onForegroundPackageChanged(pkg);

            if (now <= waAutoSendUntilMs && ("com.whatsapp".equals(pkg) || "com.whatsapp.w4b".equals(pkg))) {
                if (!waClickScheduled) {
                    waClickScheduled = true;
                    main.postDelayed(() -> attemptWhatsAppSend(pkg), 180L);
                }
            }

            if (now <= castSelectUntilMs && !castTargetTvName.isEmpty() && (pkg.contains("settings") || pkg.contains("systemui") || pkg.contains("cast"))) {
                if (!castSelectScheduled) {
                    castSelectScheduled = true;
                    main.postDelayed(this::attemptCastAutoSelect, 350L);
                }
            }

            if (now <= settingsToggleUntilMs && pkg.contains("settings")) {
                if (!settingsToggleScheduled) {
                    settingsToggleScheduled = true;
                    main.postDelayed(this::attemptSettingSwitchToggle, 280L);
                }
            }

            if (now <= ytAutoPlayUntilMs && ("com.google.android.youtube".equals(pkg) || "com.google.android.apps.youtube.music".equals(pkg))) {
                if (!ytPlayScheduled) {
                    ytPlayScheduled = true;
                    main.postDelayed(() -> attemptYouTubeAutoPlay(pkg), 350L);
                }
            }

            if (now <= ytAdSkipUntilMs && "com.google.android.youtube".equals(pkg)) {
                if (!ytAdSkipScheduled) {
                    ytAdSkipScheduled = true;
                    main.postDelayed(this::attemptYouTubeAdSkip, 220L);
                }
            }

            if (now <= appInfoAutoUntilMs && !appInfoWantAction.isEmpty() && (pkg.contains("settings") || pkg.contains("packageinstaller"))) {
                if (!appInfoAutoScheduled) {
                    appInfoAutoScheduled = true;
                    main.postDelayed(() -> uiExec.execute(this::attemptAppInfoAutoAction), 280L);
                }
            }

            if (!pkg.isEmpty() && com.neuropilot.core.PaymentPolicy.isProtectedPaymentPackage(pkg)) {
                upiAssistUntilMs = 0L;
                upiAssistScheduled = false;
                ZoyaScreenVisionService.markProtectedScreen("Protected payment app active: " + pkg);
            }
        } catch (Throwable ignored) {}
    }

    private void attemptUpiAssistStep(String pkg) {
        upiAssistScheduled = false;
        if (SystemClock.elapsedRealtime() > upiAssistUntilMs) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            if (upiStage == 0 && !upiDirectUri && !upiTarget.isEmpty()) {
                if (clickTextOnScreen("pay mobile number") || clickTextOnScreen("pay phone") || clickTextOnScreen("mobile number") || clickTextOnScreen("to mobile") || clickTextOnScreen("pay contacts") || clickTextOnScreen("pay to") || clickTextOnScreen("send money")) {
                    upiStage = 1;
                    main.postDelayed(() -> uiExec.execute(() -> attemptUpiAssistStep(pkg)), 1050L);
                    return;
                }
                if (typeTextIntoActiveField(upiTarget, false)) {
                    upiStage = 2;
                    main.postDelayed(() -> uiExec.execute(() -> attemptUpiAssistStep(pkg)), 950L);
                    return;
                }
            } else if (upiStage == 1 && !upiTarget.isEmpty()) {
                if (typeTextIntoActiveField(upiTarget, false)) {
                    upiStage = 2;
                    main.postDelayed(() -> uiExec.execute(() -> attemptUpiAssistStep(pkg)), 1050L);
                    return;
                }
            } else if (upiStage == 2 && !upiAmount.isEmpty()) {
                if (clickTextOnScreen(upiTarget)) {
                    upiStage = 3;
                    main.postDelayed(() -> uiExec.execute(() -> attemptUpiAssistStep(pkg)), 950L);
                    return;
                }
                upiStage = 3;
            }
            if (upiDirectUri || upiStage >= 3) {
                if (!upiDirectUri && !upiAmount.isEmpty()) {
                    typeTextIntoActiveField(upiAmount, false);
                }
                if (clickTextOnScreen("pay ₹" + upiAmount) || clickTextOnScreen("pay now") || clickTextOnScreen("proceed to pay") || clickTextOnScreen("pay")) {
                    upiStage = 4;
                    if (!upiPin.isEmpty()) {
                        main.postDelayed(() -> uiExec.execute(this::attemptProtectedPinStep), 1300L);
                    } else {
                        upiAssistUntilMs = 0L;
                    }
                    return;
                }
                if (!upiPin.isEmpty() && upiStage >= 4) {
                    attemptProtectedPinStep();
                }
            }
        } catch (Exception ignored) {
        } finally {
            try { root.recycle(); } catch (Exception ignored) {}
        }
    }

    private void attemptProtectedPinStep() {
        upiPin = "";
        upiAssistUntilMs = 0L;
        AbuzarBus.log("sys", "Protected UPI authorization screen — complete authorization manually inside your UPI app.");
    }

    private void attemptAppInfoAutoAction() {
        appInfoAutoScheduled = false;
        if (SystemClock.elapsedRealtime() > appInfoAutoUntilMs || appInfoWantAction.isEmpty()) return;
        String target = appInfoWantAction;
        if (clickTextOnScreen(target)) {
            appInfoAutoUntilMs = 0L;
            AbuzarBus.log("sys", "⚡ Auto-clicked '" + target + "' on App Info screen!");
            if (target.contains("disable") || target.contains("force")) {
                main.postDelayed(() -> uiExec.execute(() -> {
                    if (!clickTextOnScreen("disable app")) {
                        if (!clickTextOnScreen("force stop")) clickTextOnScreen("ok");
                    }
                }), 650L);
            }
        }
    }

    private void attemptCastAutoSelect() {
        castSelectScheduled = false;
        if (SystemClock.elapsedRealtime() > castSelectUntilMs || castTargetTvName.isEmpty()) return;
        if (clickTextOnScreen(castTargetTvName)) {
            castSelectUntilMs = 0L;
            AbuzarBus.log("sys", "📡 Auto-selected TV for Wireless Cast: " + castTargetTvName);
        }
    }

    private void pollSmartSettingIfArmed() {
        if (SystemClock.elapsedRealtime() > settingsToggleUntilMs) return;
        attemptSettingSwitchToggle();
        if (SystemClock.elapsedRealtime() < settingsToggleUntilMs) {
            main.postDelayed(this::pollSmartSettingIfArmed, 720L);
        }
    }

    private void pollAiPromptPasteIfArmed() {
        if (SystemClock.elapsedRealtime() > aiPromptUntilMs || pendingAiPromptText.isEmpty()) return;
        AccessibilityNodeInfo root = pickBestPrimaryWindowRoot();
        if (root == null) {
            main.postDelayed(this::pollAiPromptPasteIfArmed, 800L);
            return;
        }
        try {
            String pkg = root.getPackageName() == null ? "" : root.getPackageName().toString().toLowerCase(Locale.ROOT);
            if (!pkg.contains("neuropilot")) {
                AccessibilityNodeInfo edit = findEditableNode(root);
                if (edit != null) {
                    clickOrGestureTapNode(edit);
                    Bundle b = new Bundle();
                    b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, pendingAiPromptText);
                    if (edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)) {
                        String sentTxt = pendingAiPromptText;
                        pendingAiPromptText = "";
                        aiPromptUntilMs = 0L;
                        main.postDelayed(() -> {
                            AccessibilityNodeInfo r2 = pickBestPrimaryWindowRoot();
                            if (r2 != null) {
                                try {
                                    AccessibilityNodeInfo sendBtn = findNodeByQueryRecursive(r2, new String[]{"send", "send prompt", "submit", "ask", "up arrow"}, false);
                                    if (sendBtn != null && !sendBtn.isEditable()) clickOrGestureTapNode(sendBtn);
                                } finally { try { r2.recycle(); } catch (Exception ignored) {} }
                            }
                        }, 550L);
                        AbuzarBus.log("sys", "✨ AI App mein prompt auto-paste & send kar diya (" + sentTxt.length() + " chars).");
                        return;
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            try { root.recycle(); } catch (Exception ignored) {}
        }
        if (SystemClock.elapsedRealtime() < aiPromptUntilMs) {
            main.postDelayed(this::pollAiPromptPasteIfArmed, 850L);
        }
    }

    private void attemptSettingSwitchToggle() {
        settingsToggleScheduled = false;
        if (SystemClock.elapsedRealtime() > settingsToggleUntilMs) return;
        AccessibilityNodeInfo root = pickBestPrimaryWindowRoot();
        if (root == null) return;
        try {
            String pkg = root.getPackageName() == null ? "" : root.getPackageName().toString().toLowerCase(Locale.ROOT);
            if (!pkg.contains("settings") && !pkg.contains("systemui") && !pkg.contains("telecom")
                && !pkg.contains("phone") && !pkg.contains("oplus") && !pkg.contains("oneplus") && !pkg.contains("wireless")) {
                return;
            }
            String want = pendingSettingDesired;
            String lbl = pendingSettingLabel;
            String valChoice = pendingSettingValueChoice;
            String searchQ = pendingSettingSearch;

            // STAGE A: If we used Settings Search bar -> type query (Stage 1) or click result (Stage 2)
            if (pendingSettingStage == 2 && !searchQ.isEmpty()) {
                AccessibilityNodeInfo hit = findNodeByQueryRecursive(root, new String[]{lbl.isEmpty() ? searchQ : lbl, searchQ}, false);
                if (hit != null && hit.isVisibleToUser() && !hit.isEditable()) {
                    if (!ZoyaOnePlusSettingsBrain.isForbiddenDangerousNode(collectNodeSubtreeText(hit, 2))
                        && clickOrGestureTapNode(hit)) {
                        pendingSettingStage = 3;
                        pendingSettingPathIdx = pendingSettingPath.length;
                        if ("open".equals(want) && valChoice.isEmpty()) {
                            settingsToggleUntilMs = 0L;
                            AbuzarBus.log("sys", "✅ OxygenOS Settings mein '" + searchQ + "' open kar diya hai.");
                        }
                        return;
                    }
                }
            }

            if (pendingSettingStage == 1 && !searchQ.isEmpty()) {
                AccessibilityNodeInfo edit = findEditableNode(root);
                if (edit != null) {
                    Bundle b = new Bundle();
                    b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, searchQ);
                    edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
                    pendingSettingStage = 2;
                    return;
                }
            }

            // STAGE B: Multi-Hop OxygenOS Breadcrumb Path Navigation (with Auto-Scroll!)
            if (pendingSettingPath != null && pendingSettingPathIdx < pendingSettingPath.length) {
                String hop = pendingSettingPath[pendingSettingPathIdx];
                if (hop != null && !hop.isBlank()) {
                    AccessibilityNodeInfo hopNode = findNodeByQueryRecursive(root, buildSettingAliases(hop), false);
                    if (hopNode != null && hopNode.isVisibleToUser() && !hopNode.isEditable()) {
                        if (ZoyaOnePlusSettingsBrain.isForbiddenDangerousNode(collectNodeSubtreeText(hopNode, 2))) {
                            settingsToggleUntilMs = 0L;
                            AbuzarBus.log("sys", "🛡️ Safety Shield: Dangerous setting click blocked (" + hop + ").");
                            return;
                        }
                        if (clickOrGestureTapNode(hopNode)) {
                            pendingSettingPathIdx++;
                            pendingSettingScrolls = 0;
                            AbuzarBus.log("sys", "🧭 Settings step " + pendingSettingPathIdx + "/" + pendingSettingPath.length + ": " + hop);
                            if (pendingSettingPathIdx >= pendingSettingPath.length && "open".equals(want) && valChoice.isEmpty() && lbl.isEmpty()) {
                                settingsToggleUntilMs = 0L;
                            }
                            return;
                        }
                    }
                    // Not visible yet -> scroll down up to 3 times on OnePlus 11R Settings list!
                    if (pendingSettingScrolls < 3) {
                        pendingSettingScrolls++;
                        performSwipe("up");
                        return;
                    }
                    // Still not found -> jump straight to OxygenOS Settings Search Bar!
                    if (!searchQ.isEmpty()) {
                        AccessibilityNodeInfo searchBtn = findNodeByQueryRecursive(root, new String[]{"search settings", "search", "खोजें"}, true);
                        if (searchBtn != null && searchBtn.isVisibleToUser() && clickOrGestureTapNode(searchBtn)) {
                            pendingSettingStage = 1;
                            pendingSettingScrolls = 0;
                            return;
                        }
                    }
                }
                pendingSettingPathIdx++;
            }

            // STAGE C: Radio / Value Choice Selection (e.g. 120Hz High, 60Hz Standard, 2 minutes, Vivid, 5G, Gestures)
            if (!valChoice.isEmpty()) {
                AccessibilityNodeInfo choiceNode = findNodeByQueryRecursive(root, new String[]{valChoice}, false);
                if (choiceNode != null && choiceNode.isVisibleToUser() && !choiceNode.isEditable()) {
                    if (!ZoyaOnePlusSettingsBrain.isForbiddenDangerousNode(collectNodeSubtreeText(choiceNode, 2))
                        && clickOrGestureTapNode(choiceNode)) {
                        settingsToggleUntilMs = 0L;
                        AbuzarBus.log("sys", "✅ OnePlus Setting value '" + valChoice + "' select kar diya hai!");
                        return;
                    }
                }
                if (pendingSettingScrolls < 2) {
                    pendingSettingScrolls++;
                    performSwipe("up");
                    return;
                }
            }

            // STAGE D: Pure "open" target row
            if ("open".equals(want) && !lbl.isEmpty()) {
                AccessibilityNodeInfo rowHit = findNodeByQueryRecursive(root, buildSettingAliases(lbl), false);
                if (rowHit != null && rowHit.isVisibleToUser() && !rowHit.isEditable()) {
                    if (!ZoyaOnePlusSettingsBrain.isForbiddenDangerousNode(collectNodeSubtreeText(rowHit, 2))
                        && clickOrGestureTapNode(rowHit)) {
                        settingsToggleUntilMs = 0L;
                        AbuzarBus.log("sys", "✅ Settings option '" + lbl + "' open kar diya hai.");
                        return;
                    }
                }
            }

            // STAGE E: State-Aware Switch Toggle (Checks [SWITCH:ON] vs [SWITCH:OFF] before tapping!)
            if ("on".equals(want) || "off".equals(want) || "toggle".equals(want)) {
                AccessibilityNodeInfo sw = !lbl.isEmpty() ? findLabeledSwitchNode(root, buildSettingAliases(lbl)) : null;
                if (sw == null && (lbl.isEmpty() || pendingSettingStage >= 3 || isDedicatedSettingPage(root, lbl))) {
                    sw = findPrimarySwitchNode(root);
                }
                if (sw != null) {
                    if (ZoyaOnePlusSettingsBrain.isForbiddenDangerousNode(collectNodeSubtreeText(sw, 2))) {
                        settingsToggleUntilMs = 0L;
                        AbuzarBus.log("sys", "🛡️ Safety Shield: Blocked dangerous switch.");
                        return;
                    }
                    boolean currentlyOn = sw.isChecked();
                    if ("on".equals(want) && currentlyOn) {
                        settingsToggleUntilMs = 0L;
                        AbuzarBus.log("sys", "✅ " + (lbl.isEmpty() ? "Setting" : lbl) + " pehle se ON hai.");
                        return;
                    }
                    if ("off".equals(want) && !currentlyOn) {
                        settingsToggleUntilMs = 0L;
                        AbuzarBus.log("sys", "✅ " + (lbl.isEmpty() ? "Setting" : lbl) + " pehle se OFF hai.");
                        return;
                    }
                    if (clickOrGestureTapNode(sw)) {
                        settingsToggleUntilMs = 0L;
                        String stateMsg = "on".equals(want) ? "ON" : ("off".equals(want) ? "OFF" : (currentlyOn ? "OFF" : "ON"));
                        AbuzarBus.log("sys", "⚡ OnePlus 11R: " + (lbl.isEmpty() ? "Setting" : lbl) + " automatically " + stateMsg + " kar diya hai!");
                        return;
                    }
                }
                // Switch below the fold -> scroll down once or use Settings Search!
                if (pendingSettingScrolls < 2 && !lbl.isEmpty()) {
                    pendingSettingScrolls++;
                    performSwipe("up");
                    return;
                }
            }

            // STAGE F: Final Search fallback if direct screen didn't show the item
            if (!lbl.isEmpty() && pendingSettingStage == 0) {
                AccessibilityNodeInfo rowHit = findNodeByQueryRecursive(root, buildSettingAliases(lbl), false);
                if (rowHit != null && rowHit.isVisibleToUser() && !rowHit.isEditable()) {
                    if (!ZoyaOnePlusSettingsBrain.isForbiddenDangerousNode(collectNodeSubtreeText(rowHit, 2))
                        && clickOrGestureTapNode(rowHit)) {
                        pendingSettingStage = 3;
                        return;
                    }
                }
                if (!searchQ.isEmpty()) {
                    AccessibilityNodeInfo searchBtn = findNodeByQueryRecursive(root, new String[]{"search settings", "search", "खोजें"}, true);
                    if (searchBtn != null && searchBtn.isVisibleToUser() && clickOrGestureTapNode(searchBtn)) {
                        pendingSettingStage = 1;
                        return;
                    }
                }
            }
        } catch (Exception ignored) {
        } finally {
            try { root.recycle(); } catch (Exception ignored) {}
        }
    }

    private AccessibilityNodeInfo findEditableNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isVisibleToUser() && node.isEditable()) return node;
        int c = node.getChildCount();
        for (int i = 0; i < c; i++) {
            AccessibilityNodeInfo hit = findEditableNode(node.getChild(i));
            if (hit != null) return hit;
        }
        return null;
    }

    private static String[] buildSettingAliases(String lbl) {
        String low = lbl.toLowerCase(Locale.ROOT);
        if (low.contains("bluetooth")) return new String[]{"use bluetooth", "bluetooth"};
        if (low.contains("wi-fi") || low.contains("wifi")) return new String[]{"use wi-fi", "wi-fi", "wifi"};
        if (low.contains("airplane") || low.contains("flight")) return new String[]{"airplane mode", "flight mode", "aeroplane mode"};
        if (low.contains("hotspot")) return new String[]{"personal hotspot", "wi-fi hotspot", "portable hotspot", "hotspot"};
        if (low.contains("mobile data") || low.equals("data")) return new String[]{"mobile data", "cellular data", "data"};
        if (low.contains("sim 1") || low.contains("sim1")) return new String[]{"sim 1", "sim1", "enable", "use sim"};
        if (low.contains("sim 2") || low.contains("sim2")) return new String[]{"sim 2", "sim2", "enable", "use sim"};
        if (low.contains("sim")) return new String[]{"sim", "mobile network", "sim card", "use sim", "enable"};
        if (low.contains("dark")) return new String[]{"dark mode", "dark theme", "dark"};
        if (low.contains("rotate")) return new String[]{"auto-rotate", "auto rotate", "screen rotation", "rotate"};
        if (low.contains("font")) return new String[]{"font size", "font & display", "display size and text", "font"};
        if (low.contains("wallpaper")) return new String[]{"wallpaper", "wallpapers", "wallpaper & style"};
        if (low.contains("location") || low.contains("gps")) return new String[]{"use location", "location"};
        if (low.contains("battery")) return new String[]{"battery saver", "power saving mode", "use battery saver", "power saving"};
        if (low.contains("nfc")) return new String[]{"use nfc", "nfc"};
        if (low.contains("dnd") || low.contains("disturb")) return new String[]{"do not disturb", "turn on now", "turn off now"};
        if (low.contains("eye comfort")) return new String[]{"eye comfort", "night light", "bedtime mode"};
        if (low.contains("always-on") || low.contains("aod")) return new String[]{"always-on display", "always on display"};
        if (low.contains("refresh rate")) return new String[]{"screen refresh rate", "refresh rate"};
        if (low.contains("high performance")) return new String[]{"high performance mode", "performance mode"};
        if (low.contains("80%")) return new String[]{"stop charging at 80%", "charging limit", "wise charging", "optimized night charging"};
        if (low.contains("otg")) return new String[]{"otg connection", "otg"};
        if (low.contains("sidebar")) return new String[]{"smart sidebar", "sidebar"};
        if (low.contains("network speed")) return new String[]{"real-time network speed", "network speed"};
        if (low.contains("battery percentage")) return new String[]{"battery percentage", "show battery percentage"};
        if (low.contains("one-handed")) return new String[]{"one-handed mode", "one handed mode"};
        if (low.contains("ram expansion")) return new String[]{"ram expansion", "ram"};
        if (low.contains("double-tap")) return new String[]{"double-tap to wake", "double tap to wake", "double-tap to lock"};
        if (low.contains("raise to wake")) return new String[]{"raise to wake", "lift to wake"};
        if (low.contains("pocket")) return new String[]{"pocket mistouch prevention", "pocket mode"};
        return new String[]{lbl};
    }

    private boolean isDedicatedSettingPage(AccessibilityNodeInfo root, String lbl) {
        String low = lbl.toLowerCase(Locale.ROOT);
        return low.contains("bluetooth") || low.contains("wifi") || low.contains("wi-fi") || low.contains("location") || low.contains("nfc");
    }

    private AccessibilityNodeInfo findLabeledSwitchNode(AccessibilityNodeInfo node, String[] aliases) {
        if (node == null) return null;
        if (node.isVisibleToUser()) {
            String rowText = collectNodeSubtreeText(node, 2).toLowerCase(Locale.ROOT);
            boolean matched = false;
            for (String al : aliases) {
                if (!al.isEmpty() && rowText.contains(al.toLowerCase(Locale.ROOT))) {
                    matched = true;
                    break;
                }
            }
            if (matched) {
                AccessibilityNodeInfo innerSw = findPrimarySwitchNode(node);
                if (innerSw != null) return innerSw;
            }
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo found = findLabeledSwitchNode(node.getChild(i), aliases);
            if (found != null) return found;
        }
        return null;
    }

    private AccessibilityNodeInfo findPrimarySwitchNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isVisibleToUser() && node.isEnabled()) {
            CharSequence cls = node.getClassName();
            String c = cls == null ? "" : cls.toString().toLowerCase(Locale.ROOT);
            if (node.isCheckable() || c.contains("switch") || c.contains("toggle") || c.contains("checkbox")) {
                return node;
            }
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo found = findPrimarySwitchNode(node.getChild(i));
            if (found != null) return found;
        }
        return null;
    }

    private void pollGoogleFilesAudioIfArmed() {
        if (SystemClock.elapsedRealtime() > filesAudioUntilMs) return;
        AccessibilityNodeInfo root = pickBestPrimaryWindowRoot();
        if (root == null) {
            main.postDelayed(this::pollGoogleFilesAudioIfArmed, 750L);
            return;
        }
        try {
            String pkg = root.getPackageName() == null ? "" : root.getPackageName().toString().toLowerCase(Locale.ROOT);
            if (pkg.contains("files") || pkg.contains("filemanager") || pkg.contains("myfiles") || pkg.contains("documentsui")) {
                if (filesAudioStage == 0) {
                    AccessibilityNodeInfo audioTab = findNodeByQueryRecursive(root, new String[]{"audio", "music", "ऑडियो", "संगीत"}, false);
                    if (audioTab != null && audioTab.isVisibleToUser() && clickOrGestureTapNode(audioTab)) {
                        filesAudioStage = 1;
                        AbuzarBus.log("sys", "🎵 Google Files -> Audio open kar diya hai…");
                        main.postDelayed(this::pollGoogleFilesAudioIfArmed, 850L);
                        return;
                    }
                } else if (filesAudioStage == 1) {
                    if (!pendingFilesSong.isEmpty()) {
                        AccessibilityNodeInfo songNode = findNodeByQueryRecursive(root, new String[]{pendingFilesSong}, false);
                        if (songNode != null && songNode.isVisibleToUser() && clickOrGestureTapNode(songNode)) {
                            filesAudioUntilMs = 0L;
                            AbuzarBus.log("sys", "▶️ Google Files Audio se '" + pendingFilesSong + "' play kar diya hai!");
                            return;
                        }
                        AccessibilityNodeInfo searchBtn = findNodeByQueryRecursive(root, new String[]{"search", "खोजें"}, true);
                        if (searchBtn != null && searchBtn.isVisibleToUser() && clickOrGestureTapNode(searchBtn)) {
                            filesAudioStage = 2;
                            main.postDelayed(this::pollGoogleFilesAudioIfArmed, 650L);
                            return;
                        }
                    }
                    AccessibilityNodeInfo firstTrack = findFirstAudioTrackNode(root);
                    if (firstTrack != null && clickOrGestureTapNode(firstTrack)) {
                        filesAudioUntilMs = 0L;
                        AbuzarBus.log("sys", "▶️ Google Files Audio se song play kar diya hai!");
                        return;
                    }
                } else if (filesAudioStage == 2) {
                    AccessibilityNodeInfo edit = findEditableNode(root);
                    if (edit != null) {
                        Bundle b = new Bundle();
                        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, pendingFilesSong);
                        edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
                        filesAudioStage = 3;
                        main.postDelayed(this::pollGoogleFilesAudioIfArmed, 850L);
                        return;
                    }
                } else if (filesAudioStage == 3) {
                    AccessibilityNodeInfo songNode = findNodeByQueryRecursive(root, new String[]{pendingFilesSong}, false);
                    if (songNode == null) songNode = findFirstAudioTrackNode(root);
                    if (songNode != null && !songNode.isEditable() && clickOrGestureTapNode(songNode)) {
                        filesAudioUntilMs = 0L;
                        AbuzarBus.log("sys", "▶️ Google Files se '" + pendingFilesSong + "' play kar diya hai!");
                        return;
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            try { root.recycle(); } catch (Exception ignored) {}
        }
        if (SystemClock.elapsedRealtime() < filesAudioUntilMs) {
            main.postDelayed(this::pollGoogleFilesAudioIfArmed, 800L);
        }
    }

    private AccessibilityNodeInfo findFirstAudioTrackNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isVisibleToUser() && node.isClickable()) {
            String t = collectNodeSubtreeText(node, 2).toLowerCase(Locale.ROOT);
            if (t.contains(".mp3") || t.contains(".m4a") || t.contains(".wav") || t.contains(".aac") || t.contains(".ogg")
                || t.contains(" mb") || t.contains(" kb")) {
                if (!t.contains("browse") && !t.contains("clean") && !t.contains("audio")) {
                    return node;
                }
            }
        }
        int c = node.getChildCount();
        for (int i = 0; i < c; i++) {
            AccessibilityNodeInfo hit = findFirstAudioTrackNode(node.getChild(i));
            if (hit != null) return hit;
        }
        return null;
    }

    private static String collectNodeSubtreeText(AccessibilityNodeInfo node, int maxDepth) {
        if (node == null || maxDepth < 0) return "";
        StringBuilder sb = new StringBuilder();
        CharSequence tx = node.getText();
        CharSequence cd = node.getContentDescription();
        if (tx != null && tx.length() > 0) sb.append(tx).append(' ');
        if (cd != null && cd.length() > 0) sb.append(cd).append(' ');
        if (maxDepth > 0) {
            int c = Math.min(12, node.getChildCount());
            for (int i = 0; i < c; i++) {
                String childTxt = collectNodeSubtreeText(node.getChild(i), maxDepth - 1);
                if (!childTxt.isEmpty()) sb.append(childTxt).append(' ');
            }
        }
        return sb.toString().replaceAll("\\s+", " ").trim();
    }

    private void pollYouTubeAdSkipIfArmed() {
        long now = SystemClock.elapsedRealtime();
        if (now > ytAdSkipUntilMs) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        String pkg = (root != null && root.getPackageName() != null) ? root.getPackageName().toString() : "";
        if (root != null) { try { root.recycle(); } catch (Exception ignored) {} }
        if ("com.google.android.youtube".equals(pkg)) {
            attemptYouTubeAdSkip();
        }
        if (SystemClock.elapsedRealtime() < ytAdSkipUntilMs) {
            main.postDelayed(this::pollYouTubeAdSkipIfArmed, 1250L);
        }
    }

    private void pollWhatsAppAutoSendIfArmed() {
        long now = SystemClock.elapsedRealtime();
        if (now > waAutoSendUntilMs) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        String pkg = (root != null && root.getPackageName() != null) ? root.getPackageName().toString() : "";
        if (root != null) { try { root.recycle(); } catch (Exception ignored) {} }
        if ("com.whatsapp".equals(pkg) || "com.whatsapp.w4b".equals(pkg)) {
            attemptWhatsAppSend(pkg);
        }
        if (SystemClock.elapsedRealtime() < waAutoSendUntilMs) {
            main.postDelayed(this::pollWhatsAppAutoSendIfArmed, 1050L);
        }
    }

    private void attemptYouTubeAdSkip() {
        ytAdSkipScheduled = false;
        if (SystemClock.elapsedRealtime() > ytAdSkipUntilMs) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            String[] skipIds = {
                "com.google.android.youtube:id/skip_ad_button",
                "com.google.android.youtube:id/skip_ad_button_text",
                "com.google.android.youtube:id/skip_ad_button_container"
            };
            for (String id : skipIds) {
                AccessibilityNodeInfo btn = findFirstByViewId(root, id);
                if (btn != null && btn.isVisibleToUser() && btn.isEnabled()) {
                    Rect r = new Rect();
                    btn.getBoundsInScreen(r);
                    boolean ok = (r.width() > 10 && r.height() > 10)
                        ? dispatchTapInternal(r.exactCenterX(), r.exactCenterY())
                        : clickOrGestureTapNode(btn);
                    if (ok) {
                        ytAdSkipUntilMs = 0L;
                        AbuzarBus.log("sys", "⏭️ YouTube ad automatically skipped!");
                        return;
                    }
                }
            }
            AccessibilityNodeInfo txtSkip = findNodeByQueryRecursive(root, new String[]{"skip ad", "skip ads", "skip"}, true);
            if (txtSkip != null && txtSkip.isVisibleToUser() && txtSkip.isEnabled()) {
                Rect r = new Rect();
                txtSkip.getBoundsInScreen(r);
                boolean ok = (r.width() > 10 && r.height() > 10)
                    ? dispatchTapInternal(r.exactCenterX(), r.exactCenterY())
                    : clickOrGestureTapNode(txtSkip);
                if (ok) {
                    ytAdSkipUntilMs = 0L;
                    AbuzarBus.log("sys", "⏭️ YouTube ad automatically skipped!");
                    return;
                }
            }
        } catch (Exception ignored) {
        } finally {
            try { root.recycle(); } catch (Exception ignored) {}
        }
    }

    private void pollYouTubeSearchAndPlayIfArmed() {
        if (SystemClock.elapsedRealtime() > ytAutoPlayUntilMs) return;
        AccessibilityNodeInfo root = pickBestPrimaryWindowRoot();
        String pkg = (root != null && root.getPackageName() != null) ? root.getPackageName().toString() : "";
        if (root != null) { try { root.recycle(); } catch (Exception ignored) {} }
        if ("com.google.android.youtube".equals(pkg) || "com.google.android.apps.youtube.music".equals(pkg)) {
            attemptYouTubeAutoPlay(pkg);
        }
        if (SystemClock.elapsedRealtime() < ytAutoPlayUntilMs) {
            main.postDelayed(this::pollYouTubeSearchAndPlayIfArmed, 850L);
        }
    }

    private void attemptYouTubeAutoPlay(String pkg) {
        ytPlayScheduled = false;
        if (SystemClock.elapsedRealtime() > ytAutoPlayUntilMs) return;
        if (ytAutoPlayAttempts >= 7) {
            ytAutoPlayUntilMs = 0L;
            return;
        }
        ytAutoPlayAttempts++;
        AccessibilityNodeInfo root = pickBestPrimaryWindowRoot();
        if (root == null) return;
        try {
            if (findFirstByViewId(root, "com.google.android.youtube:id/player_view") != null
                || findFirstByViewId(root, "com.google.android.youtube:id/watch_player") != null) {
                ytAutoPlayUntilMs = 0L;
                attemptYouTubeAdSkip();
                return;
            }
            if (!pendingYtQuery.isEmpty() && pendingYtStage == 0) {
                AccessibilityNodeInfo searchBox = findFirstByViewId(root, "com.google.android.youtube:id/search_edit_text");
                if (searchBox != null && searchBox.isEditable()) {
                    Bundle b = new Bundle();
                    b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, pendingYtQuery);
                    searchBox.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
                    pendingYtStage = 1;
                    main.postDelayed(() -> {
                        AccessibilityNodeInfo r2 = pickBestPrimaryWindowRoot();
                        if (r2 != null) {
                            try {
                                AccessibilityNodeInfo sug = findNodeByQueryRecursive(r2, new String[]{pendingYtQuery}, false);
                                if (sug != null && !sug.isEditable()) clickOrGestureTapNode(sug);
                            } finally { try { r2.recycle(); } catch (Exception ignored) {} }
                        }
                    }, 500L);
                    return;
                }
            }

            DisplayMetrics dm = getResources().getDisplayMetrics();
            int screenH = Math.max(800, dm.heightPixels);
            int screenW = Math.max(400, dm.widthPixels);

            final AccessibilityNodeInfo[] bestHolder = new AccessibilityNodeInfo[1];
            final int[] bestScore = { Integer.MIN_VALUE };
            final String[] bestLabel = { "" };
            String[] qTokens = extractQueryTokens(pendingYtQuery);
            scoreYouTubeVideoNodes(root, screenW, screenH, qTokens, pendingYtPreferLong, pendingYtAllowShorts, bestHolder, bestScore, bestLabel);

            if (bestHolder[0] != null && bestScore[0] >= 15) {
                Rect r = new Rect();
                bestHolder[0].getBoundsInScreen(r);
                boolean tapped = (r.width() > 40 && r.height() > 40)
                    ? dispatchTapInternal(r.exactCenterX(), r.exactCenterY())
                    : clickOrGestureTapNode(bestHolder[0]);
                if (tapped) {
                    ytAutoPlayUntilMs = 0L;
                    AbuzarBus.log("sys", "▶️ YouTube exact long video selected: " + (bestLabel[0].length() > 70 ? bestLabel[0].substring(0, 70) + "…" : bestLabel[0]));
                    return;
                }
            }
            performSwipe("up");
        } catch (Exception ignored) {
        } finally {
            try { root.recycle(); } catch (Exception ignored) {}
        }
    }

    private static String[] extractQueryTokens(String q) {
        if (q == null || q.isBlank()) return new String[0];
        String clean = q.toLowerCase(Locale.ROOT)
            .replaceAll("\\b(youtube|yt|video|lecture|class|play|laga|lagao|chalao|open|kholo|ka|ki|ke|par|pe|mein|se|the|of|on|in|and|for|by|full)\\b", " ")
            .replaceAll("[^a-z0-9\\u0900-\\u097f]+", " ")
            .trim();
        if (clean.isEmpty()) return new String[0];
        List<String> out = new ArrayList<>();
        for (String w : clean.split("\\s+")) {
            if (w.length() >= 2) out.add(w);
        }
        return out.toArray(new String[0]);
    }

    private void scoreYouTubeVideoNodes(
        AccessibilityNodeInfo node,
        int sw,
        int sh,
        String[] qTokens,
        boolean preferLong,
        boolean allowShorts,
        AccessibilityNodeInfo[] bestHolder,
        int[] bestScore,
        String[] bestLabel
    ) {
        if (node == null) return;
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        boolean inContentBand = r.top >= (int) (sh * 0.13f) && r.bottom <= (int) (sh * 0.87f)
            && r.width() >= (int) (sw * 0.42f) && r.height() >= 85;
        if (inContentBand && node.isVisibleToUser()) {
            String combined = collectNodeSubtreeText(node, 2);
            String low = combined.toLowerCase(Locale.ROOT);
            boolean isAdOrUi = low.contains("sponsored") || low.contains("ad ·") || low.startsWith("ad ")
                || low.contains("install") || low.contains("free trial") || low.contains("search youtube")
                || low.contains("navigate up") || low.contains("filter") || low.contains("explore")
                || low.contains("subscriptions") || low.contains("more options") || combined.length() < 12;
            boolean isShort = low.contains("shorts") || low.contains("#short") || low.contains("reel")
                || (r.height() > r.width() * 1.18f && r.width() < sw * 0.65f);
            if (!isAdOrUi && (allowShorts || !isShort)) {
                boolean looksVideo = low.contains("play video") || low.contains("minute") || low.contains("hour")
                    || low.contains("views") || low.contains("ago") || low.matches(".*\\b\\d{1,2}:\\d{2}\\b.*");
                if (looksVideo) {
                    int score = 20;
                    if (r.width() >= (int) (sw * 0.72f)) score += 18;
                    if (low.contains("hour") || low.matches(".*\\b\\d+:\\d{2}:\\d{2}\\b.*")) {
                        score += preferLong ? 55 : 22;
                    } else if (low.contains("minutes") || low.contains("minute")) {
                        Matcher mm = Pattern.compile("\\b(\\d{1,3})\\s+minute").matcher(low);
                        if (mm.find()) {
                            int mins = ZoyaSafeUtil.parseIntClamped(mm.group(1), 5, 0, 999);
                            if (mins >= 15) score += preferLong ? 45 : 20;
                            else if (mins >= 4) score += 22;
                            else if (mins <= 1 && !allowShorts) score -= 50;
                        } else {
                            score += 15;
                        }
                    } else if (low.contains("seconds") && !low.contains("minute") && !low.contains("hour") && !allowShorts) {
                        score -= 65;
                    }
                    int hits = 0;
                    for (String tok : qTokens) {
                        if (low.contains(tok)) {
                            hits++;
                            score += 28;
                        }
                    }
                    if (qTokens.length > 0 && hits == 0) score -= 25;
                    if (score > bestScore[0]) {
                        bestScore[0] = score;
                        bestHolder[0] = node;
                        bestLabel[0] = combined;
                    }
                }
            }
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            scoreYouTubeVideoNodes(node.getChild(i), sw, sh, qTokens, preferLong, allowShorts, bestHolder, bestScore, bestLabel);
        }
    }

    private void attemptWhatsAppSend(String pkg) {
        waClickScheduled = false;
        if (SystemClock.elapsedRealtime() > waAutoSendUntilMs) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            if (pendingWaTypeText != null && !pendingWaTypeText.isEmpty()) {
                AccessibilityNodeInfo entry = findFirstByViewId(root, pkg + ":id/entry");
                if (entry != null) {
                    Bundle args = new Bundle();
                    args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, pendingWaTypeText);
                    entry.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
                    pendingWaTypeText = null;
                    waClickScheduled = true;
                    main.postDelayed(() -> attemptWhatsAppSend(pkg), 420L);
                    return;
                }
            }
            AccessibilityNodeInfo sendBtn = findWhatsAppSendNode(root, pkg);
            if (sendBtn != null) {
                boolean ok = clickOrGestureTapNode(sendBtn);
                if (ok) {
                    disarmWhatsAppAutoSend();
                    AbuzarBus.log("sys", "✅ WhatsApp message automatically sent!");
                }
            }
        } catch (Exception ignored) {
        } finally {
            try { root.recycle(); } catch (Exception ignored) {}
        }
    }

    private AccessibilityNodeInfo findFirstByViewId(AccessibilityNodeInfo root, String viewId) {
        List<AccessibilityNodeInfo> list = root.findAccessibilityNodeInfosByViewId(viewId);
        if (list != null && !list.isEmpty()) return list.get(0);
        return null;
    }

    private AccessibilityNodeInfo findWhatsAppSendNode(AccessibilityNodeInfo root, String pkg) {
        String[] ids = {pkg + ":id/send", "com.whatsapp:id/send", "com.whatsapp.w4b:id/send"};
        for (String id : ids) {
            List<AccessibilityNodeInfo> list = root.findAccessibilityNodeInfosByViewId(id);
            if (list != null) {
                for (AccessibilityNodeInfo n : list) {
                    if (n != null && n.isVisibleToUser() && n.isEnabled()) return n;
                }
            }
        }
        return findNodeByQueryRecursive(root, new String[]{"send", "भेजें", "bhejen"}, true);
    }

    private AccessibilityNodeInfo findNodeByQueryRecursive(AccessibilityNodeInfo node, String[] targets, boolean exactOnly) {
        if (node == null) return null;
        if (node.isVisibleToUser() && node.isEnabled()) {
            CharSequence cd = node.getContentDescription();
            CharSequence tx = node.getText();
            String s1 = cd == null ? "" : cd.toString().trim().toLowerCase(Locale.ROOT);
            String s2 = tx == null ? "" : tx.toString().trim().toLowerCase(Locale.ROOT);
            String s3 = node.getViewIdResourceName() == null ? "" : node.getViewIdResourceName().toLowerCase(Locale.ROOT);
            for (String t : targets) {
                if (t == null || t.isEmpty()) continue;
                if (exactOnly) {
                    if (s1.equals(t) || s2.equals(t)) return node;
                } else {
                    if (s1.equals(t) || s2.equals(t) || s1.contains(t) || s2.contains(t) || (t.length() >= 4 && s3.contains(t))) return node;
                }
            }
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo found = findNodeByQueryRecursive(node.getChild(i), targets, exactOnly);
            if (found != null) return found;
        }
        return null;
    }

    private AccessibilityNodeInfo findClickableInZone(AccessibilityNodeInfo node, String wantZone, int sw, int sh) {
        if (node == null) return null;
        if (node.isVisibleToUser() && node.isEnabled() && node.isClickable()) {
            Rect r = new Rect();
            node.getBoundsInScreen(r);
            if (r.width() > 8 && r.height() > 8 && wantZone.equals(zoneLabel(r.centerX(), r.centerY(), sw, sh))) {
                return node;
            }
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo found = findClickableInZone(node.getChild(i), wantZone, sw, sh);
            if (found != null) return found;
        }
        return null;
    }

    private boolean clickOrGestureTapNode(AccessibilityNodeInfo node) {
        if (node == null) return false;
        CharSequence npkg = node.getPackageName();
        String pkgLow = npkg == null ? "" : npkg.toString().toLowerCase(Locale.ROOT);
        boolean preferPhysicalTouch = pkgLow.equals("com.google.android.youtube")
            || pkgLow.contains("chrome") || pkgLow.contains("browser") || pkgLow.contains("brave")
            || pkgLow.contains("firefox") || pkgLow.contains("edge") || pkgLow.contains("opera")
            || pkgLow.contains("webview") || pkgLow.contains("bt.bms") || pkgLow.contains("district")
            || pkgLow.contains("zomato") || pkgLow.contains("amazon") || pkgLow.contains("flipkart")
            || pkgLow.contains("irctc") || pkgLow.contains("makemytrip");
        if (preferPhysicalTouch) {
            Rect rPhys = new Rect();
            node.getBoundsInScreen(rPhys);
            DisplayMetrics dm = getResources().getDisplayMetrics();
            // Ensure tap coordinates are strictly inside visible viewport (not offscreen or whole-screen root)
            if (rPhys.width() > 8 && rPhys.height() > 8
                && rPhys.width() < (int) (dm.widthPixels * 0.98f)
                && rPhys.centerX() > 2 && rPhys.centerX() < dm.widthPixels - 2
                && rPhys.centerY() > 2 && rPhys.centerY() < dm.heightPixels - 2) {
                if (dispatchTapInternal(rPhys.exactCenterX(), rPhys.exactCenterY())) return true;
            }
        }
        AccessibilityNodeInfo cur = node;
        int depth = 0;
        while (cur != null && depth < 5) {
            if (cur.isClickable() && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true;
            }
            cur = cur.getParent();
            depth++;
        }
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        String lbl = node.getText() != null ? node.getText().toString()
            : (node.getContentDescription() != null ? node.getContentDescription().toString() : "");
        if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            if (r.width() > 4 && r.height() > 4) ZoyaScreenPointerOverlay.showNodeHighlight(this, r, lbl);
            return true;
        }
        if (r.width() > 4 && r.height() > 4) {
            return dispatchTapInternal(r.exactCenterX(), r.exactCenterY());
        }
        return false;
    }

    private boolean dispatchTapInternal(float x, float y) {
        ZoyaScreenPointerOverlay.showTapRing(this, x, y, "JARVIS TAP");
        Path p = new Path();
        p.moveTo(x, y);
        GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(p, 0L, 75L);
        GestureDescription gd = new GestureDescription.Builder().addStroke(stroke).build();
        return dispatchGesture(gd, null, null);
    }

    static boolean tapAt(float x, float y) {
        ZoyaAccessibilityService svc = instance;
        if (svc == null) return false;
        return svc.dispatchTapInternal(x, y);
    }

    static boolean tapNorm1000(float nx, float ny) {
        ZoyaAccessibilityService svc = instance;
        if (svc == null) return false;
        DisplayMetrics dm = svc.getResources().getDisplayMetrics();
        float sx = ZoyaPointingMath.mapNorm1000X(nx, dm.widthPixels);
        float sy = ZoyaPointingMath.mapNorm1000Y(ny, dm.heightPixels);
        return svc.dispatchTapInternal(sx, sy);
    }

    static boolean doubleTapCenter() {
        ZoyaAccessibilityService svc = instance;
        if (svc == null) return false;
        DisplayMetrics dm = svc.getResources().getDisplayMetrics();
        float cx = Math.max(200f, dm.widthPixels * 0.50f);
        float cy = Math.max(400f, dm.heightPixels * 0.48f);
        svc.dispatchTapInternal(cx, cy);
        svc.main.postDelayed(() -> svc.dispatchTapInternal(cx, cy), 115L);
        return true;
    }

    private AccessibilityNodeInfo pickBestPrimaryWindowRoot() {
        try {
            List<android.view.accessibility.AccessibilityWindowInfo> wins = getWindows();
            if (wins != null && !wins.isEmpty()) {
                AccessibilityNodeInfo best = null;
                long bestArea = -1L;
                for (android.view.accessibility.AccessibilityWindowInfo wi : wins) {
                    if (wi == null) continue;
                    if (wi.getType() != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                    AccessibilityNodeInfo r = wi.getRoot();
                    if (r == null) continue;
                    String wPkg = r.getPackageName() == null ? "" : r.getPackageName().toString().toLowerCase(Locale.ROOT);
                    if (wPkg.contains("systemui") || wPkg.contains("inputmethod") || wPkg.contains("gboard")) {
                        try { r.recycle(); } catch (Exception ignored) {}
                        continue;
                    }
                    Rect b = new Rect();
                    wi.getBoundsInScreen(b);
                    long area = (long) Math.max(0, b.width()) * (long) Math.max(0, b.height());
                    if (area > bestArea) {
                        if (best != null) {
                            try { best.recycle(); } catch (Exception ignored) {}
                        }
                        best = r;
                        bestArea = area;
                    } else {
                        try { r.recycle(); } catch (Exception ignored) {}
                    }
                }
                if (best != null) return best;
            }
        } catch (Exception ignored) {}
        return getRootInActiveWindow();
    }

    static String readScreenSummary() {
        ZoyaAccessibilityService svc = instance;
        if (svc == null) {
            if (ZoyaShizukuBridge.isReady()) {
                String shDump = ZoyaShizukuBridge.dumpScreenUiNodes();
                if (!shDump.isEmpty()) return shDump;
            }
            return "Android Control (Accessibility) OFF hai. Settings -> Accessibility mein 'NeuroPilot Zoya Android Control' ON karein taaki main screen dekh aur click kar sakoon.";
        }
        AccessibilityNodeInfo root = svc.pickBestPrimaryWindowRoot();
        if (root == null) {
            if (ZoyaShizukuBridge.isReady()) {
                String shDump = ZoyaShizukuBridge.dumpScreenUiNodes();
                if (!shDump.isEmpty()) return shDump;
            }
            return "Abhi active screen read nahi ho paayi.";
        }
        try {
            DisplayMetrics dm = svc.getResources().getDisplayMetrics();
            int sw = Math.max(360, dm.widthPixels);
            int sh = Math.max(640, dm.heightPixels);
            String pkg = root.getPackageName() == null ? "unknown" : root.getPackageName().toString();
            if (com.neuropilot.core.PaymentPolicy.isProtectedPaymentPackage(pkg)) {
                ZoyaScreenVisionService.markProtectedScreen("Protected payment app: " + pkg);
                return "PROTECTED_SCREEN_DETECTED: Active app (" + pkg + ") is a protected banking/UPI screen. Accessibility automation and OCR stopped cleanly. Use official Secure UPI Pay (start_upi_payment) instead.";
            }
            List<String> items = new ArrayList<>();
            List<String> landmarks = new ArrayList<>();
            List<String> topLeft = new ArrayList<>();
            List<String> topRight = new ArrayList<>();
            List<String> botLeft = new ArrayList<>();
            List<String> botRight = new ArrayList<>();

            svc.collectSpatialNodes(root, sw, sh, items, landmarks, topLeft, topRight, botLeft, botRight, 165);
            if (items.size() < 12) {
                List<String> cleanTexts = com.neuropilot.assistant.repair.ScreenText.extract(root, pkg);
                for (String ct : cleanTexts) {
                    String entry = "[SCREEN-TXT] " + ct;
                    if (!items.contains(entry) && items.size() < 140) items.add(entry);
                }
            }

            // Also scan any secondary overlay/dialog/bottom-sheet windows of the same app (e.g. YouTube Comments, Playback Speed, Settings menu)
            try {
                List<android.view.accessibility.AccessibilityWindowInfo> allWins = svc.getWindows();
                if (allWins != null && items.size() < 120) {
                    for (android.view.accessibility.AccessibilityWindowInfo wi : allWins) {
                        if (wi == null) continue;
                        AccessibilityNodeInfo wr = wi.getRoot();
                        if (wr == null || wr.equals(root)) {
                            if (wr != null && !wr.equals(root)) try { wr.recycle(); } catch (Exception ignored) {}
                            continue;
                        }
                        String wp = wr.getPackageName() == null ? "" : wr.getPackageName().toString();
                        if (pkg.equals(wp) || wp.contains("youtube") || wp.contains("filemanager") || wp.contains("myfiles")) {
                            svc.collectSpatialNodes(wr, sw, sh, items, landmarks, topLeft, topRight, botLeft, botRight, 140);
                        }
                        try { wr.recycle(); } catch (Exception ignored) {}
                    }
                }
            } catch (Exception ignored) {}

            StringBuilder sb = new StringBuilder();
            sb.append("ACTIVE APP: ").append(pkg)
                .append(" (Screen ").append(sw).append("x").append(sh).append(")\n");
            String mediaState = ZoyaMediaSessionController.queryPlaybackSummary(svc);
            if (mediaState != null && !mediaState.isEmpty()) {
                sb.append("VERIFIED MEDIA STATE NOW: ").append(mediaState).append("\n");
            }

            if (!landmarks.isEmpty()) {
                sb.append("KEY LANDMARKS (Search / Cast / Menu / Back):\n");
                for (int i = 0; i < Math.min(8, landmarks.size()); i++) {
                    sb.append("★ ").append(landmarks.get(i)).append("\n");
                }
            }

            sb.append("4 CORNERS SUMMARY:\n");
            sb.append("• Top-Left: ").append(topLeft.isEmpty() ? "(empty)" : String.join(" | ", topLeft.subList(0, Math.min(3, topLeft.size())))).append("\n");
            sb.append("• Top-Right: ").append(topRight.isEmpty() ? "(empty)" : String.join(" | ", topRight.subList(0, Math.min(3, topRight.size())))).append("\n");
            sb.append("• Bottom-Left: ").append(botLeft.isEmpty() ? "(empty)" : String.join(" | ", botLeft.subList(0, Math.min(3, botLeft.size())))).append("\n");
            sb.append("• Bottom-Right: ").append(botRight.isEmpty() ? "(empty)" : String.join(" | ", botRight.subList(0, Math.min(3, botRight.size())))).append("\n");

            if (items.size() < 4) {
                try {
                    List<android.view.accessibility.AccessibilityWindowInfo> wins = svc.getWindows();
                    if (wins != null) {
                        for (android.view.accessibility.AccessibilityWindowInfo wInfo : wins) {
                            if (wInfo == null) continue;
                            AccessibilityNodeInfo wRoot = wInfo.getRoot();
                            if (wRoot == null) continue;
                            String wPkg = wRoot.getPackageName() == null ? "" : wRoot.getPackageName().toString();
                            if (!wPkg.contains("neuropilot") && !wPkg.contains("systemui")) {
                                svc.collectSpatialNodes(wRoot, sw, sh, items, landmarks, topLeft, topRight, botLeft, botRight, 75);
                            }
                            try { wRoot.recycle(); } catch (Exception ignored) {}
                        }
                    }
                } catch (Exception ignored) {}
            }
            if (items.isEmpty()) {
                if (ZoyaShizukuBridge.isReady()) {
                    String shDump = ZoyaShizukuBridge.dumpScreenUiNodes();
                    if (!shDump.isEmpty()) {
                        sb.append(shDump);
                    } else {
                        sb.append("SECURE_SCREEN_DETECTED: Is app (" + pkg + ") ne FLAG_SECURE / privacy protection lagaya hai jisse Accessibility text block hai. Visual inspect ke liye see_screen_visual use karein ya Boss ko clearly batayein.");
                    }
                } else {
                    sb.append("SECURE_SCREEN_DETECTED: Is app (" + pkg + ") ne FLAG_SECURE / privacy protection lagaya hai jisse Accessibility text block hai. Visual inspect ke liye see_screen_visual use karein ya Boss ko clearly batayein.");
                }
            } else {
                sb.append("ALL VISIBLE ITEMS (9-Zone + tap x,y):\n");
                for (String it : items) sb.append("• ").append(it).append("\n");
            }
            return sb.toString().trim();
        } catch (Exception e) {
            return "Screen read error: " + e.getMessage();
        } finally {
            try { root.recycle(); } catch (Exception ignored) {}
        }
    }

    private static String zoneLabel(int cx, int cy, int sw, int sh) {
        String row = cy < (int) (sh * 0.22f) ? "TOP" : (cy > (int) (sh * 0.78f) ? "BOTTOM" : "MID");
        String col = cx < (int) (sw * 0.33f) ? "LEFT" : (cx > (int) (sw * 0.67f) ? "RIGHT" : "CENTER");
        return row + "-" + col;
    }

    private static String cleanViewIdHint(String viewId) {
        if (viewId == null || viewId.isBlank()) return "";
        int slash = viewId.lastIndexOf('/');
        String shortId = slash >= 0 ? viewId.substring(slash + 1) : viewId;
        String low = shortId.toLowerCase(Locale.ROOT);
        if (low.contains("search")) return "Search Icon";
        if (low.contains("cast") || low.contains("media_route")) return "Cast Icon";
        if (low.contains("back") || low.contains("navigate_up")) return "Back Icon";
        if (low.contains("menu") || low.contains("more") || low.contains("overflow")) return "Menu Icon";
        if (low.contains("setting")) return "Settings Icon";
        if (low.contains("mic") || low.contains("voice")) return "Voice Mic Icon";
        if (low.contains("close") || low.contains("clear")) return "Close Icon";
        if (low.contains("profile") || low.contains("avatar") || low.contains("account")) return "Profile Icon";
        if (low.contains("share")) return "Share Icon";
        if (low.contains("home")) return "Home Icon";
        return "";
    }

    private void collectSpatialNodes(
        AccessibilityNodeInfo node,
        int sw,
        int sh,
        List<String> out,
        List<String> landmarks,
        List<String> topLeft,
        List<String> topRight,
        List<String> botLeft,
        List<String> botRight,
        int limit
    ) {
        if (node == null || out.size() >= limit) return;
        if (node.isVisibleToUser()) {
            String tx = node.getText() == null ? "" : node.getText().toString().trim();
            String cd = node.getContentDescription() == null ? "" : node.getContentDescription().toString().trim();
            String hint = (Build.VERSION.SDK_INT >= 26 && node.getHintText() != null) ? node.getHintText().toString().trim() : "";
            String vid = node.getViewIdResourceName() == null ? "" : node.getViewIdResourceName();
            String idHint = cleanViewIdHint(vid);

            String label = !tx.isEmpty() ? tx : (!cd.isEmpty() ? cd : (!hint.isEmpty() ? ("Hint: " + hint) : idHint));
            if (!tx.isEmpty() && !cd.isEmpty() && !tx.equalsIgnoreCase(cd) && cd.length() < 48) {
                label = tx + " [" + cd + "]";
            }
            if (!label.isEmpty()) {
                if (label.length() > 140) label = label.substring(0, 140) + "…";
                Rect r = new Rect();
                node.getBoundsInScreen(r);
                if (r.width() > 6 && r.height() > 6 && r.centerX() >= 0 && r.centerY() >= 0) {
                    String zone = zoneLabel(r.centerX(), r.centerY(), sw, sh);
                    String clsLow = node.getClassName() == null ? "" : node.getClassName().toString().toLowerCase(Locale.ROOT);
                    boolean isSwitch = node.isCheckable() || clsLow.contains("switch") || clsLow.contains("toggle") || clsLow.contains("checkbox");
                    boolean isWebLink = clsLow.contains("link") || (label.toLowerCase(Locale.ROOT).contains("http") || label.toLowerCase(Locale.ROOT).contains(".com") || label.toLowerCase(Locale.ROOT).contains(".in"));
                    boolean isDatePill = label.matches("(?i)^(?:(?:mon|tue|wed|thu|fri|sat|sun)\\s+)?\\d{1,2}(?:\\s+(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec))?$");
                    String tag = node.isEditable() ? "INPUT" : (isSwitch ? "SWITCH" : (isDatePill ? "DATE" : (isWebLink ? "LINK" : (node.isClickable() ? "BTN" : "TXT"))));
                    String state = isSwitch
                        ? (node.isChecked() ? " [SWITCH:ON]" : " [SWITCH:OFF]")
                        : (node.isSelected() ? " [SELECTED]" : (!node.isEnabled() ? " [DISABLED]" : ""));
                    if (r.width() > sw * 0.65 && r.height() > 120 && r.width() > r.height() * 1.15) {
                        state += " [WIDE-CARD]";
                    } else if (r.height() > r.width() * 1.25 && r.height() > 180) {
                        state += " [TALL-SHORT]";
                    }
                    String entry = "[" + zone + "] " + tag + ": " + label + state + " @(" + r.centerX() + "," + r.centerY() + ")";
                    if (!out.contains(entry)) {
                        out.add(entry);
                        String lowL = (label + " " + vid).toLowerCase(Locale.ROOT);
                        if (lowL.contains("search") || lowL.contains("khoj") || lowL.contains("cast")
                            || lowL.contains("menu") || lowL.contains("setting") || lowL.contains("navigate up")
                            || lowL.contains("back icon") || node.isEditable()) {
                            landmarks.add(entry);
                        }
                        String shortCorner = label + " @(" + r.centerX() + "," + r.centerY() + ")";
                        if ("TOP-LEFT".equals(zone)) topLeft.add(shortCorner);
                        else if ("TOP-RIGHT".equals(zone)) topRight.add(shortCorner);
                        else if ("BOTTOM-LEFT".equals(zone)) botLeft.add(shortCorner);
                        else if ("BOTTOM-RIGHT".equals(zone)) botRight.add(shortCorner);
                    }
                }
            }
        }
        int count = node.getChildCount();
        for (int i = 0; i < count && out.size() < limit; i++) {
            collectSpatialNodes(node.getChild(i), sw, sh, out, landmarks, topLeft, topRight, botLeft, botRight, limit);
        }
    }

    static boolean typeTextIntoActiveField(String text, boolean pressSend) {
        ZoyaAccessibilityService svc = instance;
        if (svc == null || text == null || text.isEmpty()) return false;
        for (int attempt = 0; attempt < 4; attempt++) {
            AccessibilityNodeInfo root = svc.getRootInActiveWindow();
            if (root != null) {
                try {
                    String activePkg = root.getPackageName() == null ? "" : root.getPackageName().toString();
                    if (com.neuropilot.core.PaymentPolicy.isProtectedPaymentPackage(activePkg)) {
                        ZoyaScreenVisionService.markProtectedScreen("Blocked automated typing on protected payment app: " + activePkg);
                        return false;
                    }
                    AccessibilityNodeInfo target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                    if (target == null || !target.isEditable()) {
                        target = svc.findFirstEditableNode(root);
                    }
                    if (target != null) {
                        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                        target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                        Bundle args = new Bundle();
                        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
                        boolean typed = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
                        if (typed) {
                            if (pressSend) {
                                boolean submitted = false;
                                if (Build.VERSION.SDK_INT >= 30) {
                                    try {
                                        submitted = target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
                                    } catch (Throwable ignored) {}
                                }
                                if (!submitted) {
                                    svc.main.postDelayed(() -> {
                                        if (!clickTextOnScreen("send")) clickTextOnScreen("search");
                                    }, 350L);
                                }
                            }
                            return true;
                        }
                    }
                } catch (Exception ignored) {
                } finally {
                    try { root.recycle(); } catch (Exception ignored) {}
                }
            }
            try { Thread.sleep(260L); } catch (Exception ignored) {}
        }
        return false;
    }

    private AccessibilityNodeInfo findFirstEditableNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isVisibleToUser() && node.isEditable()) return node;
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo found = findFirstEditableNode(node.getChild(i));
            if (found != null) return found;
        }
        return null;
    }

    static boolean performSwipe(String direction) {
        ZoyaAccessibilityService svc = instance;
        if (svc == null) return false;
        DisplayMetrics dm = svc.getResources().getDisplayMetrics();
        float w = Math.max(400f, dm.widthPixels);
        float h = Math.max(800f, dm.heightPixels);
        String d = direction == null ? "up" : direction.trim().toLowerCase(Locale.ROOT);
        float sx, sy, ex, ey;
        long dur = 290L;
        if (d.contains("down")) {
            sx = w * 0.50f; sy = h * 0.28f; ex = w * 0.50f; ey = h * 0.78f;
        } else if (d.contains("left")) {
            sx = w * 0.84f; sy = h * 0.50f; ex = w * 0.16f; ey = h * 0.50f;
            dur = 260L;
        } else if (d.contains("right")) {
            sx = w * 0.16f; sy = h * 0.50f; ex = w * 0.84f; ey = h * 0.50f;
            dur = 260L;
        } else {
            sx = w * 0.50f; sy = h * 0.78f; ex = w * 0.50f; ey = h * 0.24f;
        }
        Path p = new Path();
        p.moveTo(sx, sy);
        p.lineTo(ex, ey);
        GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(p, 0L, dur);
        GestureDescription gd = new GestureDescription.Builder().addStroke(stroke).build();
        return svc.dispatchGesture(gd, null, null);
    }

    static String readIncomingCallerFromScreen() {
        ZoyaAccessibilityService svc = instance;
        if (svc == null) return "";
        try {
            List<android.view.accessibility.AccessibilityWindowInfo> wins = svc.getWindows();
            String bestDialer = "";
            String bestTruecaller = "";
            if (wins != null) {
                for (android.view.accessibility.AccessibilityWindowInfo wInfo : wins) {
                    if (wInfo == null) continue;
                    AccessibilityNodeInfo root = wInfo.getRoot();
                    if (root == null) continue;
                    try {
                        String pkg = root.getPackageName() == null ? "" : root.getPackageName().toString().toLowerCase(Locale.ROOT);
                        boolean isTc = pkg.contains("truecaller");
                        boolean isDial = pkg.contains("dialer") || pkg.contains("incallui") || pkg.contains("telecom") || pkg.contains("android.phone") || pkg.contains("systemui");
                        if (!isTc && !isDial) continue;
                        List<String> texts = new ArrayList<>();
                        svc.collectPlainTexts(root, texts, 28);
                        for (String t : texts) {
                            if (isUsefulCallerText(t)) {
                                if (isTc && bestTruecaller.isEmpty()) bestTruecaller = t;
                                else if (bestDialer.isEmpty()) bestDialer = t;
                            }
                        }
                    } finally {
                        try { root.recycle(); } catch (Exception ignored) {}
                    }
                }
            }
            if (!bestTruecaller.isEmpty()) return bestTruecaller;
            if (!bestDialer.isEmpty()) return bestDialer;
        } catch (Exception ignored) {}
        return "";
    }

    private void collectPlainTexts(AccessibilityNodeInfo node, List<String> out, int limit) {
        if (node == null || out.size() >= limit) return;
        CharSequence txt = node.getText();
        if (txt != null) {
            String s = txt.toString().trim();
            if (!s.isEmpty() && s.length() <= 45) out.add(s);
        }
        int cc = node.getChildCount();
        for (int i = 0; i < cc && out.size() < limit; i++) {
            AccessibilityNodeInfo ch = node.getChild(i);
            if (ch != null) {
                collectPlainTexts(ch, out, limit);
                try { ch.recycle(); } catch (Exception ignored) {}
            }
        }
    }

    private static boolean isUsefulCallerText(String raw) {
        if (raw == null) return false;
        String s = raw.trim();
        if (s.length() < 2 || s.length() > 42) return false;
        String low = s.toLowerCase(Locale.ROOT);
        if (low.matches("^\\d{1,2}:\\d{2}(\\s?(am|pm))?$")) return false;
        if (low.matches("^\\d{1,3}%$")) return false;
        String[] skip = {
            "incoming", "call", "ringing", "answer", "accept", "decline", "reject", "end",
            "message", "remind", "swipe", "slide", "truecaller", "spam", "verified",
            "sim 1", "sim 2", "sim1", "sim2", "volte", "5g", "4g", "lte", "hd", "wifi",
            "mute", "keypad", "speaker", "hold", "add call", "record", "dismiss", "reply",
            "jio", "airtel", "vi ", "bsnl", "india", "mobile", "calling"
        };
        for (String bad : skip) {
            if (low.equals(bad) || low.startsWith("incoming ") || low.startsWith("swipe ") || low.startsWith("slide ") || low.contains("truecaller")) {
                return false;
            }
        }
        return true;
    }

    static boolean answerCallViaScreen() {
        ZoyaAccessibilityService svc = instance;
        if (svc == null) return false;
        if (clickTextAcrossWindows(svc, new String[]{"answer", "accept", "pick up", "receive"})) {
            return true;
        }
        try {
            DisplayMetrics dm = svc.getResources().getDisplayMetrics();
            float cx = Math.max(360, dm.widthPixels) * 0.50f;
            float sh = Math.max(640, dm.heightPixels);
            Path up = new Path();
            up.moveTo(cx, sh * 0.78f);
            up.lineTo(cx, sh * 0.38f);
            GestureDescription.Builder b = new GestureDescription.Builder();
            b.addStroke(new GestureDescription.StrokeDescription(up, 0, 360));
            return svc.dispatchGesture(b.build(), null, null);
        } catch (Exception e) {
            return false;
        }
    }

    static boolean endOrRejectCallViaScreen() {
        ZoyaAccessibilityService svc = instance;
        if (svc == null) return false;
        if (clickTextAcrossWindows(svc, new String[]{"decline", "reject", "end call", "hang up", "dismiss", "end"})) {
            return true;
        }
        try {
            DisplayMetrics dm = svc.getResources().getDisplayMetrics();
            float cx = Math.max(360, dm.widthPixels) * 0.50f;
            float sh = Math.max(640, dm.heightPixels);
            Path down = new Path();
            down.moveTo(cx, sh * 0.75f);
            down.lineTo(cx, sh * 0.94f);
            GestureDescription.Builder b = new GestureDescription.Builder();
            b.addStroke(new GestureDescription.StrokeDescription(down, 0, 320));
            return svc.dispatchGesture(b.build(), null, null);
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean clickTextAcrossWindows(ZoyaAccessibilityService svc, String[] queries) {
        try {
            List<android.view.accessibility.AccessibilityWindowInfo> wins = svc.getWindows();
            if (wins != null) {
                for (android.view.accessibility.AccessibilityWindowInfo wInfo : wins) {
                    if (wInfo == null) continue;
                    AccessibilityNodeInfo root = wInfo.getRoot();
                    if (root == null) continue;
                    try {
                        AccessibilityNodeInfo found = svc.findNodeByQueryRecursive(root, queries, true);
                        if (found != null && svc.clickOrGestureTapNode(found)) return true;
                    } finally {
                        try { root.recycle(); } catch (Exception ignored) {}
                    }
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    static boolean performNav(String action) {
        ZoyaAccessibilityService svc = instance;
        if (svc == null) return false;
        String a = action == null ? "" : action.trim().toLowerCase(Locale.ROOT);
        if (a.contains("back")) return svc.performGlobalAction(GLOBAL_ACTION_BACK);
        if (a.contains("home")) return svc.performGlobalAction(GLOBAL_ACTION_HOME);
        if (a.contains("recent")) return svc.performGlobalAction(GLOBAL_ACTION_RECENTS);
        if (a.contains("notif")) return svc.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
        if (a.contains("quick")) return svc.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
        if (a.contains("lock") || a.contains("sleep")) {
            if (Build.VERSION.SDK_INT >= 28) return svc.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        }
        if (a.contains("power") || a.contains("shutdown") || a.contains("restart") || a.contains("reboot") || a.contains("switch off")) {
            return svc.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG);
        }
        if (a.contains("screenshot") && Build.VERSION.SDK_INT >= 28) return svc.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT);
        return false;
    }

    static boolean dismissBlockingWebPopup() {
        ZoyaAccessibilityService svc = instance;
        if (svc == null) return false;
        String[] dismissLabels = {
            "not now", "maybe later", "no thanks", "continue in browser", "continue on web",
            "stay on web", "accept all", "accept", "got it", "skip", "dismiss", "close",
            "reject all", "allow", "while using the app", "later", "cancel"
        };
        AccessibilityNodeInfo root = svc.pickBestPrimaryWindowRoot();
        if (root != null) {
            try {
                AccessibilityNodeInfo hit = svc.findNodeByQueryRecursive(root, dismissLabels, true);
                if (hit != null && svc.clickOrGestureTapNode(hit)) {
                    AbuzarBus.log("sys", "🧹 Web popup auto-dismissed.");
                    return true;
                }
            } finally {
                try { root.recycle(); } catch (Exception ignored) {}
            }
        }
        return clickTextAcrossWindows(svc, dismissLabels);
    }

    static boolean selectDateOnScreen(String rawDateQuery) {
        ZoyaAccessibilityService svc = instance;
        if (svc == null || rawDateQuery == null || rawDateQuery.isBlank()) return false;
        List<String> aliases = buildCalendarDateAliases(rawDateQuery);
        for (int attempt = 0; attempt < 3; attempt++) {
            AccessibilityNodeInfo root = svc.pickBestPrimaryWindowRoot();
            if (root != null) {
                try {
                    AccessibilityNodeInfo best = svc.findBestSubtreeMatch(root, aliases);
                    if (best != null && svc.clickOrGestureTapNode(best)) {
                        AbuzarBus.log("sys", "📅 Date/Day selected on website: " + rawDateQuery);
                        return true;
                    }
                } finally {
                    try { root.recycle(); } catch (Exception ignored) {}
                }
            }
            // If date pill is further right on a horizontal date strip, swipe left gently on upper-mid strip
            if (attempt < 2) {
                DisplayMetrics dm = svc.getResources().getDisplayMetrics();
                Path p = new Path();
                float yStrip = dm.heightPixels * 0.25f;
                p.moveTo(dm.widthPixels * 0.82f, yStrip);
                p.lineTo(dm.widthPixels * 0.22f, yStrip);
                GestureDescription gd = new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(p, 0L, 260L)).build();
                svc.dispatchGesture(gd, null, null);
                try { Thread.sleep(550L); } catch (Exception ignored) {}
            }
        }
        return false;
    }

    private static List<String> buildCalendarDateAliases(String raw) {
        List<String> out = new ArrayList<>();
        String low = raw.trim().toLowerCase(Locale.ROOT);
        out.add(low);

        java.util.Calendar cal = java.util.Calendar.getInstance();
        boolean resolvedCal = false;
        if (low.contains("today") || low.contains("aaj") || low.contains("आज")) {
            resolvedCal = true;
        } else if (low.contains("tomorrow") || low.contains("kal") || low.contains("कल")) {
            cal.add(java.util.Calendar.DAY_OF_YEAR, 1);
            resolvedCal = true;
        } else if (low.contains("day after") || low.contains("parso") || low.contains("परसों")) {
            cal.add(java.util.Calendar.DAY_OF_YEAR, 2);
            resolvedCal = true;
        } else {
            String[] dayNames = {"sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"};
            String[] dayShort = {"sun", "mon", "tue", "wed", "thu", "fri", "sat"};
            int targetDow = -1;
            for (int i = 0; i < 7; i++) {
                if (low.contains(dayNames[i]) || low.matches(".*\\b" + dayShort[i] + "\\b.*")) {
                    targetDow = i + 1; // Calendar.SUNDAY = 1
                    break;
                }
            }
            if (targetDow > 0) {
                int curDow = cal.get(java.util.Calendar.DAY_OF_WEEK);
                int diff = (targetDow - curDow + 7) % 7;
                if (diff == 0 && low.contains("next")) diff = 7;
                cal.add(java.util.Calendar.DAY_OF_YEAR, diff);
                resolvedCal = true;
            }
        }
        if (resolvedCal) {
            int dayNum = cal.get(java.util.Calendar.DAY_OF_MONTH);
            String d2 = String.format(Locale.US, "%02d", dayNum);
            String d1 = String.valueOf(dayNum);
            String mon = new java.text.SimpleDateFormat("MMM", Locale.US).format(cal.getTime()).toLowerCase(Locale.ROOT);
            String dow = new java.text.SimpleDateFormat("EEE", Locale.US).format(cal.getTime()).toLowerCase(Locale.ROOT);
            out.add(dow + " " + d2 + " " + mon);
            out.add(dow + " " + d1 + " " + mon);
            out.add(d2 + " " + mon);
            out.add(d1 + " " + mon);
            out.add(mon + " " + d2);
            out.add(mon + " " + d1);
            out.add(dow + " " + d2);
            out.add(dow + " " + d1);
            out.add(d2);
            out.add(d1);
        }
        return out;
    }

    private AccessibilityNodeInfo findBestSubtreeMatch(AccessibilityNodeInfo root, List<String> candidates) {
        if (root == null || candidates == null || candidates.isEmpty()) return null;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int maxArea = (int) (dm.widthPixels * dm.heightPixels * 0.35f);
        final AccessibilityNodeInfo[] best = new AccessibilityNodeInfo[1];
        final int[] bestScore = { Integer.MIN_VALUE };
        final int[] bestArea = { Integer.MAX_VALUE };
        scanSubtreeBestMatch(root, candidates, maxArea, best, bestScore, bestArea);
        return best[0];
    }

    private void scanSubtreeBestMatch(
        AccessibilityNodeInfo node,
        List<String> candidates,
        int maxArea,
        AccessibilityNodeInfo[] best,
        int[] bestScore,
        int[] bestArea
    ) {
        if (node == null) return;
        if (node.isVisibleToUser() && node.isEnabled()) {
            Rect r = new Rect();
            node.getBoundsInScreen(r);
            int area = Math.max(0, r.width()) * Math.max(0, r.height());
            if (r.width() > 14 && r.height() > 14 && area < maxArea) {
                String sub = collectNodeSubtreeText(node, 2).toLowerCase(Locale.ROOT);
                if (!sub.isEmpty() && sub.length() < 120) {
                    int score = -1;
                    for (int ci = 0; ci < candidates.size(); ci++) {
                        String cand = candidates.get(ci).trim().toLowerCase(Locale.ROOT);
                        if (cand.isEmpty()) continue;
                        if (sub.equals(cand)) {
                            score = 120 - ci * 2;
                            break;
                        }
                        String[] toks = cand.split("\\s+");
                        boolean allHit = true;
                        for (String tk : toks) {
                            if (tk.isEmpty()) continue;
                            if (tk.matches("^\\d{1,2}$")) {
                                if (!sub.matches(".*(?<!\\d)" + tk + "(?!\\d).*")) { allHit = false; break; }
                            } else if (!sub.contains(tk)) {
                                allHit = false;
                                break;
                            }
                        }
                        if (allHit && toks.length >= 2) {
                            score = Math.max(score, 95 - ci * 2);
                        } else if (allHit && toks.length == 1 && cand.length() >= 2 && sub.length() <= 24) {
                            score = Math.max(score, 65 - ci * 2);
                        }
                    }
                    if (score > 0) {
                        if (node.isClickable()) score += 12;
                        if (score > bestScore[0] || (score == bestScore[0] && area < bestArea[0])) {
                            bestScore[0] = score;
                            bestArea[0] = area;
                            best[0] = node;
                        }
                    }
                }
            }
        }
        int c = node.getChildCount();
        for (int i = 0; i < c; i++) {
            scanSubtreeBestMatch(node.getChild(i), candidates, maxArea, best, bestScore, bestArea);
        }
    }

    static boolean clickTextOnScreen(String targetText) {
        ZoyaAccessibilityService svc = instance;
        if (targetText == null || targetText.isBlank()) return false;
        if (svc == null) {
            return ZoyaShizukuBridge.isReady() && ZoyaShizukuBridge.findAndTapTextViaShizuku(targetText);
        }
        AccessibilityNodeInfo root = svc.pickBestPrimaryWindowRoot();
        if (root == null) {
            return ZoyaShizukuBridge.isReady() && ZoyaShizukuBridge.findAndTapTextViaShizuku(targetText);
        }
        try {
            String activePkg = root.getPackageName() == null ? "" : root.getPackageName().toString();
            if (com.neuropilot.core.PaymentPolicy.isProtectedPaymentPackage(activePkg)) {
                ZoyaScreenVisionService.markProtectedScreen("Blocked automated tap on protected payment app: " + activePkg);
                return false;
            }
            String raw = targetText.trim();
            if (activePkg.toLowerCase(Locale.ROOT).contains("settings") && ZoyaOnePlusSettingsBrain.isForbiddenDangerousNode(raw)) {
                AbuzarBus.log("sys", "🛡️ Safety Shield: Dangerous Settings click blocked (" + raw + ").");
                return false;
            }
            String low = raw.toLowerCase(Locale.ROOT);
            List<String> candidates = new ArrayList<>();
            candidates.add(low);
            if (low.contains("message") || low.contains("dm") || low.contains("chat")) {
                candidates.add("direct");
                candidates.add("message");
                candidates.add("messaging");
                candidates.add("inbox");
                candidates.add("send");
            } else if (low.contains("like") || low.contains("heart")) {
                candidates.add("like");
                candidates.add("double tap");
            } else if (low.contains("comment")) {
                candidates.add("comment");
            } else if (low.contains("story") || low.contains("stories")) {
                candidates.add("story");
                candidates.add("your story");
            } else if (low.contains("reel")) {
                candidates.add("reels");
                candidates.add("watch more reels");
            } else if (low.contains("search") || low.contains("khoj")) {
                candidates.add("search");
                candidates.add("explore");
                candidates.add("find");
                candidates.add("search icon");
            } else if (low.contains("cast") || low.contains("mirror")) {
                candidates.add("cast");
                candidates.add("connect to a device");
                candidates.add("screen cast");
                candidates.add("wireless display");
            } else if (low.contains("top right") || low.contains("top-right") || low.contains("top left") || low.contains("top-left") || low.contains("bottom right") || low.contains("bottom-right") || low.contains("bottom left") || low.contains("bottom-left")) {
                DisplayMetrics dm = svc.getResources().getDisplayMetrics();
                String wantZone = low.contains("top")
                    ? (low.contains("left") ? "TOP-LEFT" : "TOP-RIGHT")
                    : (low.contains("left") ? "BOTTOM-LEFT" : "BOTTOM-RIGHT");
                AccessibilityNodeInfo cornerNode = svc.findClickableInZone(root, wantZone, Math.max(360, dm.widthPixels), Math.max(640, dm.heightPixels));
                if (cornerNode != null && svc.clickOrGestureTapNode(cornerNode)) return true;
            } else if (low.contains("speed") || low.contains("playback speed")) {
                candidates.add("playback speed");
                candidates.add("speed");
                candidates.add("more options");
                candidates.add("settings");
                candidates.add("video settings");
            } else if (low.contains("setting") || low.contains("quality") || low.contains("gear")) {
                candidates.add("settings");
                candidates.add("more options");
                candidates.add("video settings");
                candidates.add("quality");
            } else if (low.equals("send") || low.contains("send comment") || low.contains("post")) {
                candidates.add("send");
                candidates.add("send comment");
                candidates.add("post");
                candidates.add("post comment");
                candidates.add("reply");
                candidates.add("submit");
                candidates.add("भेजें");
            } else if (low.contains("pause")) {
                candidates.add("pause");
                candidates.add("pause video");
            } else if (low.contains("skip") || low.contains("next")) {
                candidates.add("skip");
                candidates.add("skip ad");
                candidates.add("skip ads");
                candidates.add("next video");
                candidates.add("next");
            } else if (low.contains("play")) {
                candidates.add("play");
                candidates.add("play video");
                candidates.add("replay");
                candidates.add("play next");
            } else if (low.contains("audio") || low.contains("music")) {
                candidates.add("audio");
                candidates.add("music");
                candidates.add("songs");
                candidates.add("downloads");
            } else if (low.contains("app management") || low.contains("manage app") || low.equals("apps")) {
                candidates.add("app management");
                candidates.add("apps");
                candidates.add("app list");
                candidates.add("manage apps");
                candidates.add("apps & notifications");
            } else if (low.equals("enable") || low.contains("enable app")) {
                candidates.add("enable");
                candidates.add("turn on");
            } else if (low.equals("disable") || low.contains("disable app")) {
                candidates.add("disable");
                candidates.add("disable app");
            } else if (low.contains("bluetooth") || low.contains("on") || low.contains("toggle")) {
                candidates.add("use bluetooth");
                candidates.add("bluetooth");
            }

            List<AccessibilityNodeInfo> list = root.findAccessibilityNodeInfosByText(raw);
            if (list != null) {
                for (AccessibilityNodeInfo n : list) {
                    if (n != null && n.isVisibleToUser() && svc.clickOrGestureTapNode(n)) return true;
                }
            }
            String[] arr = candidates.toArray(new String[0]);
            AccessibilityNodeInfo exact = svc.findNodeByQueryRecursive(root, arr, true);
            if (exact != null && svc.clickOrGestureTapNode(exact)) return true;
            AccessibilityNodeInfo subtreeHit = svc.findBestSubtreeMatch(root, candidates);
            if (subtreeHit != null && svc.clickOrGestureTapNode(subtreeHit)) return true;
            AccessibilityNodeInfo partial = svc.findNodeByQueryRecursive(root, arr, false);
            if (partial != null && svc.clickOrGestureTapNode(partial)) return true;
            if (low.contains("tomorrow") || low.contains("kal") || low.contains("today") || low.contains("aaj")
                || low.matches(".*\b(mon|tue|wed|thu|fri|sat|sun|monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b.*")) {
                if (selectDateOnScreen(raw)) return true;
            }
            if (clickTextAcrossWindows(svc, arr)) return true;

            if (low.contains("like")) {
                return doubleTapCenter();
            }
            if (ZoyaShizukuBridge.isReady()) {
                for (String cand : candidates) {
                    if (ZoyaShizukuBridge.findAndTapTextViaShizuku(cand)) return true;
                }
            }
            return false;
        } catch (Exception e) {
            return false;
        } finally {
            try { root.recycle(); } catch (Exception ignored) {}
        }
    }

    static String runUiSequence(String pipeSteps) {
        if (instance == null) {
            return "Android Control (Accessibility) OFF hai. Settings -> Accessibility mein 'NeuroPilot Zoya Android Control' ON karein.";
        }
        if (pipeSteps == null || pipeSteps.isBlank()) {
            return "Koi UI sequence step nahi diya gaya.";
        }
        String[] rawSteps = pipeSteps.split("\\|");
        int maxSteps = Math.min(10, rawSteps.length);
        StringBuilder log = new StringBuilder();
        for (int i = 0; i < maxSteps; i++) {
            String st = rawSteps[i].trim();
            if (st.isEmpty()) continue;
            int col = st.indexOf(':');
            String cmd = (col > 0 ? st.substring(0, col) : st).trim().toLowerCase(Locale.ROOT);
            String val = col > 0 ? st.substring(col + 1).trim() : "";
            boolean ok = false;
            if ("wait".equals(cmd)) {
                long ms = 600L;
                try { ms = Math.max(200L, Math.min(2500L, Long.parseLong(val))); } catch (Exception ignored) {}
                try { Thread.sleep(ms); } catch (Exception ignored) {}
                ok = true;
            } else if ("click".equals(cmd) || "tap".equals(cmd)) {
                ok = clickTextOnScreen(val);
                try { Thread.sleep(450L); } catch (Exception ignored) {}
            } else if ("tap_xy".equals(cmd)) {
                String[] xy = val.replaceAll("[^0-9.,]", "").split(",");
                if (xy.length >= 2) {
                    try { ok = tapAt(Float.parseFloat(xy[0].trim()), Float.parseFloat(xy[1].trim())); } catch (Exception ignored) {}
                }
                try { Thread.sleep(450L); } catch (Exception ignored) {}
            } else if ("double_tap".equals(cmd)) {
                ok = doubleTapCenter();
                try { Thread.sleep(350L); } catch (Exception ignored) {}
            } else if ("type".equals(cmd) || "type_send".equals(cmd)) {
                ok = typeTextIntoActiveField(val, "type_send".equals(cmd));
                try { Thread.sleep(450L); } catch (Exception ignored) {}
            } else if ("swipe".equals(cmd) || "slide".equals(cmd)) {
                ok = performSwipe(val);
                try { Thread.sleep(450L); } catch (Exception ignored) {}
            } else if ("wait_text".equals(cmd)) {
                long until = System.currentTimeMillis() + 5000L;
                String want = val.toLowerCase(Locale.ROOT);
                while (!want.isEmpty() && System.currentTimeMillis() < until) {
                    String sc = readScreenSummary();
                    if (sc != null && sc.toLowerCase(Locale.ROOT).contains(want)) { ok = true; break; }
                    try { Thread.sleep(400L); } catch (Exception ignored) {}
                }
            } else if ("scroll_find".equals(cmd)) {
                String want = val.toLowerCase(Locale.ROOT);
                for (int k = 0; k < 6 && !want.isEmpty(); k++) {
                    String sc = readScreenSummary();
                    if (sc != null && sc.toLowerCase(Locale.ROOT).contains(want)) { ok = clickTextOnScreen(val); break; }
                    performSwipe("up");
                    try { Thread.sleep(500L); } catch (Exception ignored) {}
                }
                try { Thread.sleep(450L); } catch (Exception ignored) {}
            } else if ("select_date".equals(cmd) || "date".equals(cmd)) {
                ok = selectDateOnScreen(val);
                try { Thread.sleep(500L); } catch (Exception ignored) {}
            } else if ("dismiss_popup".equals(cmd)) {
                ok = dismissBlockingWebPopup();
                try { Thread.sleep(450L); } catch (Exception ignored) {}
            } else if ("nav".equals(cmd)) {
                ok = performNav(val);
                try { Thread.sleep(450L); } catch (Exception ignored) {}
            }
            if (log.length() > 0) log.append(" -> ");
            log.append(cmd).append(ok ? "(OK)" : "(MISS)");
        }
        String logStr = log.toString();
        String finalScreen = readScreenSummary();
        if (logStr.contains("(MISS)")) {
            return "UI_SEQUENCE_INCOMPLETE (some steps MISSED — DO NOT claim it succeeded! Check VERIFIED SCREEN NOW, and for YouTube songs/trailers ALWAYS use play_music instead of run_ui_sequence): "
                + logStr + "\n\nVERIFIED SCREEN NOW:\n" + finalScreen;
        }
        return "Multi-Step UI Executed: " + logStr + "\n\nVERIFIED SCREEN NOW:\n" + finalScreen;
    }

    static android.graphics.Bitmap captureNonProtectedScreenBitmap() {
        ZoyaAccessibilityService svc = instance;
        if (svc == null || Build.VERSION.SDK_INT < 30) return null;
        if (Looper.myLooper() == Looper.getMainLooper()) return null;
        AccessibilityNodeInfo root = svc.pickBestPrimaryWindowRoot();
        try {
            if (root != null) {
                String pkg = root.getPackageName() == null ? "" : root.getPackageName().toString();
                if (com.neuropilot.core.PaymentPolicy.isProtectedPaymentPackage(pkg)) {
                    ZoyaScreenVisionService.markProtectedScreen("Blocked screenshot on protected payment app: " + pkg);
                    return null;
                }
            }
        } finally {
            if (root != null) try { root.recycle(); } catch (Exception ignored) {}
        }
        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        final android.graphics.Bitmap[] outBmp = {null};
        try {
            svc.takeScreenshot(
                android.view.Display.DEFAULT_DISPLAY,
                svc.getMainExecutor(),
                new TakeScreenshotCallback() {
                    @Override
                    public void onSuccess(ScreenshotResult sr) {
                        android.hardware.HardwareBuffer hb = null;
                        try {
                            hb = sr.getHardwareBuffer();
                            android.graphics.Bitmap hw = hb == null ? null : android.graphics.Bitmap.wrapHardwareBuffer(hb, sr.getColorSpace());
                            if (hw != null) {
                                android.graphics.Bitmap soft = hw.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
                                hw.recycle();
                                if (soft != null) {
                                    int w = Math.min(1280, soft.getWidth());
                                    int h = Math.max(1, (w * soft.getHeight()) / Math.max(1, soft.getWidth()));
                                    android.graphics.Bitmap scaled = (w == soft.getWidth())
                                        ? soft
                                        : android.graphics.Bitmap.createScaledBitmap(soft, w, h, true);
                                    if (scaled != soft) soft.recycle();
                                    outBmp[0] = scaled;
                                }
                            }
                        } catch (Throwable ignored) {
                        } finally {
                            if (hb != null) { try { hb.close(); } catch (Throwable ignored) {} }
                            latch.countDown();
                        }
                    }

                    @Override
                    public void onFailure(int errorCode) {
                        latch.countDown();
                    }
                }
            );
            latch.await(2200L, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (Throwable ignored) {}
        return outBmp[0];
    }

    static String extractCleanScreenText() {
        ZoyaAccessibilityService svc = instance;
        if (svc == null) return "";
        AccessibilityNodeInfo root = svc.pickBestPrimaryWindowRoot();
        if (root == null) return "";
        try {
            String pkg = root.getPackageName() == null ? "" : root.getPackageName().toString();
            if (com.neuropilot.core.PaymentPolicy.isProtectedPaymentPackage(pkg)) {
                return "";
            }
            List<String> lines = com.neuropilot.assistant.repair.ScreenText.extract(root, pkg);
            if (lines == null || lines.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            for (String ln : lines) {
                if (ln == null || ln.isBlank()) continue;
                if (sb.length() > 0) sb.append("\n");
                sb.append(ln.trim());
                if (sb.length() > 6000) break;
            }
            return sb.toString().trim();
        } catch (Throwable ignored) {
            return "";
        } finally {
            try { root.recycle(); } catch (Exception ignored) {}
        }
    }

    static String activePackageName() {
        ZoyaAccessibilityService svc = instance;
        if (svc == null) return "";
        AccessibilityNodeInfo root = svc.pickBestPrimaryWindowRoot();
        if (root == null) return "";
        try {
            return root.getPackageName() == null ? "" : root.getPackageName().toString();
        } catch (Throwable ignored) {
            return "";
        } finally {
            try { root.recycle(); } catch (Exception ignored) {}
        }
    }

    static String captureNonProtectedScreenBase64() {
        ZoyaAccessibilityService svc = instance;
        if (svc == null || Build.VERSION.SDK_INT < 30) return "";
        AccessibilityNodeInfo root = svc.pickBestPrimaryWindowRoot();
        try {
            if (root != null) {
                String pkg = root.getPackageName() == null ? "" : root.getPackageName().toString();
                if (com.neuropilot.core.PaymentPolicy.isProtectedPaymentPackage(pkg)) {
                    ZoyaScreenVisionService.markProtectedScreen("Blocked screenshot on protected payment app: " + pkg);
                    return "";
                }
            }
        } finally {
            if (root != null) try { root.recycle(); } catch (Exception ignored) {}
        }
        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        final String[] outB64 = {""};
        try {
            svc.takeScreenshot(
                android.view.Display.DEFAULT_DISPLAY,
                svc.getMainExecutor(),
                new TakeScreenshotCallback() {
                    @Override
                    public void onSuccess(ScreenshotResult sr) {
                        try {
                            android.graphics.Bitmap hw = android.graphics.Bitmap.wrapHardwareBuffer(sr.getHardwareBuffer(), sr.getColorSpace());
                            if (hw != null) {
                                android.graphics.Bitmap soft = hw.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
                                hw.recycle();
                                sr.getHardwareBuffer().close();
                                if (soft != null) {
                                    int w = Math.min(720, soft.getWidth());
                                    int h = Math.max(1, (w * soft.getHeight()) / Math.max(1, soft.getWidth()));
                                    android.graphics.Bitmap scaled = android.graphics.Bitmap.createScaledBitmap(soft, w, h, true);
                                    if (scaled != soft) soft.recycle();
                                    java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                                    scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 72, baos);
                                    scaled.recycle();
                                    outB64[0] = android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP);
                                }
                            }
                        } catch (Throwable ignored) {
                        } finally {
                            latch.countDown();
                        }
                    }

                    @Override
                    public void onFailure(int errorCode) {
                        latch.countDown();
                    }
                }
            );
            latch.await(1800L, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (Throwable ignored) {}
        return outB64[0];
    }
}
