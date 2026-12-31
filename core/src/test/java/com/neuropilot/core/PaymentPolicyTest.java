package com.neuropilot.core;

import java.math.BigDecimal;
import java.util.List;

public final class PaymentPolicyTest {
    private static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError("FAIL: " + msg);
    }

    public static void main(String[] args) {
        var req = PaymentPolicy.validate("Brother", "brother@okhdfcbank", "500", "Family", PaymentPolicy.DEFAULT_PER_TX_LIMIT);
        check("500.00".equals(req.normalizedAmount()), "normalizes rupees to 2 decimal places");

        var paise = PaymentPolicy.validate("Brother", "brother@bank", "0.01", "", PaymentPolicy.DEFAULT_PER_TX_LIMIT);
        check("0.01".equals(paise.normalizedAmount()), "accepts 0.01");

        var hindiDigits = PaymentPolicy.validate("Rahul", "rahul@upi", "५००", "", PaymentPolicy.DEFAULT_PER_TX_LIMIT);
        check("500.00".equals(hindiDigits.normalizedAmount()), "normalizes Devanagari digits");

        var urduDigits = PaymentPolicy.validate("Ali", "ali@upi", "۲۵۰", "", PaymentPolicy.DEFAULT_PER_TX_LIMIT);
        check("250.00".equals(urduDigits.normalizedAmount()), "normalizes Urdu digits");

        for (String badAmt : new String[]{"0", "-1", "10000.01", "1e2", "NaN", "1.001", "1,000", "+1", "1."}) {
            boolean threw = false;
            try { PaymentPolicy.validate("Brother", "sample@bank", badAmt, "", PaymentPolicy.DEFAULT_PER_TX_LIMIT); }
            catch (IllegalArgumentException e) { threw = true; }
            check(threw, "rejects invalid amount: " + badAmt);
        }

        for (String badVpa : new String[]{"", "a@", "a@b@c", "a&am=5@b", "a b@c"}) {
            boolean threw = false;
            try { PaymentPolicy.validate("Brother", badVpa, "100", "", PaymentPolicy.DEFAULT_PER_TX_LIMIT); }
            catch (IllegalArgumentException e) { threw = true; }
            check(threw, "rejects invalid VPA: " + badVpa);
        }

        boolean bidiThrew = false;
        try { PaymentPolicy.validate("x\u202eabc", "sample@bank", "100", "", PaymentPolicy.DEFAULT_PER_TX_LIMIT); }
        catch (IllegalArgumentException e) { bidiThrew = true; }
        check(bidiThrew, "rejects bidi spoofing");

        var en = PaymentPolicy.parseVoiceCommand("Pay 250 to Brother on Navi");
        check(en.isPaymentIntent() && "250.00".equals(en.amountStr()) && "Brother".equals(en.recipientQuery()) && "navi".equals(en.preferredApp()), "English extraction");

        var hing = PaymentPolicy.parseVoiceCommand("Rahul ko 500 rupaye bhejo PhonePe se");
        check(hing.isPaymentIntent() && "500.00".equals(hing.amountStr()) && "Rahul".equals(hing.recipientQuery()) && "phonepe".equals(hing.preferredApp()), "Hinglish extraction");

        var hi = PaymentPolicy.parseVoiceCommand("राहुल को ५०० रुपये भेजो नावी से");
        check(hi.isPaymentIntent() && "500.00".equals(hi.amountStr()) && "राहुल".equals(hi.recipientQuery()) && "navi".equals(hi.preferredApp()), "Hindi extraction");

        var ur = PaymentPolicy.parseVoiceCommand("بھائی کو ۲۵۰ روپے بھیجو");
        check(ur.isPaymentIntent() && "250.00".equals(ur.amountStr()) && "بھائی".equals(ur.recipientQuery()), "Urdu extraction");

        var vpaCmd = PaymentPolicy.parseVoiceCommand("Send 150 to demo@okicici via GPay");
        check(vpaCmd.isPaymentIntent() && "demo@okicici".equals(vpaCmd.explicitVpa()) && "150.00".equals(vpaCmd.amountStr()) && "gpay".equals(vpaCmd.preferredApp()), "Inline VPA extraction");

        long now = 1_700_000_000_000L;
        check(!PaymentPolicy.evaluateSafety(req, false, false, BigDecimal.ZERO, PaymentPolicy.DEFAULT_DAILY_LIMIT, PaymentPolicy.DEFAULT_PER_TX_LIMIT, List.of(), now).allowed(), "blocks unverified beneficiary");
        check(!PaymentPolicy.evaluateSafety(req, true, true, BigDecimal.ZERO, PaymentPolicy.DEFAULT_DAILY_LIMIT, PaymentPolicy.DEFAULT_PER_TX_LIMIT, List.of(), now).allowed(), "blocks unreconciled lock");
        check(!PaymentPolicy.evaluateSafety(req, true, false, new BigDecimal("24600.00"), PaymentPolicy.DEFAULT_DAILY_LIMIT, PaymentPolicy.DEFAULT_PER_TX_LIMIT, List.of(), now).allowed(), "blocks exceeding daily limit");
        var dup = List.of(new PaymentPolicy.RecentTransfer("brother@okhdfcbank", "500.00", now - 60_000L));
        check(!PaymentPolicy.evaluateSafety(req, true, false, BigDecimal.ZERO, PaymentPolicy.DEFAULT_DAILY_LIMIT, PaymentPolicy.DEFAULT_PER_TX_LIMIT, dup, now).allowed(), "blocks duplicate transfer within 5 min");
        check(PaymentPolicy.evaluateSafety(req, true, false, BigDecimal.ZERO, PaymentPolicy.DEFAULT_DAILY_LIMIT, PaymentPolicy.DEFAULT_PER_TX_LIMIT, List.of(), now).allowed(), "allows valid verified transfer");

        check("com.naviapp".equals(PaymentPolicy.packageForApp("navi")), "Navi package");
        check("in.org.npci.upiapp".equals(PaymentPolicy.packageForApp("bhim")), "BHIM package");
        check(PaymentPolicy.isProtectedPaymentPackage("com.naviapp"), "Detects Navi as protected payment app");
        check(PaymentPolicy.isProtectedPaymentPackage("org.npci.upi.security.pinactivitycomponent"), "Detects NPCI PIN screen");

        check(PaymentPolicy.classifyUpiResult(0, "").status() == PaymentPolicy.Status.UNKNOWN, "Empty result stays UNKNOWN");
        check(PaymentPolicy.classifyUpiResult(-1, "Status=FAILURE&txnRef=123").status() == PaymentPolicy.Status.FAILED, "Explicit FAILURE");
        check(PaymentPolicy.classifyUpiResult(-1, "Status=SUCCESS&txnRef=ABC123").status() == PaymentPolicy.Status.UNVERIFIED_PROVIDER_SUCCESS, "Success with ref still requires verification");
        check(PaymentPolicy.classifyUpiResult(-1, "Status=SUCCESS").status() == PaymentPolicy.Status.UNKNOWN, "Success without txnRef stays UNKNOWN");

        System.out.println("PaymentPolicyTest: ALL 26 ASSERTIONS PASSED");
    }
}
