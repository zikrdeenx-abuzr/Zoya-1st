package com.neuropilot.assistant;

import android.content.Context;
import android.content.Intent;
import com.neuropilot.core.PaymentPolicy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

final class ZoyaPaymentEngine {
    private ZoyaPaymentEngine() {}

    static String packageForApp(String appName) {
        return PaymentPolicy.packageForApp(appName);
    }

    static Map<String, String> parsePayees(AbuzarVault vault) {
        Map<String, String> map = new LinkedHashMap<>();
        if (vault == null) return map;
        String raw = vault.savedPayees();
        if (raw == null || raw.isBlank()) return map;
        for (String line : raw.split("\n")) {
            String t = line.trim();
            int sep = t.indexOf("=>");
            if (sep <= 0) sep = t.indexOf("=");
            if (sep <= 0) continue;
            String k = t.substring(0, sep).trim().toLowerCase(Locale.ROOT);
            int adv = (sep + 1 < t.length() && t.charAt(sep + 1) == '>') ? 2 : 1;
            String v = t.substring(sep + adv).trim();
            if (!k.isEmpty() && !v.isEmpty()) map.put(k, v);
        }
        return map;
    }

    static String handleVoicePaymentCommand(Context ctx, AbuzarVault vault, ZoyaCommController commCtrl, String rawCommand) {
        PaymentPolicy.VoiceExtraction ext = PaymentPolicy.parseVoiceCommand(rawCommand);
        if (!ext.isPaymentIntent()) return null;
        if (ext.amountStr().isEmpty() && ext.explicitVpa().isEmpty() && ext.recipientQuery().isEmpty()) {
            return null;
        }
        double amt = 0.0;
        if (!ext.amountStr().isEmpty()) {
            try { amt = Double.parseDouble(ext.amountStr()); } catch (Exception ignored) {}
        }
        return startUpiPayment(ctx, vault, commCtrl, ext.recipientQuery(), amt, ext.explicitVpa(), ext.preferredApp(), ext.note());
    }

    static String startUpiPayment(
        Context ctx,
        AbuzarVault vault,
        ZoyaCommController commCtrl,
        String recipient,
        double amount,
        String explicitUpiId,
        String preferredApp,
        String note
    ) {
        if (vault != null && vault.isPublicUserMode()) {
            return "Payment console sirf Owner Private Mode mein allowed hai. Pehle Private (Boss) mode unlock karein.";
        }
        if (!Double.isFinite(amount) || amount <= 0.0) {
            return "Payment ke liye sahi amount (₹0.01 se upar) batayein, jaise 500 rupaye.";
        }

        SecurePayStore store = new SecurePayStore(ctx);
        if (store.isUnreconciled()) {
            openSecurePayConsole(ctx, "", "", "", "", preferredApp);
            return "Pichla UPI payment abhi unreconciled (unverified) hai. Secure Pay Console khol diya hai — pehle apne UPI app/bank mein status verify karke reconcile karein, dubara payment retry na karein.";
        }

        String rec = recipient == null ? "" : recipient.trim();
        String vpa = explicitUpiId == null ? "" : explicitUpiId.trim();
        String resolvedName = rec;

        if (vpa.isEmpty() && !rec.isEmpty()) {
            SecurePayStore.Beneficiary verified = store.findVerifiedByQuery(rec);
            if (verified != null) {
                resolvedName = verified.getName();
                vpa = verified.getVpa();
            } else {
                Map<String, String> legacy = parsePayees(vault);
                String low = rec.toLowerCase(Locale.ROOT);
                for (Map.Entry<String, String> en : legacy.entrySet()) {
                    if (en.getKey().equals(low) || en.getKey().contains(low) || low.contains(en.getKey())) {
                        vpa = en.getValue();
                        break;
                    }
                }
            }
        }

        BigDecimal bdAmt = BigDecimal.valueOf(amount).setScale(2, RoundingMode.HALF_UP);
        String amtStr = bdAmt.toPlainString();
        String appChoice = (preferredApp != null && !preferredApp.isBlank())
            ? PaymentPolicy.normalizeAppKey(preferredApp)
            : store.preferredApp();
        String cleanNote = note == null ? "" : note.trim();

        openSecurePayConsole(ctx, resolvedName, vpa, amtStr, cleanNote, appChoice);

        if (vpa.isEmpty()) {
            String msg = "Secure Pay Console khol diya hai (₹" + amtStr + "). '" + rec + "' ke liye verified UPI ID abhi save nahi hai — Beneficiaries mein add & verify karke confirm karein.";
            AbuzarBus.log("sys", msg);
            return msg;
        }

        boolean isVerified = store.isVerifiedBeneficiary(vpa);
        String msg = isVerified
            ? ("Secure Pay Console khol diya hai: ₹" + amtStr + " → " + resolvedName + " (" + vpa + ") via " + appChoice.toUpperCase(Locale.ROOT) + ". Details review karke Biometric confirm karein aur UPI app mein PIN daalein.")
            : ("Secure Pay Console khol diya hai: ₹" + amtStr + " → " + vpa + ". Pehle Beneficiaries mein is UPI ID ko verify karein, phir Biometric confirm ke baad official UPI app khulega.");
        AbuzarBus.log("sys", msg);
        return msg;
    }

    static void openSecurePayConsole(Context ctx, String name, String vpa, String amount, String note, String appKey) {
        Intent i = new Intent(ctx, SecurePayActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (name != null && !name.isBlank()) i.putExtra(SecurePayActivity.EXTRA_NAME, name.trim());
        if (vpa != null && !vpa.isBlank()) i.putExtra(SecurePayActivity.EXTRA_VPA, vpa.trim());
        if (amount != null && !amount.isBlank()) i.putExtra(SecurePayActivity.EXTRA_AMOUNT, amount.trim());
        if (note != null && !note.isBlank()) i.putExtra(SecurePayActivity.EXTRA_NOTE, note.trim());
        if (appKey != null && !appKey.isBlank()) i.putExtra(SecurePayActivity.EXTRA_APP, appKey.trim());
        try {
            ctx.startActivity(i);
        } catch (Exception e) {
            AbuzarBus.log("sys", "SecurePayActivity launch error: " + e.getMessage());
        }
    }
}
