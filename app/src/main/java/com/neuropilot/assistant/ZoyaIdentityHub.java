package com.neuropilot.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

final class ZoyaIdentityHub {
    private ZoyaIdentityHub() {}

    private static int px(Activity act, int dp) {
        return Math.round(dp * act.getResources().getDisplayMetrics().density);
    }

    private static GradientDrawable boxBg(Activity act, int fill, int stroke, int radDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setStroke(2, stroke);
        d.setCornerRadius(px(act, radDp));
        return d;
    }

    private static TextView label(Activity act, String txt, int color, float sp, boolean bold) {
        TextView tv = new TextView(act);
        tv.setText(txt);
        tv.setTextColor(color);
        tv.setTextSize(sp);
        if (bold) tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(px(act, 2), px(act, 8), px(act, 2), px(act, 3));
        return tv;
    }

    private static EditText styledField(Activity act, String hint, String value, int minLines, int maxLines) {
        EditText et = new EditText(act);
        et.setHint(hint);
        et.setText(value == null ? "" : value);
        et.setHintTextColor(0xFF7FA5B8);
        et.setTextColor(0xFFEAF9FF);
        et.setTextSize(13.5f);
        et.setBackground(boxBg(act, 0xFF071620, 0xFF1A4357, 12));
        et.setPadding(px(act, 12), px(act, 9), px(act, 12), px(act, 9));
        if (minLines <= 1 && maxLines <= 1) {
            et.setSingleLine(true);
        } else {
            et.setSingleLine(false);
            et.setMinLines(minLines);
            et.setMaxLines(maxLines);
            et.setGravity(Gravity.TOP | Gravity.START);
        }
        return et;
    }

    private static Button pill(Activity act, String txt, int bg, int fg, int stroke, Runnable onClick) {
        Button b = new Button(act);
        b.setText(txt);
        b.setAllCaps(false);
        b.setTextSize(12.5f);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextColor(fg);
        b.setBackground(boxBg(act, bg, stroke, 16));
        b.setPadding(px(act, 10), px(act, 6), px(act, 10), px(act, 6));
        b.setOnClickListener(v -> onClick.run());
        return b;
    }

    static void maybeShowPublicOnboarding(Activity act, AbuzarVault vault, Runnable onSaved) {
        if (!vault.isPublicUserMode()) return;
        if (!vault.publicUserName().isEmpty() || vault.isPublicOnboardingDone()) return;
        showPublicUserDialog(act, vault, true, onSaved);
    }

    static void showPublicUserDialog(Activity act, AbuzarVault vault, boolean firstTime, Runnable onSaved) {
        ScrollView sc = new ScrollView(act);
        sc.setBackgroundColor(0xFF061014);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(act, 16), px(act, 14), px(act, 16), px(act, 14));

        TextView banner = new TextView(act);
        banner.setText(firstTime
            ? "नमस्ते! मैं Zoya हूँ — मुझे " + vault.bossName() + " ने डिज़ाइन किया है। अपने बारे में बताइए ताकि मैं आपके नाम से आपकी मदद कर सकूँ।"
            : "कोई भी नया यूज़र यहाँ अपना नाम और अपने लक्ष्य भर सकता है। Zoya उनसे उनके नाम से बात करेगी और Creator (" + vault.bossName() + ") की प्राइवेट जानकारी पूरी तरह गुप्त रखेगी।");
        banner.setTextColor(0xFFBDF4FF);
        banner.setTextSize(12.5f);
        banner.setBackground(boxBg(act, 0xFF0A2230, 0xFF22D3EE, 12));
        banner.setPadding(px(act, 11), px(act, 9), px(act, 11), px(act, 9));
        box.addView(banner);

        final AlertDialog[] dlgRef = new AlertDialog[1];

