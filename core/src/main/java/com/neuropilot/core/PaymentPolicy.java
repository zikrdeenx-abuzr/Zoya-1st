package com.neuropilot.core;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PaymentPolicy {
    public static final BigDecimal MIN_AMOUNT = new BigDecimal("0.01");
    public static final BigDecimal DEFAULT_PER_TX_LIMIT = new BigDecimal("10000.00");
    public static final BigDecimal DEFAULT_DAILY_LIMIT = new BigDecimal("25000.00");
    public static final long DUPLICATE_WINDOW_MS = 5L * 60L * 1000L;

    private static final Pattern VPA_P = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]*@[A-Za-z0-9][A-Za-z0-9.-]*$");
    private static final Pattern AMOUNT_P = Pattern.compile("^[0-9]{1,6}(\\.[0-9]{1,2})?$");
    private static final Pattern INLINE_VPA_P = Pattern.compile("([A-Za-z0-9][A-Za-z0-9._-]*@[A-Za-z0-9][A-Za-z0-9.-]*)");
    private static final Pattern AMOUNT_TOKEN_P = Pattern.compile(
        "(?:₹|rs\\.?|inr|rupaye|rupees?|रुपये|रुपए|روپے)?\\s*([0-9]{1,6}(?:\\.[0-9]{1,2})?)\\s*(?:₹|rs\\.?|inr|rupaye|rupees?|रुपये|रुपए|روپے)?",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern PAY_INTENT_P = Pattern.compile(
        "(?:\\bpay\\b|\\bsend\\b|\\btransfer\\b|\\bupi\\b|bhejo|bhej\\s*do|payment|rupaye|rupees?|₹|भेजो|भेज\\s*दो|पेमेंट|रुपये|بھیجو|بھیج\\s*دو|پیمنٹ|روپے)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern RECIP_BEFORE_KO = Pattern.compile(
        "(?:^|\\s)([\\p{L}\\p{M}][\\p{L}\\p{M}0-9 ._-]{0,48}?)\\s+(?:ko|को|کو)(?:\\s|$)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern RECIP_AFTER_TO = Pattern.compile(
        "\\bto\\s+([\\p{L}\\p{M}][\\p{L}\\p{M}0-9 ._-]{0,48}?)(?:\\s+(?:on|via|using|through|with|by|rs|inr|rupees?|₹|[0-9])|$)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    public static final Map<String, String> OFFICIAL_UPI_PACKAGES;
    static {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("navi", "com.naviapp");
        m.put("phonepe", "com.phonepe.app");
        m.put("gpay", "com.google.android.apps.nbu.paisa.user");
        m.put("paytm", "net.one97.paytm");
        m.put("bhim", "in.org.npci.upiapp");
        OFFICIAL_UPI_PACKAGES = Collections.unmodifiableMap(m);
    }

    public enum Status {
        CANCELLED,
        FAILED,
        UNKNOWN,
        UNVERIFIED_PROVIDER_SUCCESS
    }

    public record Request(String name, String vpa, String normalizedAmount, BigDecimal amountValue, String note) {}
    public record VoiceExtraction(boolean isPaymentIntent, String recipientQuery, String explicitVpa, String amountStr, String preferredApp, String note) {}
    public record SafetyCheck(boolean allowed, String reason) {}
    public record RecentTransfer(String vpa, String normalizedAmount, long timestampMs) {}
    public record VerificationResult(Status status, String txnRef, String message) {}

    private PaymentPolicy() {}

    public static String normalizeDigits(String input) {
        if (input == null || input.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            if (ch >= '\u0966' && ch <= '\u096f') {
                sb.append((char) ('0' + (ch - '\u0966')));
            } else if (ch >= '\u0660' && ch <= '\u0669') {
                sb.append((char) ('0' + (ch - '\u0660')));
            } else if (ch >= '\u06f0' && ch <= '\u06f9') {
                sb.append((char) ('0' + (ch - '\u06f0')));
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    public static boolean hasUnsafeChars(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isISOControl(c)) return true;
            if ((c >= '\u202a' && c <= '\u202e') || (c >= '\u2066' && c <= '\u2069')) return true;
        }
        return false;
    }

    public static Request validate(String rawName, String rawVpa, String rawAmount, String rawNote, BigDecimal perTxCeiling) {
        String name = rawName == null ? "" : rawName.trim();
        String vpa = rawVpa == null ? "" : rawVpa.trim();
        String amt = normalizeDigits(rawAmount == null ? "" : rawAmount.trim());
        String note = rawNote == null ? "" : rawNote.trim();
        BigDecimal cap = (perTxCeiling == null || perTxCeiling.compareTo(MIN_AMOUNT) < 0) ? DEFAULT_PER_TX_LIMIT : perTxCeiling;

        if (name.isEmpty() || name.length() > 80 || hasUnsafeChars(name)) {
            throw new IllegalArgumentException("Enter a valid recipient name.");
        }
        if (vpa.isEmpty() || vpa.length() > 150 || !VPA_P.matcher(vpa).matches()) {
            throw new IllegalArgumentException("Enter a valid UPI ID format.");
        }
        if (!AMOUNT_P.matcher(amt).matches()) {
            throw new IllegalArgumentException("Enter an amount with up to two decimal places.");
        }
        BigDecimal value = new BigDecimal(amt).setScale(2, RoundingMode.UNNECESSARY);
        if (value.compareTo(MIN_AMOUNT) < 0 || value.compareTo(cap) > 0) {
            throw new IllegalArgumentException("Amount must be between ₹0.01 and ₹" + cap.toPlainString() + ".");
        }
        if (note.length() > 80 || hasUnsafeChars(note)) {
            throw new IllegalArgumentException("Invalid note.");
        }
        return new Request(name, vpa, value.toPlainString(), value, note);
    }

    public static String normalizeAppKey(String rawApp) {
        if (rawApp == null || rawApp.isBlank()) return "chooser";
        String low = rawApp.trim().toLowerCase(Locale.ROOT);
        if (low.contains("navi")) return "navi";
        if (low.contains("phonepe") || low.contains("phone pe")) return "phonepe";
        if (low.contains("gpay") || low.contains("google pay") || low.contains("googlepay")) return "gpay";
        if (low.contains("paytm")) return "paytm";
        if (low.contains("bhim")) return "bhim";
        return "chooser";
    }

    public static String packageForApp(String appKey) {
        String k = normalizeAppKey(appKey);
        return OFFICIAL_UPI_PACKAGES.getOrDefault(k, "");
    }

    public static boolean isProtectedPaymentPackage(String pkg) {
        if (pkg == null || pkg.isBlank()) return false;
        String low = pkg.trim().toLowerCase(Locale.ROOT);
        if (OFFICIAL_UPI_PACKAGES.containsValue(low)) return true;
        return low.contains("npci")
            || low.contains("pinactivity")
            || low.contains("naviapp")
            || low.contains("phonepe")
            || low.contains("paisa")
            || low.contains("paytm")
            || low.contains("bhim");
    }

    public static SafetyCheck evaluateSafety(
        Request req,
        boolean beneficiaryVerified,
        boolean hasUnreconciledLock,
        BigDecimal dailySpentToday,
        BigDecimal dailyLimit,
        BigDecimal perTxLimit,
        List<RecentTransfer> recentTransfers,
        long nowMs
    ) {
        if (req == null) return new SafetyCheck(false, "Invalid payment request.");
        if (hasUnreconciledLock) {
            return new SafetyCheck(false, "Previous transfer is unreconciled. Check your UPI app/bank history and reconcile natively before starting a new payment.");
        }
        if (!beneficiaryVerified) {
            return new SafetyCheck(false, "Beneficiary UPI ID is not verified in Secure Pay Vault. Add and verify beneficiary first.");
        }
        BigDecimal txCap = perTxLimit == null ? DEFAULT_PER_TX_LIMIT : perTxLimit;
        if (req.amountValue().compareTo(txCap) > 0) {
            return new SafetyCheck(false, "Amount exceeds per-transaction limit (₹" + txCap.toPlainString() + ").");
        }
        BigDecimal dayCap = dailyLimit == null ? DEFAULT_DAILY_LIMIT : dailyLimit;
        BigDecimal spent = dailySpentToday == null ? BigDecimal.ZERO : dailySpentToday;
        if (spent.add(req.amountValue()).compareTo(dayCap) > 0) {
            return new SafetyCheck(false, "Amount exceeds daily limit (₹" + dayCap.toPlainString() + ").");
        }
        if (recentTransfers != null) {
            for (RecentTransfer rt : recentTransfers) {
                if (rt == null) continue;
                boolean sameTarget = req.vpa().equalsIgnoreCase(rt.vpa()) && req.normalizedAmount().equals(rt.normalizedAmount());
                if (sameTarget && Math.abs(nowMs - rt.timestampMs()) <= DUPLICATE_WINDOW_MS) {
                    return new SafetyCheck(false, "Duplicate payment blocked: same UPI ID and ₹" + req.normalizedAmount() + " within 5 minutes.");
                }
            }
        }
        return new SafetyCheck(true, "OK");
    }

    public static VoiceExtraction parseVoiceCommand(String rawCommand) {
        if (rawCommand == null || rawCommand.isBlank()) {
            return new VoiceExtraction(false, "", "", "", "", "");
        }
        String text = normalizeDigits(rawCommand.trim());
        if (!PAY_INTENT_P.matcher(text).find()) {
            return new VoiceExtraction(false, "", "", "", "", "");
        }
        String low = text.toLowerCase(Locale.ROOT);
        if (low.contains("how to") || low.contains("kya hai") || low.contains("what is")) {
            return new VoiceExtraction(false, "", "", "", "", "");
        }

        String app = "";
        if (low.contains("navi") || text.contains("नावी") || text.contains("ناوی")) app = "navi";
        else if (low.contains("phonepe") || low.contains("phone pe") || text.contains("फोनपे")) app = "phonepe";
        else if (low.contains("gpay") || low.contains("google pay") || text.contains("गूगल पे")) app = "gpay";
        else if (low.contains("paytm") || text.contains("पेटीएम")) app = "paytm";
        else if (low.contains("bhim") || text.contains("भीम")) app = "bhim";

        String vpa = "";
        Matcher vm = INLINE_VPA_P.matcher(text);
        if (vm.find()) vpa = vm.group(1).trim();

        String amountStr = "";
        String cleanedForAmt = vpa.isEmpty() ? text : text.replace(vpa, " ");
        Matcher am = AMOUNT_TOKEN_P.matcher(cleanedForAmt);
        while (am.find()) {
            String cand = am.group(1);
            if (cand != null && AMOUNT_P.matcher(cand).matches()) {
                BigDecimal val = new BigDecimal(cand);
                if (val.compareTo(MIN_AMOUNT) >= 0) {
                    amountStr = val.setScale(2, RoundingMode.HALF_UP).toPlainString();
                    break;
                }
            }
        }

        String recipient = "";
        Matcher mKo = RECIP_BEFORE_KO.matcher(cleanedForAmt);
        if (mKo.find()) recipient = cleanRecipientToken(mKo.group(1));
        if (recipient.isEmpty()) {
            Matcher mTo = RECIP_AFTER_TO.matcher(cleanedForAmt);
            if (mTo.find()) recipient = cleanRecipientToken(mTo.group(1));
        }
        if (recipient.isEmpty() && !vpa.isEmpty()) {
            recipient = vpa.substring(0, vpa.indexOf('@'));
        }

        boolean validIntent = !amountStr.isEmpty() || !vpa.isEmpty() || !recipient.isEmpty();
        return new VoiceExtraction(validIntent, recipient, vpa, amountStr, app, "");
    }

    private static String cleanRecipientToken(String raw) {
        if (raw == null) return "";
        return raw.trim()
            .replaceFirst("(?i)^(?:zoya|jarvis|hey\\s+zoya|please|zara|abhi|mujhe|mere|navi|phonepe|gpay|paytm|bhim|upi|pay|send|transfer|se|par|pe|via|on|से|पर|بھیجو|پے)\\s+", "")
            .replaceFirst("(?i)^(?:zoya|jarvis|please|navi|phonepe|gpay|paytm|bhim|se|via|par|pe)\\s+", "")
            .trim();
    }

    public static VerificationResult classifyUpiResult(int resultCode, String responseString) {
        if (responseString == null || responseString.isBlank()) {
            if (resultCode == 0) {
                return new VerificationResult(Status.UNKNOWN, "", "UPI app returned without status. Verify in your UPI app/bank before retrying.");
            }
            return new VerificationResult(Status.UNKNOWN, "", "No verifiable UPI response returned. Check UPI app/bank history.");
        }
        String statusVal = "";
        String txnRef = "";
        for (String pair : responseString.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String k = pair.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            String v = pair.substring(eq + 1).trim();
            if ("status".equals(k)) statusVal = v.toUpperCase(Locale.ROOT);
            else if ("txnref".equals(k) || "approvalrefno".equals(k) || "txnid".equals(k)) {
                if (txnRef.isEmpty() && !v.isEmpty()) txnRef = v;
            }
        }
        if ("FAILURE".equals(statusVal) || "FAILED".equals(statusVal)) {
            return new VerificationResult(Status.FAILED, txnRef, "UPI app reported FAILED. Confirm in bank history before any retry.");
        }
        if ("CANCELLED".equals(statusVal) || "CANCELED".equals(statusVal)) {
            return new VerificationResult(Status.CANCELLED, txnRef, "UPI payment was cancelled.");
        }
        if ("SUCCESS".equals(statusVal) && !txnRef.isEmpty()) {
            return new VerificationResult(Status.UNVERIFIED_PROVIDER_SUCCESS, txnRef, "UPI app returned reference " + txnRef + ". Confirm actual debit/credit in your UPI app or bank statement.");
        }
        return new VerificationResult(Status.UNKNOWN, txnRef, "Unverified UPI outcome. Do not retry until checked in your UPI app or bank.");
    }
}