        if (firstTime) {
            Button iAmOwnerBtn = pill(
                act,
                "👑 मैं Owner हूँ (" + vault.bossName() + ") — Owner Mode खोलें",
                0xFF2E175C,
                0xFFF3E8FF,
                0xFFC084FC,
                () -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    if (vault.ownerPin().isEmpty()) {
                        vault.setPublicUserMode(false);
                        vault.setPublicOnboardingDone(true);
                        AbuzarBus.log("sys", "👑 Welcome back Boss " + vault.bossName() + "! Owner Personal Mode ON.");
                        if (onSaved != null) onSaved.run();
                        openOwnerPersonalBox(act, vault, onSaved);
                    } else {
                        openOwnerPersonalBox(act, vault, onSaved);
                    }
                }
            );
            LinearLayout.LayoutParams obLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(act, 44));
            obLp.topMargin = px(act, 10);
            iAmOwnerBtn.setLayoutParams(obLp);
            box.addView(iAmOwnerBtn);
        }

        final boolean[] pubMode = {firstTime || vault.isPublicUserMode()};
        if (!firstTime) {
            Button modeBtn = pill(
                act,
                pubMode[0] ? "🌍 Active Mode: PUBLIC MODE (Tap for Private Owner)" : "🔒 Active Mode: PRIVATE OWNER (Tap for Public Mode)",
                pubMode[0] ? 0xFF0B464F : 0xFF2C1E59,
                pubMode[0] ? 0xFF67E8F9 : 0xFFE9D5FF,
                pubMode[0] ? 0xFF22D3EE : 0xFFA855F7,
                () -> {}
            );
            LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(act, 44));
            mbLp.topMargin = px(act, 10);
            modeBtn.setLayoutParams(mbLp);
            modeBtn.setOnClickListener(v -> {
                if (pubMode[0] && !vault.ownerPin().isEmpty()) {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    openOwnerPersonalBox(act, vault, onSaved);
                    return;
                }
                pubMode[0] = !pubMode[0];
                modeBtn.setText(pubMode[0] ? "🌍 Active Mode: PUBLIC MODE (Tap for Private Owner)" : "🔒 Active Mode: PRIVATE OWNER (Tap for Public Mode)");
                modeBtn.setBackground(boxBg(act, pubMode[0] ? 0xFF0B464F : 0xFF2C1E59, pubMode[0] ? 0xFF22D3EE : 0xFFA855F7, 16));
                modeBtn.setTextColor(pubMode[0] ? 0xFF67E8F9 : 0xFFE9D5FF);
            });
            box.addView(modeBtn);
        }

        box.addView(label(act, "1. आपका नाम क्या है? (User Name)", 0xFF8BE9FD, 12.5f, true));
        EditText nameEt = styledField(act, "जैसे: Rahul / Ayesha / आपका नाम...", vault.publicUserName(), 1, 1);
        box.addView(nameEt);

        box.addView(label(act, "2. आप क्या करते हैं? (Profession / Role)", 0xFF8BE9FD, 12.5f, true));
        EditText roleEt = styledField(act, "जैसे: Student, Developer, Business, Creator...", vault.publicUserRole(), 1, 1);
        box.addView(roleEt);

        box.addView(label(act, "3. आप क्या करना चाहते हैं? (Goals & Zoya से क्या मदद चाहिए)", 0xFF8BE9FD, 12.5f, true));
        EditText goalEt = styledField(act, "जैसे: पढ़ाई में मदद, कोडिंग सीखना, रोज़ के काम और रिमाइंडर...", vault.publicUserGoals(), 3, 5);
        box.addView(goalEt);

        box.addView(label(act, "4. शहर और पसंदीदा भाषा (City & Language)", 0xFF8BE9FD, 12.5f, true));
        EditText cityEt = styledField(act, "जैसे: Delhi · Hindi / Hinglish", vault.publicUserCity(), 1, 1);
        box.addView(cityEt);

        Button inspectBtn = pill(act, "👁️ Zoya अभी मेरे बारे में क्या जानती है?", 0xFF102A3A, 0xFF34F2FF, 0xFF1F5D75, () -> showKnowledgeSummaryDialog(act, vault));
        LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(act, 42));
        ibLp.topMargin = px(act, 12);
        inspectBtn.setLayoutParams(ibLp);
        box.addView(inspectBtn);

        sc.addView(box);
        dlgRef[0] = new AlertDialog.Builder(act)
            .setTitle(firstTime ? "👋 Welcome to Zoya AI — अपना परिचय दें" : "👤 User Profile (Public Mode)")
            .setView(sc)
            .setPositiveButton("Save Profile", (d, w) -> {
                vault.setPublicUserMode(pubMode[0]);
                vault.setPublicUserName(nameEt.getText().toString());
                vault.setPublicUserRole(roleEt.getText().toString());
                vault.setPublicUserGoals(goalEt.getText().toString());
                vault.setPublicUserCity(cityEt.getText().toString());
                vault.setPublicOnboardingDone(true);
                String activeUser = vault.activeSpeakerName();
                AbuzarBus.log("sys", "👤 Profile saved! Active mode: " + (vault.isPublicUserMode() ? "Public User (" + activeUser + ")" : "Owner Personal (" + vault.bossName() + ")"));
                if (onSaved != null) onSaved.run();
            })
            .setNeutralButton("👑 Owner Box", (d, w) -> openOwnerPersonalBox(act, vault, onSaved))
            .setNegativeButton("Close", null)
            .show();
    }

    static void authenticateOwner(Activity act, AbuzarVault vault, String title, Runnable onSuccess) {
        if (vault.fingerprintLockEnabled() && Build.VERSION.SDK_INT >= 29) {
            try {
                CancellationSignal sig = new CancellationSignal();
                BiometricPrompt.Builder b = new BiometricPrompt.Builder(act)
                    .setTitle(title)
                    .setSubtitle("Sirf Owner (" + vault.bossName() + ") ke Fingerprint / Screen Lock se unlock hoga");
                if (Build.VERSION.SDK_INT >= 30) {
                    b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
                } else {
                    b.setNegativeButton("Use PIN / Questions", act.getMainExecutor(), (d, w) -> fallbackPinOrQuestions(act, vault, title, onSuccess));
                }
                b.build().authenticate(sig, act.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        AbuzarBus.lastBossManualVerifyMs = android.os.SystemClock.elapsedRealtime();
                        AbuzarBus.log("sys", "👆 Owner Fingerprint Verified (" + vault.bossName() + ")");
                        if (onSuccess != null) onSuccess.run();
                    }

                    @Override
                    public void onAuthenticationError(int errorCode, CharSequence errString) {
                        if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS
                            || errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT
                            || errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE) {
                            fallbackPinOrQuestions(act, vault, title, onSuccess);
                        }
                    }
                });
                return;
            } catch (RuntimeException ignored) {}
        }
        fallbackPinOrQuestions(act, vault, title, onSuccess);
    }

    private static void fallbackPinOrQuestions(Activity act, AbuzarVault vault, String title, Runnable onSuccess) {
        String savedPin = vault.ownerPin();
        int qCnt = vault.securityQuestionCount();
        if (!savedPin.isEmpty()) {
            EditText pinEt = new EditText(act);
            pinEt.setHint("Enter Owner PIN");
            pinEt.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            pinEt.setSingleLine(true);
            AlertDialog.Builder ab = new AlertDialog.Builder(act)
                .setTitle("🔒 " + title)
                .setMessage("Owner (" + vault.bossName() + ") verify karne ke liye PIN daalein:")
                .setView(pinEt)
                .setPositiveButton("Unlock", (d, w) -> {
                    if (savedPin.equals(pinEt.getText().toString().trim())) {
                        AbuzarBus.lastBossManualVerifyMs = android.os.SystemClock.elapsedRealtime();
                        if (onSuccess != null) onSuccess.run();
                    } else {
                        AbuzarBus.log("sys", "🔒 Wrong Owner PIN.");
                    }
                })
                .setNegativeButton("Cancel", null);
            if (qCnt > 0) {
                ab.setNeutralButton("Security Questions", (d, w) -> showSecurityQuestionsChallenge(act, vault, onSuccess));
            }
            ab.show();
            return;
        }
        if (qCnt > 0) {
            showSecurityQuestionsChallenge(act, vault, onSuccess);
            return;
        }
        if (onSuccess != null) onSuccess.run();
    }

    static void showSecurityQuestionsChallenge(Activity act, AbuzarVault vault, Runnable onSuccess) {
        ScrollView sc = new ScrollView(act);
        sc.setBackgroundColor(0xFF061014);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(act, 16), px(act, 14), px(act, 16), px(act, 14));

        List<Integer> activeIdx = new ArrayList<>();
        List<EditText> ansInputs = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            String q = vault.securityQuestion(i);
            if (!q.isEmpty() && !vault.securityAnswer(i).isEmpty()) {
                activeIdx.add(i);
                box.addView(label(act, "Q" + activeIdx.size() + ": " + q, 0xFF8BE9FD, 12.5f, true));
                EditText aEt = styledField(act, "Apna secret jawab likhein...", "", 1, 1);
                box.addView(aEt);
                ansInputs.add(aEt);
            }
        }
        if (activeIdx.isEmpty()) {
            if (onSuccess != null) onSuccess.run();
            return;
        }
        sc.addView(box);
        new AlertDialog.Builder(act)
            .setTitle("🛡️ Boss Security Questions Verify")
            .setView(sc)
            .setPositiveButton("Verify Boss", (d, w) -> {
                int correct = 0;
                for (int k = 0; k < activeIdx.size(); k++) {
                    if (vault.verifySecurityAnswer(activeIdx.get(k), ansInputs.get(k).getText().toString())) {
                        correct++;
                    }
                }
                if (correct == activeIdx.size()) {
                    AbuzarBus.lastBossManualVerifyMs = android.os.SystemClock.elapsedRealtime();
                    AbuzarBus.log("sys", "✅ All Security Questions matched! Boss " + vault.bossName() + " verified.");
                    if (onSuccess != null) onSuccess.run();
                } else {
                    AbuzarBus.log("sys", "🔒 Security Question mismatch (" + correct + "/" + activeIdx.size() + "). Access denied.");
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    static void showSecurityQuestionsSetup(Activity act, AbuzarVault vault) {
        ScrollView sc = new ScrollView(act);
        sc.setBackgroundColor(0xFF061014);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(act, 16), px(act, 14), px(act, 16), px(act, 14));

        TextView info = new TextView(act);
        info.setText("🛡️ Apne 3 se 5 personal security sawal aur jawab set karein. Agar voice ya fingerprint available na ho, ya koi dusra khud ko Boss bole, toh Zoya in sawalon se asli Boss ko pehchan legi.");
        info.setTextColor(0xFFCFFAFE);
        info.setTextSize(12.2f);
        info.setBackground(boxBg(act, 0xFF0A2230, 0xFF22D3EE, 12));
        info.setPadding(px(act, 11), px(act, 9), px(act, 11), px(act, 9));
        box.addView(info);

        String[] defaultHints = {
            "Sawal 1 (jaise: Mera secret nickname kya hai?)",
            "Sawal 2 (jaise: Mera sabse pasandeeda shehar ya jagah?)",
            "Sawal 3 (jaise: Meri favorite movie ya book ka naam?)",
            "Sawal 4 (jaise: Mera secret code word kya hai?)",
            "Sawal 5 (jaise: Mere sabse khaas dost ka naam?)"
        };
        EditText[] qEts = new EditText[5];
        EditText[] aEts = new EditText[5];
        for (int i = 0; i < 5; i++) {
            box.addView(label(act, "Security Question " + (i + 1), 0xFFC084FC, 12f, true));
            qEts[i] = styledField(act, defaultHints[i], vault.securityQuestion(i + 1), 1, 1);
            aEts[i] = styledField(act, "Secret Jawab " + (i + 1) + " (AES-256 encrypted)", vault.securityAnswer(i + 1), 1, 1);
            box.addView(qEts[i]);
            box.addView(aEts[i]);
        }
        sc.addView(box);
        new AlertDialog.Builder(act)
            .setTitle("🛡️ Setup 3–5 Boss Security Questions")
            .setView(sc)
            .setPositiveButton("Save Questions", (d, w) -> {
                for (int i = 0; i < 5; i++) {
                    vault.setSecurityQA(i + 1, qEts[i].getText().toString(), aEts[i].getText().toString());
                }
                AbuzarBus.log("sys", "🛡️ Saved " + vault.securityQuestionCount() + " encrypted Boss security questions.");
            })
            .setNegativeButton("Close", null)
            .show();
    }

    static void openOwnerPersonalBox(Activity act, AbuzarVault vault, Runnable onSaved) {
        authenticateOwner(act, vault, "Owner Personal Box Unlock", () -> showOwnerBoxForm(act, vault, onSaved));
    }

    private static void showOwnerBoxForm(Activity act, AbuzarVault vault, Runnable onSaved) {
        ScrollView sc = new ScrollView(act);
        sc.setBackgroundColor(0xFF061014);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(act, 16), px(act, 14), px(act, 16), px(act, 14));

        TextView hdr = new TextView(act);
        hdr.setText("👑 यह सिर्फ़ आपके (Owner & Creator) के लिए अलग Personal Box है। यहाँ आपकी डिटेल, Zoya को क्यों और कैसे बनाया गया — सब AES-GCM एन्क्रिप्टेड सेव रहेगा।");
        hdr.setTextColor(0xFFF3E8FF);
        hdr.setTextSize(12.5f);
        hdr.setBackground(boxBg(act, 0xFF231442, 0xFFA855F7, 12));
        hdr.setPadding(px(act, 11), px(act, 9), px(act, 11), px(act, 9));
        box.addView(hdr);

        final boolean[] ownerActive = {!vault.isPublicUserMode()};
        Button switchBtn = pill(
            act,
            ownerActive[0] ? "🔒 Mode: PRIVATE OWNER ON (Sirf Boss Mohammed Faheem)" : "🌍 Mode: PUBLIC MODE ON (No Boss Access · Tap for Private)",
            ownerActive[0] ? 0xFF0D4A3A : 0xFF0E3B4F,
            ownerActive[0] ? 0xFF6EE7B7 : 0xFF7DD3FC,
            ownerActive[0] ? 0xFF22E5A8 : 0xFF38BDF8,
            () -> {}
        );
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(act, 44));
        swLp.topMargin = px(act, 10);
        switchBtn.setLayoutParams(swLp);
        switchBtn.setOnClickListener(v -> {
            ownerActive[0] = !ownerActive[0];
            switchBtn.setText(ownerActive[0] ? "🔒 Mode: PRIVATE OWNER ON (Sirf Boss Mohammed Faheem)" : "🌍 Mode: PUBLIC MODE ON (No Boss Access · Tap for Private)");
            switchBtn.setBackground(boxBg(act, ownerActive[0] ? 0xFF0D4A3A : 0xFF0E3B4F, ownerActive[0] ? 0xFF22E5A8 : 0xFF38BDF8, 16));
            switchBtn.setTextColor(ownerActive[0] ? 0xFF6EE7B7 : 0xFF7DD3FC);
        });
        box.addView(switchBtn);

        box.addView(label(act, "1. Owner & Creator Name (स्थायी नाम)", 0xFFC084FC, 12.5f, true));
        EditText ownerEt = styledField(act, "Mohammed Faheem", vault.bossName(), 1, 1);
        box.addView(ownerEt);

        box.addView(label(act, "2. मेरे बारे में (About Creator — जो Zoya सबको बता सकती है)", 0xFFC084FC, 12.5f, true));
        EditText bioEt = styledField(act, "आप कौन हैं, आपका विज़न और परिचय...", vault.creatorBio(), 3, 5);
        box.addView(bioEt);

        box.addView(label(act, "3. मैंने Zoya को क्यों बनाया? (Why I Built Zoya)", 0xFFC084FC, 12.5f, true));
        EditText whyEt = styledField(act, "Zoya को बनाने का असली मकसद और कारण...", vault.whyBuiltZoya(), 3, 5);
        box.addView(whyEt);

        box.addView(label(act, "4. मैंने Zoya को कैसे बनाया? (How I Built Zoya)", 0xFFC084FC, 12.5f, true));
        EditText howEt = styledField(act, "टेक्नोलॉजी, AI मॉडल्स, वॉइस लॉक, होलोग्राम और मेहनत...", vault.howBuiltZoya(), 3, 5);
        box.addView(howEt);

        box.addView(label(act, "5. मेरी पर्सनल डिटेल्स — OWNER ONLY (सिर्फ़ बॉस के लिए, Public में गुप्त)", 0xFFF472B6, 12.5f, true));
        EditText privEt = styledField(act, "आपकी निजी पसंद, रूटीन, लक्ष्य, सीक्रेट डिटेल्स जो सिर्फ़ आपको पता रहें...", vault.ownerPrivateDetails(), 3, 6);
        box.addView(privEt);

        box.addView(label(act, "6. Owner Box Lock PIN (वैकल्पिक — Public करने से पहले PIN लगाएँ)", 0xFFFACC15, 12.5f, true));
        EditText pinEt = styledField(act, "4-digit PIN (खाली छोड़ें तो लॉक नहीं लगेगा)", vault.ownerPin(), 1, 1);
        pinEt.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        box.addView(pinEt);

        final boolean[] fpOn = {vault.fingerprintLockEnabled()};
        Button fpToggleBtn = pill(
            act,
            fpOn[0] ? "👆 Hardware Fingerprint Lock: ON ✓ (Owner Only)" : "👆 Hardware Fingerprint Lock: OFF (Tap to Enable)",
            fpOn[0] ? 0xFF0E4A3A : 0xFF281A3A,
            fpOn[0] ? 0xFF6EE7B7 : 0xFFE9D5FF,
            fpOn[0] ? 0xFF22E5A8 : 0xFFA855F7,
            () -> {}
        );
        LinearLayout.LayoutParams fpLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(act, 42));
        fpLp.topMargin = px(act, 10);
        fpToggleBtn.setLayoutParams(fpLp);
        fpToggleBtn.setOnClickListener(v -> {
            fpOn[0] = !fpOn[0];
            vault.setFingerprintLockEnabled(fpOn[0]);
            fpToggleBtn.setText(fpOn[0] ? "👆 Hardware Fingerprint Lock: ON ✓ (Owner Only)" : "👆 Hardware Fingerprint Lock: OFF (Tap to Enable)");
            fpToggleBtn.setBackground(boxBg(act, fpOn[0] ? 0xFF0E4A3A : 0xFF281A3A, fpOn[0] ? 0xFF22E5A8 : 0xFFA855F7, 16));
            fpToggleBtn.setTextColor(fpOn[0] ? 0xFF6EE7B7 : 0xFFE9D5FF);
        });
        box.addView(fpToggleBtn);

        Button secQBtn = pill(
            act,
            "🛡️ Boss Security Questions (" + vault.securityQuestionCount() + "/5 Set) — Edit",
            0xFF0B2F44,
            0xFF7DD3FC,
            0xFF38BDF8,
            () -> showSecurityQuestionsSetup(act, vault)
        );
        LinearLayout.LayoutParams sqLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(act, 42));
        sqLp.topMargin = px(act, 8);
        secQBtn.setLayoutParams(sqLp);
        box.addView(secQBtn);

        Button emoHubBtn = pill(act, "💖 Emotional Bond & Memory (" + vault.bondScore() + "/100 · " + vault.emotionalMoments().size() + " saved)", 0xFF421034, 0xFFFBCFE8, 0xFFEC4899, () -> showEmotionalBondDialog(act, vault, onSaved));
        LinearLayout.LayoutParams ehLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(act, 42));
        ehLp.topMargin = px(act, 10);
        emoHubBtn.setLayoutParams(ehLp);
        box.addView(emoHubBtn);

        Button inspectBtn = pill(act, "👁️ Zoya मेरे बारे में अभी क्या जानती है? (Full Preview)", 0xFF102A3A, 0xFF34F2FF, 0xFF1F5D75, () -> showKnowledgeSummaryDialog(act, vault));
        LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(act, 42));
        ibLp.topMargin = px(act, 12);
        inspectBtn.setLayoutParams(ibLp);
        box.addView(inspectBtn);

        sc.addView(box);
        new AlertDialog.Builder(act)
            .setTitle("👑 Owner & Creator Personal Box")
            .setView(sc)
            .setPositiveButton("Save Owner Box", (d, w) -> {
                vault.setBossName(ownerEt.getText().toString());
                vault.setCreatorBio(bioEt.getText().toString());
                vault.setWhyBuiltZoya(whyEt.getText().toString());
                vault.setHowBuiltZoya(howEt.getText().toString());
                vault.setOwnerPrivateDetails(privEt.getText().toString());
                vault.setOwnerPin(pinEt.getText().toString());
                vault.setPublicUserMode(!ownerActive[0]);
                vault.setPublicOnboardingDone(true);
                AbuzarBus.log("sys", "👑 Owner & Creator Box securely saved (" + vault.bossName() + ") · Mode: " + (ownerActive[0] ? "Owner Personal" : "Public User"));
                if (onSaved != null) onSaved.run();
            })
            .setNeutralButton("👤 User Profile", (d, w) -> showPublicUserDialog(act, vault, false, onSaved))
            .setNegativeButton("Close", null)
            .show();
    }

    static void showKnowledgeSummaryDialog(Activity act, AbuzarVault vault) {
        StringBuilder sb = new StringBuilder();
        boolean pub = vault.isPublicUserMode();
        sb.append("Active Mode: ").append(pub ? "🌍 Public User Mode" : "👑 Owner Personal Mode").append("\n");
        sb.append("Active Speaker: ").append(vault.activeSpeakerName()).append("\n\n");

        sb.append("━━ 👑 CREATOR & ORIGIN STORY ━━\n");
        sb.append("• Owner / Creator: ").append(vault.bossName()).append("\n");
        sb.append("• About Creator: ").append(vault.creatorBio()).append("\n");
        sb.append("• Why Built: ").append(vault.whyBuiltZoya()).append("\n");
        sb.append("• How Built: ").append(vault.howBuiltZoya()).append("\n\n");

        if (!pub) {
            sb.append("━━ 🔐 OWNER PRIVATE DETAILS ━━\n");
            String priv = vault.ownerPrivateDetails();
            sb.append(priv.isEmpty() ? "(अभी खाली है — Owner Box में अपनी पर्सनल डिटेल्स जोड़ें)\n\n" : priv + "\n\n");
        } else {
            sb.append("━━ 👤 PUBLIC USER PROFILE ━━\n");
            sb.append("• Name: ").append(vault.publicUserName().isEmpty() ? "(Not set)" : vault.publicUserName()).append("\n");
            sb.append("• Role: ").append(vault.publicUserRole().isEmpty() ? "(Not set)" : vault.publicUserRole()).append("\n");
            sb.append("• Goals: ").append(vault.publicUserGoals().isEmpty() ? "(Not set)" : vault.publicUserGoals()).append("\n");
            sb.append("• City/Lang: ").append(vault.publicUserCity().isEmpty() ? "(Not set)" : vault.publicUserCity()).append("\n");
            sb.append("• Owner Private Box: 🔒 HIDDEN in Public Mode\n\n");
        }

        sb.append("━━ 🧠 MEMORY & SECURITY ━━\n");
        ZoyaVoiceLockEngine.FrequencyMeta fm = vault.freqMeta();
        sb.append("• Voice Lock: ").append(vault.hasFrequencyProfile() && fm != null ? ("ON (~" + Math.round(fm.bossPitchHz()) + " Hz)") : (vault.hasVoicePrint() ? "ON (Legacy)" : "OFF")).append("\n");
        sb.append("• Owner PIN Lock: ").append(vault.ownerPin().isEmpty() ? "OFF" : "ON ✓").append("\n");
        if (!pub) {
            sb.append("• Emotional Bond: ").append(vault.bondScore()).append("/100 (").append(ZoyaEmotionCore.bondStageName(vault.bondScore())).append(")\n");
            sb.append("• Emotional Memories: ").append(vault.emotionalMoments().size()).append(" saved\n");
            String first = vault.firstMemory();
            if (!first.isEmpty()) sb.append("• ").append(first).append("\n");
        }
        List<String> notes = vault.notes();
        sb.append("• Saved Notes (Current Mode): ").append(notes.size()).append("\n");
        for (int i = Math.max(0, notes.size() - 5); i < notes.size(); i++) {
            sb.append("   - ").append(notes.get(i)).append("\n");
        }

        ScrollView sc = new ScrollView(act);
        TextView tv = new TextView(act);
        tv.setText(sb.toString().trim());
        tv.setTextSize(13f);
        tv.setPadding(px(act, 18), px(act, 14), px(act, 18), px(act, 14));
        sc.addView(tv);

        new AlertDialog.Builder(act)
            .setTitle("👁️ Zoya मेरे बारे में क्या जानती है?")
            .setView(sc)
            .setPositiveButton("Edit Owner Box", (d, w) -> openOwnerPersonalBox(act, vault, null))
            .setNeutralButton("Edit User Profile", (d, w) -> showPublicUserDialog(act, vault, false, null))
            .setNegativeButton("Close", null)
            .show();
    }

    static void openEmotionalBondHub(Activity act, AbuzarVault vault, Runnable onSaved) {
        if (vault.isPublicUserMode()) {
            new AlertDialog.Builder(act)
                .setTitle("💖 Emotional Bond Hub (Owner Only)")
                .setMessage("यह इमोशनल मेमोरी और बॉन्डिंग सेक्शन सिर्फ़ Owner Personal Mode (" + vault.bossName() + ") के लिए है। इसे देखने के लिए Owner Mode में स्विच करें।")
                .setPositiveButton("Open Owner Box", (d, w) -> openOwnerPersonalBox(act, vault, onSaved))
                .setNegativeButton("Close", null)
                .show();
            return;
        }
        String savedPin = vault.ownerPin();
        if (!savedPin.isEmpty()) {
            EditText pinEt = new EditText(act);
            pinEt.setHint("Enter Owner PIN");
            pinEt.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            pinEt.setSingleLine(true);
            new AlertDialog.Builder(act)
                .setTitle("🔒 Emotional Memory Locked")
                .setMessage("Zoya की इमोशनल मेमोरी खोलने के लिए Owner PIN डालें:")
                .setView(pinEt)
                .setPositiveButton("Unlock", (d, w) -> {
                    if (savedPin.equals(pinEt.getText().toString().trim())) {
                        showEmotionalBondDialog(act, vault, onSaved);
                    } else {
                        AbuzarBus.log("sys", "🔒 Wrong Owner PIN.");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
            return;
        }
        showEmotionalBondDialog(act, vault, onSaved);
    }

    private static void showEmotionalBondDialog(Activity act, AbuzarVault vault, Runnable onSaved) {
        ScrollView sc = new ScrollView(act);
        sc.setBackgroundColor(0xFF061014);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(act, 16), px(act, 14), px(act, 16), px(act, 14));

        int score = vault.bondScore();
        String stage = ZoyaEmotionCore.bondStageName(score);
        String mood = vault.lastUserMood().isEmpty() ? "Calm / Ready" : vault.lastUserMood();

        TextView card = new TextView(act);
        card.setText(
            "💖 Bond Level: " + score + "/100  ·  " + stage + "\n"
            + ZoyaEmotionCore.moodDisplayLabel(vault.zoyaMood()) + "\n"
            + "🗣️ Shared Talks: " + vault.bondTalkCount() + "  ·  Last Mood: " + mood + "\n"
            + "🧠 Saved Emotional Memories: " + vault.emotionalMoments().size() + "/35"
        );
        card.setTextColor(0xFFFFE4F2);
        card.setTextSize(13f);
        card.setTypeface(null, Typeface.BOLD);
        card.setBackground(boxBg(act, 0xFF331029, 0xFFEC4899, 14));
        card.setPadding(px(act, 12), px(act, 10), px(act, 12), px(act, 10));
        box.addView(card);

        final boolean[] isAffectionate = {!"best_friend".equalsIgnoreCase(vault.bondStyle())};
        Button styleBtn = pill(
            act,
            isAffectionate[0] ? "💖 Style: Deep Caring Companion (Affectionate)" : "🤝 Style: Warm Caring Best Friend",
            isAffectionate[0] ? 0xFF4A1238 : 0xFF10354A,
            isAffectionate[0] ? 0xFFFBCFE8 : 0xFFBAE6FD,
            isAffectionate[0] ? 0xFFF472B6 : 0xFF38BDF8,
            () -> {}
        );
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(act, 44));
        stLp.topMargin = px(act, 10);
        styleBtn.setLayoutParams(stLp);
        styleBtn.setOnClickListener(v -> {
            isAffectionate[0] = !isAffectionate[0];
            vault.setBondStyle(isAffectionate[0] ? "romantic_caring" : "best_friend");
            styleBtn.setText(isAffectionate[0] ? "💖 Style: Deep Caring Companion (Affectionate)" : "🤝 Style: Warm Caring Best Friend");
            styleBtn.setBackground(boxBg(act, isAffectionate[0] ? 0xFF4A1238 : 0xFF10354A, isAffectionate[0] ? 0xFFF472B6 : 0xFF38BDF8, 16));
            styleBtn.setTextColor(isAffectionate[0] ? 0xFFFBCFE8 : 0xFFBAE6FD);
        });
        box.addView(styleBtn);

        final boolean[] autoMood = {vault.moodAutoShift()};
        Button autoMoodBtn = pill(
            act,
            autoMood[0] ? "🎭 Dynamic Mood Shift: AUTO ON (Changes by Talk)" : "💫 Dynamic Mood Shift: LOCKED (Calm & Lovely)",
            autoMood[0] ? 0xFF0E3E4D : 0xFF281A4A,
            autoMood[0] ? 0xFF67E8F9 : 0xFFE9D5FF,
            autoMood[0] ? 0xFF22D3EE : 0xFFA855F7,
            () -> {}
        );
        LinearLayout.LayoutParams amLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(act, 42));
        amLp.topMargin = px(act, 8);
        autoMoodBtn.setLayoutParams(amLp);
        autoMoodBtn.setOnClickListener(v -> {
            autoMood[0] = !autoMood[0];
            vault.setMoodAutoShift(autoMood[0]);
            if (!autoMood[0]) ZoyaEmotionCore.setLiveMood(vault, ZoyaEmotionCore.MOOD_CALM_LOVELY, "User locked");
            autoMoodBtn.setText(autoMood[0] ? "🎭 Dynamic Mood Shift: AUTO ON (Changes by Talk)" : "💫 Dynamic Mood Shift: LOCKED (Calm & Lovely)");
            autoMoodBtn.setBackground(boxBg(act, autoMood[0] ? 0xFF0E3E4D : 0xFF281A4A, autoMood[0] ? 0xFF22D3EE : 0xFFA855F7, 16));
            autoMoodBtn.setTextColor(autoMood[0] ? 0xFF67E8F9 : 0xFFE9D5FF);
        });
        box.addView(autoMoodBtn);

        LinearLayout moodPickRow = new LinearLayout(act);
        moodPickRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mpLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mpLp.topMargin = px(act, 8);
        moodPickRow.setLayoutParams(mpLp);
        String[] mLabels1 = {"❤️ Romantic", "💫 Lovely", "💙 Caring"};
        String[] mCodes1 = {ZoyaEmotionCore.MOOD_DEEP_ROMANTIC, ZoyaEmotionCore.MOOD_CALM_LOVELY, ZoyaEmotionCore.MOOD_SOFT_CARING};
        for (int mi = 0; mi < 3; mi++) {
            final String code = mCodes1[mi];
            int bgCol = mi == 0 ? 0xFF4A1030 : 0xFF0B1F2C;
            int stCol = mi == 0 ? 0xFFFF7EB6 : 0xFF1E4E68;
            Button mb = pill(act, mLabels1[mi], bgCol, 0xFFFFF0F7, stCol, () -> {
                ZoyaEmotionCore.setLiveMood(vault, code, "Selected");
                card.setText(
                    "💖 Bond Level: " + vault.bondScore() + "/100  ·  " + ZoyaEmotionCore.bondStageName(vault.bondScore()) + "\n"
                    + ZoyaEmotionCore.moodDisplayLabel(vault.zoyaMood()) + "\n"
                    + "🗣️ Shared Talks: " + vault.bondTalkCount() + "  ·  Last Mood: " + (vault.lastUserMood().isEmpty() ? "Calm / Ready" : vault.lastUserMood()) + "\n"
                    + "🧠 Saved Emotional Memories: " + vault.emotionalMoments().size() + "/35"
                );
                if (onSaved != null) onSaved.run();
            });
            mb.setTextSize(11.2f);
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(0, px(act, 36), 1f);
            if (mi < 2) ml.rightMargin = px(act, 5);
            mb.setLayoutParams(ml);
            moodPickRow.addView(mb);
        }
        box.addView(moodPickRow);

        LinearLayout moodPickRow2 = new LinearLayout(act);
        moodPickRow2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mpLp2 = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mpLp2.topMargin = px(act, 6);
        moodPickRow2.setLayoutParams(mpLp2);
        String[] mLabels2 = {"✨ Happy", "🌙 Night", "🥺 Naraz"};
        String[] mCodes2 = {ZoyaEmotionCore.MOOD_EXCITED_HAPPY, ZoyaEmotionCore.MOOD_LATE_NIGHT, ZoyaEmotionCore.MOOD_HURT_SULKING};
        for (int mi = 0; mi < 3; mi++) {
            final String code = mCodes2[mi];
            Button mb = pill(act, mLabels2[mi], 0xFF0B1F2C, 0xFFE2F8FF, 0xFF1E4E68, () -> {
                ZoyaEmotionCore.setLiveMood(vault, code, "Selected");
                card.setText(
                    "💖 Bond Level: " + vault.bondScore() + "/100  ·  " + ZoyaEmotionCore.bondStageName(vault.bondScore()) + "\n"
                    + ZoyaEmotionCore.moodDisplayLabel(vault.zoyaMood()) + "\n"
                    + "🗣️ Shared Talks: " + vault.bondTalkCount() + "  ·  Last Mood: " + (vault.lastUserMood().isEmpty() ? "Calm / Ready" : vault.lastUserMood()) + "\n"
                    + "🧠 Saved Emotional Memories: " + vault.emotionalMoments().size() + "/35"
                );
                if (onSaved != null) onSaved.run();
            });
            mb.setTextSize(11.2f);
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(0, px(act, 36), 1f);
            if (mi < 2) ml.rightMargin = px(act, 5);
            mb.setLayoutParams(ml);
            moodPickRow2.addView(mb);
        }
        box.addView(moodPickRow2);

        box.addView(label(act, "✨ Gemini Stylish Romantic Presets (1-Tap Voice + Style + Speed)", 0xFF67E8F9, 12.2f, true));
        List<ZoyaEmotionCore.RomanticPreset> romPresets = ZoyaEmotionCore.geminiRomanticPresets();
        LinearLayout pRow1 = new LinearLayout(act);
        pRow1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout pRow2 = new LinearLayout(act);
        pRow2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams pr2Lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pr2Lp.topMargin = px(act, 6);
        pRow2.setLayoutParams(pr2Lp);

        Button[] presetBtns = new Button[romPresets.size()];
        Runnable refreshPresetsUi = () -> {
            String curId = vault.romanticPresetId();
            for (int pi = 0; pi < romPresets.size(); pi++) {
                boolean active = romPresets.get(pi).id().equalsIgnoreCase(curId);
                presetBtns[pi].setBackground(boxBg(act, active ? 0xFF4A1238 : 0xFF0A1D2B, active ? 0xFFFF7EB6 : 0xFF1E4E68, 14));
                presetBtns[pi].setTextColor(active ? 0xFFFFE4F2 : 0xFFCFFAFE);
            }
        };

        for (int pi = 0; pi < romPresets.size(); pi++) {
            final ZoyaEmotionCore.RomanticPreset rp = romPresets.get(pi);
            Button pb = pill(act, rp.shortLabel(), 0xFF0A1D2B, 0xFFCFFAFE, 0xFF1E4E68, () -> {
                ZoyaEmotionCore.applyGeminiRomanticPreset(vault, rp.id());
                refreshPresetsUi.run();
                card.setText(
                    "💖 Bond Level: " + vault.bondScore() + "/100  ·  " + ZoyaEmotionCore.bondStageName(vault.bondScore()) + "\n"
                    + ZoyaEmotionCore.moodDisplayLabel(vault.zoyaMood()) + "  ·  " + rp.voiceId() + " (" + String.format(java.util.Locale.US, "%.2fx", rp.speed()) + ")\n"
                    + "🗣️ Shared Talks: " + vault.bondTalkCount() + "  ·  Last Mood: " + (vault.lastUserMood().isEmpty() ? "Calm / Ready" : vault.lastUserMood()) + "\n"
                    + "🧠 Saved Emotional Memories: " + vault.emotionalMoments().size() + "/35"
                );
                AbuzarBus.log("sys", "✨ Stylish Romantic Preset Applied: " + rp.fullTitle());
                if (onSaved != null) onSaved.run();
            });
            pb.setTextSize(11.2f);
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, px(act, 38), 1f);
            if (pi % 2 == 0) pl.rightMargin = px(act, 6);
            pb.setLayoutParams(pl);
            presetBtns[pi] = pb;
            if (pi < 2) pRow1.addView(pb);
            else pRow2.addView(pb);
        }
        refreshPresetsUi.run();
        box.addView(pRow1);
        box.addView(pRow2);

        box.addView(label(act, "❤️ Zoya आपको प्यार से क्या बुलाए? (Loving Nickname)", 0xFFFF7EB6, 12.2f, true));
        LinearLayout nickRow = new LinearLayout(act);
        nickRow.setOrientation(LinearLayout.HORIZONTAL);
        nickRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText nickEt = styledField(act, "जैसे: Jaan / Boss / Mohammed...", vault.romanticNickname(), 1, 1);
        LinearLayout.LayoutParams nkLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        nkLp.rightMargin = px(act, 6);
        nickEt.setLayoutParams(nkLp);
        Button nickSaveBtn = pill(act, "Save", 0xFF4A1030, 0xFFFFE4F2, 0xFFFF7EB6, () -> {
            vault.setRomanticNickname(nickEt.getText().toString());
            AbuzarBus.log("sys", "❤️ Zoya loving nickname saved: " + (vault.romanticNickname().isEmpty() ? vault.bossName() : vault.romanticNickname()));
            if (onSaved != null) onSaved.run();
        });
        nickSaveBtn.setLayoutParams(new LinearLayout.LayoutParams(px(act, 72), px(act, 40)));
        nickRow.addView(nickEt);
        nickRow.addView(nickSaveBtn);
        box.addView(nickRow);

        box.addView(label(act, "नई इमोशनल मेमोरी या वादा जोड़ें (Add Special Feeling / Promise)", 0xFFF472B6, 12.5f, true));
        EditText addEt = styledField(act, "जैसे: Main jab udaas hota hoon toh mujhe pyaar se samjhana...", "", 2, 3);
        box.addView(addEt);

        TextView listTv = new TextView(act);
        listTv.setTextColor(0xFFD6F1FA);
        listTv.setTextSize(12.5f);
        listTv.setBackground(boxBg(act, 0xFF071620, 0xFF1A4357, 12));
        listTv.setPadding(px(act, 11), px(act, 10), px(act, 11), px(act, 10));
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lLp.topMargin = px(act, 10);
        listTv.setLayoutParams(lLp);

        final Runnable[] refreshList = new Runnable[1];
        refreshList[0] = () -> {
            List<String> list = vault.emotionalMoments();
            StringBuilder sb = new StringBuilder();
            String fm = vault.firstMemory();
            if (!fm.isEmpty()) sb.append("💙 ").append(fm).append("\n\n");
            if (list.isEmpty()) {
                sb.append("अभी कोई इमोशनल मेमोरी सेव नहीं है। जैसे-जैसे आप Zoya से दिल की बात करेंगे (वॉइस या चैट में), वह आपके इमोशंस यहाँ अपने आप सेव करती जाएगी।");
            } else {
                for (int i = list.size() - 1; i >= 0; i--) {
                    sb.append("• ").append(list.get(i)).append("\n");
                }
            }
            listTv.setText(sb.toString().trim());
        };
        refreshList[0].run();

        Button addBtn = pill(act, "➕ Save to Emotional Memory", 0xFF0E4A5C, 0xFFEAF9FF, 0xFF34F2FF, () -> {
            String txt = addEt.getText().toString().trim();
            if (!txt.isEmpty()) {
                ZoyaEmotionCore.saveExplicitMemory(vault, "Special", txt);
                addEt.setText("");
                refreshList[0].run();
                card.setText(
                    "💖 Bond Level: " + vault.bondScore() + "/100  ·  " + ZoyaEmotionCore.bondStageName(vault.bondScore()) + "\n"
                    + "🗣️ Shared Emotional Talks: " + vault.bondTalkCount() + "\n"
                    + "🎭 Last Detected Mood: " + (vault.lastUserMood().isEmpty() ? "Calm / Ready" : vault.lastUserMood()) + "\n"
                    + "🧠 Saved Emotional Memories: " + vault.emotionalMoments().size() + "/35"
                );
                AbuzarBus.log("sys", "💖 Emotional memory saved to Zoya's heart.");
            }
        });
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(act, 40));
        aLp.topMargin = px(act, 8);
        addBtn.setLayoutParams(aLp);

        box.addView(addBtn);
        box.addView(label(act, "Zoya की सेव्ड इमोशनल मेमोरीज़ (Saved Feelings Timeline)", 0xFF8BE9FD, 12.5f, true));
        box.addView(listTv);

        sc.addView(box);
        new AlertDialog.Builder(act)
            .setTitle("💖 Zoya Emotional Bond & Memory")
            .setView(sc)
            .setNeutralButton("Clear Memories", (d, w) -> {
                vault.clearEmotionalMemories();
                AbuzarBus.log("sys", "Emotional memories cleared.");
                if (onSaved != null) onSaved.run();
            })
            .setPositiveButton("Done", (d, w) -> {
                if (onSaved != null) onSaved.run();
            })
            .show();
    }
}
