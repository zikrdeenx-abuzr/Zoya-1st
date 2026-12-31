package com.neuropilot.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

final class ZoyaNeet2027Engine {
    record QuizQuestion(
        String question,
        String formatTag,
        String[] options,
        int correctIndex,
        String explanation,
        String formulaHint
    ) {}

    record QuizPack(
        String id,
        String title,
        String subject,
        String difficulty,
        String createdAt,
        List<QuizQuestion> questions
    ) {}

    record Flashcard(
        String front,
        String back,
        String tag
    ) {}

    record FlashcardDeck(
        String id,
        String title,
        String createdAt,
        List<Flashcard> cards
    ) {}

    private static final Pattern QUIZ_REQ_P = Pattern.compile(
        "(?:neet|ncert|chemistry|physics|biology|botany|zoology|solutions|organic|inorganic|electrostatics|genetics|human\\s+physiology).*?(?:quiz|test|mcq|question|practice|prashn|सवाल|क्विज़|टेस्ट)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern FLASH_REQ_P = Pattern.compile(
        "(?:flashcard|flash\\s*card|revision\\s+card|फ़्लैशकार्ड|फ्लैशकार्ड)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern GUIDE_REQ_P = Pattern.compile(
        "(?:study\\s+guide|chapter\\s+guide|full\\s+notes|revision\\s+guide|स्टडी\\s+गाइड)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern PATTERN_REQ_P = Pattern.compile(
        "(?:neet).*?(?:pattern|trend|2014|2020|2024|2025|2026|2027|analyze|analysis|change|weightage|nta|strategy|पैटर्न|स्ट्रैटेजी)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern FORMULA_REQ_P = Pattern.compile(
        "(?:neet|physics|chemistry).*?(?:formula|sutra|sheet|cheat\\s*sheet|फॉर्मूला|सूत्र)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern COUNT_P = Pattern.compile(
        "\\b(\\d{1,3})\\s*(?:questions?|qs?|mcqs?|prashn|sawal|cards?|flashcards?|सवाल|प्रश्न|क्वेश्चन)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private ZoyaNeet2027Engine() {}

    static boolean isNeetQuizRequest(String text) {
        if (text == null || text.isBlank()) return false;
        return QUIZ_REQ_P.matcher(text).find();
    }

    static boolean isNeetFlashcardRequest(String text) {
        if (text == null || text.isBlank()) return false;
        return FLASH_REQ_P.matcher(text).find();
    }

    static boolean isNeetStudyGuideRequest(String text) {
        if (text == null || text.isBlank()) return false;
        return GUIDE_REQ_P.matcher(text).find();
    }

    static boolean isNeetPatternRequest(String text) {
        if (text == null || text.isBlank()) return false;
        return PATTERN_REQ_P.matcher(text).find();
    }

    static boolean isNeetFormulaRequest(String text) {
        if (text == null || text.isBlank()) return false;
        return FORMULA_REQ_P.matcher(text).find();
    }

    static int extractRequestedCount(String text, int defaultCount) {
        if (text != null && !text.isBlank()) {
            Matcher m = COUNT_P.matcher(text);
            if (m.find()) {
                try {
                    int n = Integer.parseInt(m.group(1));
                    if (n >= 1 && n <= 180) return n;
                } catch (Exception ignored) {}
            }
        }
        return Math.max(1, Math.min(180, defaultCount));
    }

    static void openGeminiProAppOrWeb(Context ctx, String topicPrompt) {
        if (ctx == null) return;
        String prompt = (topicPrompt == null || topicPrompt.isBlank())
            ? "NEET 2027 NTA latest pattern ke hisaab se Solutions chapter par deep research, high-yield numericals aur strategy do."
            : topicPrompt.trim();
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("NEET 2027 Prompt", prompt));
            }
        } catch (Exception ignored) {}
        Toast.makeText(ctx, "📋 Prompt copy ho gaya! Gemini Pro mein seedha Paste kar dein.", Toast.LENGTH_LONG).show();
        try {
            Intent appIntent = ctx.getPackageManager().getLaunchIntentForPackage("com.google.android.apps.bard");
            if (appIntent != null) {
                appIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(appIntent);
                return;
            }
        } catch (Exception ignored) {}
        try {
            Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://gemini.google.com/app"));
            web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(web);
        } catch (Exception ignored) {}
    }

    static void openGeminiNotebookWeb(Context ctx, String topicNote) {
        if (ctx == null) return;
        if (topicNote != null && !topicNote.isBlank()) {
            try {
                ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("NEET Notebook Topic", topicNote.trim()));
                }
            } catch (Exception ignored) {}
        }
        Toast.makeText(ctx, "📓 Gemini Notebook khul raha hai — apne Pro account se open karein.", Toast.LENGTH_SHORT).show();
        try {
            Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://notebooklm.google.com/"));
            web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(web);
        } catch (Exception ignored) {}
    }

    static String buildEraAnalysisReport() {
        return "NEET COMPLETE PATTERN EVOLUTION (2014 TO 2027 PREDICTION)\n\n"
            + "1. ERA 1 (2014 - 2020: AIPMT TO EARLY NTA TRANSITION)\n"
            + "- Biology: 15-20% questions came from outside NCERT (coaching modules, Trueman, deep taxonomy).\n"
            + "- Physics: Direct single-formula numericals, moderate calculation speed, predictable PYQ repeats.\n"
            + "- Chemistry: Memory-based Inorganic facts, direct named reactions in Organic.\n"
            + "- Cutoffs: Moderate (550-600 gave strong government medical seats).\n\n"
            + "2. ERA 2 (2020 - 2024: PURE NCERT & SECTION A/B ERA)\n"
            + "- Format: 200 questions total (180 to attempt, optional Section B in each subject).\n"
            + "- Biology: Almost 98-100% strictly NCERT line-by-line, diagram labels, summary paragraphs, and scientist boxes.\n"
            + "- Physics & Chemistry: Simpler direct formula numericals caused massive score inflation and 700+ crowding.\n"
            + "- Shift starts in 2023-24: NTA introduced Statement I & II, Assertion-Reason, and Match-the-Column to increase reading time.\n\n"
            + "3. ERA 3 (2024 - 2026: RATIONALIZED NCERT + STRICT ANALYTICAL NTA SHIFT)\n"
            + "- Syllabus: Reduced/rationalized NCERT syllabus (deleted chapters removed, Experimental Skills explicitly added in Physics & Practical Organic/Inorganic Chemistry).\n"
            + "- Format tightening: Shift back to 180 compulsory questions in 180 minutes (no Section B cushion), increasing time pressure.\n"
            + "- Difficulty spike: Multi-concept numericals in Physics & Physical Chemistry (e.g., combining Solutions colligative properties with van't Hoff factor and freezing-point ice separation), tricky Statement-based traps, and multi-statement 'How many statements are correct?' formats.\n\n"
            + "4. NEET 2027 EXPECTED PATTERN & NTA QUESTION FORMATS\n"
            + "- Format 1 (25-30%): Statement I & Statement II (NCERT hidden lines, exceptions, 'only/always/never' traps).\n"
            + "- Format 2 (15-20%): Assertion (A) & Reason (R) (testing TRUE conceptual cause, not rote memory).\n"
            + "- Format 3 (15-20%): Match List I with List II (enzymes, reagents, graphs, scientists, units).\n"
            + "- Format 4 (15-20%): Multi-Concept & Graph-Based Numericals (Physics & Physical Chemistry combining 2 formulas).\n"
            + "- Format 5 (10-15%): Experimental & Lab Skills (Vernier Calliper, Screw Gauge, Salt Analysis, Titration, Biomolecules tests).\n\n"
            + "5. HIGH-WEIGHTAGE PRIORITY CHAPTERS FOR NEET 2027\n"
            + "- Biology (360 marks): Molecular Basis of Inheritance, Principles of Inheritance, Biotech (Both chapters), Human Reproduction, Cell Cycle & Division, Photosynthesis & Respiration, Neural & Chemical Control, Ecology.\n"
            + "- Chemistry (180 marks): Chemical Bonding, Coordination Compounds, Solutions, Electrochemistry, Chemical Kinetics, Thermodynamics, GOC + Aldehydes/Ketones/Amines, Biomolecules, p/d/f Block NCERT trends.\n"
            + "- Physics (180 marks): Current Electricity, Electrostatics & Capacitors, Ray & Wave Optics, Modern Physics + Semiconductors, Moving Charges & Magnetism, Rotational Motion, Laws of Motion, Work Energy Power, Thermodynamics.\n\n"
            + "6. BEST STRATEGY VS WRONG STRATEGY FOR NEET 2027\n"
            + "- BEST STRATEGY: Read NCERT line-by-line (including tables, graphs, summary, exemplar); practice 2025-26 style multi-statement & 2-step numericals daily; give mock tests strictly in the 2:00 PM - 5:00 PM NTA exam window; maintain a dedicated Mistake & Formula Notebook; revise weak chapters every 3rd and 7th day.\n"
            + "- WRONG STRATEGY: Reading 5 bulky reference books instead of mastering NCERT; skipping Experimental Physics/Practical Chemistry; doing only easy 1-line old PYQs without Statement/Assertion-Reason practice; taking mock tests without analyzing wrong questions; studying late at night and sleeping in the 2 PM exam slot.";
    }

    static String generateInteractiveQuiz(
        Context ctx,
        AbuzarVault vault,
        AbuzarBrainApi brainApi,
        String rawTopic,
        String difficulty,
        int requestedCount
    ) {
        String topic = (rawTopic == null || rawTopic.isBlank()) ? "NEET Chemistry: Solutions" : rawTopic.trim();
        String diff = (difficulty == null || difficulty.isBlank()) ? "NTA 2025-2027 Analytical" : difficulty.trim();
        int targetCount = Math.max(1, Math.min(180, requestedCount));

        List<QuizQuestion> combined = new ArrayList<>();
        Set<String> seenQuestions = new HashSet<>();
        String resolvedTitle = topic;
        String resolvedSubject = "NEET 2027";
        String lastErr = "";

        int batchSize = 10;
        int totalBatches = (targetCount + batchSize - 1) / batchSize;

        for (int b = 0; b < totalBatches && combined.size() < targetCount; b++) {
            int remaining = targetCount - combined.size();
            int askNow = Math.min(batchSize, remaining);
            AbuzarBus.update(
                AbuzarBus.OrbState.THINK,
                "🎯 NEET Quiz तैयार हो रहा है (" + combined.size() + "/" + targetCount + ")…"
            );

            StringBuilder avoidNote = new StringBuilder();
            if (!combined.isEmpty()) {
                avoidNote.append("\nAlready generated question starts (DO NOT repeat any of these concepts/questions): ");
                int startIdx = Math.max(0, combined.size() - 18);
                for (int i = startIdx; i < combined.size(); i++) {
                    String qPrev = combined.get(i).question();
                    if (qPrev.length() > 65) qPrev = qPrev.substring(0, 65);
                    avoidNote.append("[").append(qPrev).append("] ");
                }
            }

            String sys = "You are an elite NTA NEET 2027 Question Paper Setter & NCERT Expert. "
                + "Create EXACTLY " + askNow + " unique, fresh, high-yield NEET 2027 MCQ questions strictly aligned with NCERT and the tougher 2025-2026 NTA analytical pattern (mix of Multi-Concept Numerical, Statement I & II, Assertion-Reason, Match the Column, NCERT Line-Trap, and Experimental Skills). "
                + "Return ONLY a valid raw JSON object (NO markdown fences, NO backticks, NO extra text) with this exact schema:\n"
                + "{\"title\":\"NEET: <Topic>\",\"subject\":\"Physics|Chemistry|Biology\",\"questions\":["
                + "{\"q\":\"Question text\",\"format\":\"Multi-Concept Numerical|Statement I & II|Assertion-Reason|Match Column|NCERT Line-Based\",\"options\":[\"Option A\",\"Option B\",\"Option C\",\"Option D\"],\"ans\":0,\"exp\":\"Crisp step-by-step explanation in simple Hindi/Hinglish with exact calculation or NCERT fact\",\"formula\":\"Key formula or NCERT rule\"}"
                + "]}\n"
                + "Rules: options MUST have exactly 4 strings without 'A.' prefix; ans MUST be integer 0, 1, 2, or 3; every numerical calculation MUST be mathematically verified and exact.";

            String prompt = "Batch " + (b + 1) + " of " + totalBatches + ": Generate " + askNow
                + " fresh NEET 2027 practice questions on: " + topic
                + "\nDifficulty level: " + diff
                + "\nCover diverse sub-topics across the chapter." + avoidNote;

            AbuzarBrainApi.Reply rep = brainApi.generateWithSystem(sys, prompt, null, false, 3600, 0.30, false);
            if (!rep.ok()) {
                lastErr = rep.text();
                if (!combined.isEmpty()) break;
                return "ERR:NEET Quiz generate nahi ho paaya (" + lastErr + "). Settings mein Gemini / Groq / Grok Key check karein.";
            }

            QuizPack chunk = parseQuizJson(rep.text(), topic, diff);
            if (chunk != null && !chunk.questions().isEmpty()) {
                if (b == 0) {
                    resolvedTitle = chunk.title();
                    resolvedSubject = chunk.subject();
                }
                for (QuizQuestion qq : chunk.questions()) {
                    if (combined.size() >= targetCount) break;
                    String normKey = qq.question().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\u0900-\\u097F]", "");
                    if (normKey.length() > 70) normKey = normKey.substring(0, 70);
                    if (seenQuestions.add(normKey)) {
                        combined.add(qq);
                    }
                }
            }
            if (b < totalBatches - 1 && combined.size() < targetCount) {
                try { Thread.sleep(450L); } catch (Exception ignored) {}
            }
        }

        if (combined.isEmpty()) {
            return "ERR:Quiz format parse nahi ho paaya (" + lastErr + "), kripya dobara try karein.";
        }

        String id = "neet_" + System.currentTimeMillis();
        String stamp = new SimpleDateFormat("d MMM, h:mm a", Locale.US).format(new Date());
        QuizPack finalPack = new QuizPack(id, resolvedTitle, resolvedSubject, diff, stamp, combined);

        File savedFile = saveQuizPack(ctx, finalPack);
        if (savedFile == null) {
            return "ERR:Quiz file save nahi ho paayi.";
        }

        String cardPayload = finalPack.title() + "|||" + finalPack.subject() + " · " + finalPack.questions().size() + " Questions (" + finalPack.difficulty() + ")|||" + savedFile.getAbsolutePath();
        AbuzarBus.log("quiz", cardPayload);

        String pdfText = buildQuizTextForPdf(finalPack);
        vault.setLastResearchTopic(finalPack.title());
        vault.setLastResearchReport(pdfText);
        return "✅ " + finalPack.title() + " (" + finalPack.questions().size() + " NTA 2027 Questions) तैयार है! चैट बॉक्स में 'Open' दबाकर पूरा टेस्ट हल करें या PDF सेव करें।";
    }

    static String generateInteractiveFlashcards(
        Context ctx,
        AbuzarVault vault,
        AbuzarBrainApi brainApi,
        String rawTopic,
        int requestedCount
    ) {
        String topic = (rawTopic == null || rawTopic.isBlank()) ? "NEET NCERT High-Yield Revision" : rawTopic.trim();
        int cardCount = Math.max(5, Math.min(40, requestedCount));
        AbuzarBus.update(AbuzarBus.OrbState.THINK, "🃏 Flashcards बन रहे हैं (" + cardCount + " cards)…");

        String sys = "You are a NEET 2027 Top-Ranker Flashcard Architect (like Gemini Notebook). "
            + "Create EXACTLY " + cardCount + " crisp active-recall flashcards for NCERT NEET 2027 (formulas, exceptions, reactions, NCERT hidden lines, scientists, values). "
            + "Return ONLY a raw valid JSON object (NO markdown fences, NO backticks) with this schema:\n"
            + "{\"title\":\"Flashcards: <Topic>\",\"cards\":[{\"front\":\"Short crisp question/concept prompt\",\"back\":\"Exact answer + formula/memory trick in simple Hindi/Hinglish\",\"tag\":\"Formula|NCERT Trap|Exception|Fact\"}]}";

        String prompt = "Create " + cardCount + " high-yield NEET 2027 revision flashcards for: " + topic;
        AbuzarBrainApi.Reply rep = brainApi.generateWithSystem(sys, prompt, null, false, 3200, 0.28, false);
        if (!rep.ok()) {
            return "ERR:Flashcards generate nahi ho paaye (" + rep.text() + ").";
        }
        FlashcardDeck deck = parseFlashcardsJson(rep.text(), topic);
        if (deck == null || deck.cards().isEmpty()) {
            return "ERR:Flashcards parse nahi ho paaye, dobara try karein.";
        }
        File f = saveFlashcardDeck(ctx, deck);
        if (f == null) return "ERR:Flashcards save nahi ho paaye.";

        AbuzarBus.log("flashcards", deck.title() + "|||" + deck.cards().size() + " Active-Recall Flashcards · Tap Open|||" + f.getAbsolutePath());
        String pdfText = buildFlashcardsTextForPdf(deck);
        vault.setLastResearchTopic(deck.title());
        vault.setLastResearchReport(pdfText);
        return "✅ " + deck.title() + " (" + deck.cards().size() + " फ्लैशकार्ड्स) तैयार हैं! चैट बॉक्स में 'Open' दबाकर फ्लिप-कार्ड रिविज़न शुरू करें।";
    }

    static String generateFormulaAndStrategyPdf(
        Context ctx,
        AbuzarVault vault,
        AbuzarBrainApi brainApi,
        String mode,
        String topic
    ) {
        String cleanTopic = (topic == null || topic.isBlank()) ? "NEET 2027 Complete Strategy" : topic.trim();
        if ("era_pattern".equalsIgnoreCase(mode)) {
            String report = buildEraAnalysisReport();
            vault.setLastResearchTopic("NEET 2014-2027 Pattern & Strategy");
            vault.setLastResearchReport(report);
            AbuzarBus.log("ai", report);
            ZoyaReportExporter.SavedPdf sp = ZoyaReportExporter.savePdfToDownloads(ctx, "NEET 2014-2027 Pattern Analysis", report, vault.activeSpeakerName());
            if (sp.ok() && sp.uri() != null) {
                AbuzarBus.log("pdf", "NEET 2014-2027 Pattern Analysis|||" + sp.fileName() + "|||" + sp.uri().toString());
            }
            return "✅ NEET 2014 से 2027 तक का पूरा NTA पैटर्न एनालिसिस, हाई-वेटेज चैप्टर्स और सही बनाम गलत स्ट्रैटेजी चैट व PDF कार्ड में तैयार है!";
        }

        String sys;
        String prompt;
        String pdfTitle;
        if ("formula".equalsIgnoreCase(mode)) {
            pdfTitle = "NEET Formula Sheet: " + cleanTopic;
            sys = "You are a NEET 2027 Top-Ranker Mentor. Write in crisp, simple Hindi/Hinglish + clean equations (plain text, NO markdown ** or ##). "
                + "Structure into 5 numbered sections:\n"
                + "1. MUST-MEMORIZE FORMULAS & UNITS (with variable meanings)\n"
                + "2. SHORTCUT TRICKS FOR FAST CALCULATION\n"
                + "3. NCERT HIDDEN TRAPS & EXCEPTIONS (NTA 2025-26 favorite twists)\n"
                + "4. MOST REPEATED CONCEPTS (2014-2026 PYQ trend)\n"
                + "5. 5-MINUTE QUICK REVISION CHECKLIST";
            prompt = "Create a high-yield NEET 2027 Formula & NCERT Trap Sheet for: " + cleanTopic;
        } else if ("study_guide".equalsIgnoreCase(mode)) {
            pdfTitle = "NEET Study Guide: " + cleanTopic;
            sys = "You are a Gemini-Pro level NEET 2027 NCERT Study Guide Architect. Write in clear, simple everyday Hindi/Hinglish (plain text, NO markdown ** or ##). "
                + "Structure into 6 clear numbered sections:\n"
                + "1. CHAPTER OVERVIEW & WEIGHTAGE (2014-2026 trend + 2027 expected questions)\n"
                + "2. NCERT LINE-BY-LINE CORE CONCEPTS\n"
                + "3. IMPORTANT FORMULAS, GRAPHS & TABLES\n"
                + "4. NTA STATEMENT & ASSERTION-REASON TRAPS\n"
                + "5. SOLVED 2-STEP NUMERICAL / APPLICATION EXAMPLES\n"
                + "6. LAST-DAY RAPID REVISION POINTS";
            prompt = "Build a complete A-to-Z NEET 2027 NCERT Study Guide for: " + cleanTopic;
        } else {
            pdfTitle = "NEET 2027 Deep Strategy: " + cleanTopic;
            sys = "You are an elite NTA NEET 2027 Deep Research Strategist. Write in clear, simple everyday Hindi/Hinglish (plain text, NO markdown ** or ##). "
                + "Analyze the exact shift from 2014-2020 -> 2020-2024 -> 2024-2026 -> 2027 for this topic/goal and structure into 5 sections:\n"
                + "1. NTA 2025-2026 PATTERN SHIFT & 2027 PREDICTION\n"
                + "2. EXACT QUESTION FORMATS NTA CAN ASK (Assertion-Reason, Statement I/II, Multi-Concept Numerical, Match Column, Experimental)\n"
                + "3. HIGH-YIELD SUBTOPICS & MUST-MEMORIZE FORMULAS\n"
                + "4. BEST STRATEGY VS WRONG MISTAKES TO AVOID\n"
                + "5. DAILY ACTION PLAN & REVISION TIMETABLE";
            prompt = "Do deep NEET 2027 research and build an actionable strategy + NTA question prediction for: " + cleanTopic;
        }

        AbuzarBrainApi.Reply rep = brainApi.generateWithSystem(sys, prompt, null, false, 2800, 0.28, true);
        if (!rep.ok()) {
            return "ERR:NEET report generate nahi ho paayi (" + rep.text() + ").";
        }
        String clean = rep.text().replaceAll("[*_#`]", "").trim();
        vault.setLastResearchTopic(pdfTitle);
        vault.setLastResearchReport(clean);
        AbuzarBus.log("ai", "🎯 " + pdfTitle.toUpperCase(Locale.ROOT) + "\n\n" + clean);
        ZoyaReportExporter.SavedPdf sp = ZoyaReportExporter.savePdfToDownloads(ctx, pdfTitle, clean, vault.activeSpeakerName());
        if (sp.ok() && sp.uri() != null) {
            AbuzarBus.log("pdf", pdfTitle + "|||" + sp.fileName() + "|||" + sp.uri().toString());
        }
        return "✅ " + pdfTitle + " चैट और PDF कार्ड में तैयार है! 1-टैप में Open, WhatsApp या Gmail पर भेज सकते हैं।";
    }

    private static QuizPack parseQuizJson(String raw, String fallbackTopic, String difficulty) {
        if (raw == null || raw.isBlank()) return null;
        String cleaned = raw.trim();
        int firstBrace = cleaned.indexOf('{');
        int lastBrace = cleaned.lastIndexOf('}');
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            cleaned = cleaned.substring(firstBrace, lastBrace + 1);
        }
        try {
            JSONObject obj = new JSONObject(cleaned);
            String title = obj.optString("title", fallbackTopic).trim();
            if (title.isEmpty()) title = fallbackTopic;
            String subject = obj.optString("subject", "NEET 2027").trim();
            JSONArray arr = obj.optJSONArray("questions");
            if (arr == null || arr.length() == 0) return null;
            List<QuizQuestion> list = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject qObj = arr.optJSONObject(i);
                if (qObj == null) continue;
                String qText = qObj.optString("q", qObj.optString("question", "")).trim();
                if (qText.isEmpty()) continue;
                JSONArray optArr = qObj.optJSONArray("options");
                if (optArr == null || optArr.length() < 4) continue;
                String[] opts = new String[4];
                for (int k = 0; k < 4; k++) {
                    opts[k] = optArr.optString(k, "").replaceFirst("(?i)^[A-D][).:\\s]+", "").trim();
                }
                int ans = Math.max(0, Math.min(3, qObj.optInt("ans", 0)));
                String fmt = qObj.optString("format", "NTA 2027 Pattern").trim();
                String exp = qObj.optString("exp", qObj.optString("explanation", "")).trim();
                String form = qObj.optString("formula", "").trim();
                list.add(new QuizQuestion(qText, fmt, opts, ans, exp, form));
            }
            if (list.isEmpty()) return null;
            String id = "neet_" + System.currentTimeMillis();
            String stamp = new SimpleDateFormat("d MMM, h:mm a", Locale.US).format(new Date());
            return new QuizPack(id, title, subject, difficulty, stamp, list);
        } catch (Exception e) {
            return null;
        }
    }

    private static FlashcardDeck parseFlashcardsJson(String raw, String fallbackTopic) {
        if (raw == null || raw.isBlank()) return null;
        String cleaned = raw.trim();
        int firstBrace = cleaned.indexOf('{');
        int lastBrace = cleaned.lastIndexOf('}');
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            cleaned = cleaned.substring(firstBrace, lastBrace + 1);
        }
        try {
            JSONObject obj = new JSONObject(cleaned);
            String title = obj.optString("title", "Flashcards: " + fallbackTopic).trim();
            JSONArray arr = obj.optJSONArray("cards");
            if (arr == null || arr.length() == 0) return null;
            List<Flashcard> list = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject co = arr.optJSONObject(i);
                if (co == null) continue;
                String fr = co.optString("front", "").trim();
                String bk = co.optString("back", "").trim();
                String tg = co.optString("tag", "NCERT").trim();
                if (!fr.isEmpty() && !bk.isEmpty()) {
                    list.add(new Flashcard(fr, bk, tg));
                }
            }
            if (list.isEmpty()) return null;
            String id = "fc_" + System.currentTimeMillis();
            String stamp = new SimpleDateFormat("d MMM, h:mm a", Locale.US).format(new Date());
            return new FlashcardDeck(id, title, stamp, list);
        } catch (Exception e) {
            return null;
        }
    }

    private static File saveQuizPack(Context ctx, QuizPack pack) {
        try {
            File dir = new File(ctx.getFilesDir(), "neet_quizzes");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, pack.id() + ".json");
            JSONObject root = new JSONObject();
            root.put("id", pack.id());
            root.put("title", pack.title());
            root.put("subject", pack.subject());
            root.put("difficulty", pack.difficulty());
            root.put("createdAt", pack.createdAt());
            JSONArray qArr = new JSONArray();
            for (QuizQuestion q : pack.questions()) {
                JSONObject qo = new JSONObject();
                qo.put("q", q.question());
                qo.put("format", q.formatTag());
                qo.put("ans", q.correctIndex());
                qo.put("exp", q.explanation());
                qo.put("formula", q.formulaHint());
                JSONArray oa = new JSONArray();
                for (String opt : q.options()) oa.put(opt);
                qo.put("options", oa);
                qArr.put(qo);
            }
            root.put("questions", qArr);
            try (FileOutputStream fos = new FileOutputStream(f)) {
                fos.write(root.toString().getBytes(StandardCharsets.UTF_8));
            }
            return f;
        } catch (Exception e) {
            return null;
        }
    }

    private static File saveFlashcardDeck(Context ctx, FlashcardDeck deck) {
        try {
            File dir = new File(ctx.getFilesDir(), "neet_flashcards");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, deck.id() + ".json");
            JSONObject root = new JSONObject();
            root.put("id", deck.id());
            root.put("title", deck.title());
            root.put("createdAt", deck.createdAt());
            JSONArray arr = new JSONArray();
            for (Flashcard c : deck.cards()) {
                arr.put(new JSONObject().put("front", c.front()).put("back", c.back()).put("tag", c.tag()));
            }
            root.put("cards", arr);
            try (FileOutputStream fos = new FileOutputStream(f)) {
                fos.write(root.toString().getBytes(StandardCharsets.UTF_8));
            }
            return f;
        } catch (Exception e) {
            return null;
        }
    }

    static QuizPack loadQuizPack(String filePath) {
        if (filePath == null || filePath.isBlank()) return null;
        try {
            File f = new File(filePath);
            if (!f.isFile()) return null;
            byte[] bytes = java.nio.file.Files.readAllBytes(f.toPath());
            JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            JSONArray arr = root.optJSONArray("questions");
            if (arr == null || arr.length() == 0) return null;
            List<QuizQuestion> list = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject qo = arr.optJSONObject(i);
                if (qo == null) continue;
                JSONArray oa = qo.optJSONArray("options");
                if (oa == null || oa.length() < 4) continue;
                String[] opts = {oa.optString(0), oa.optString(1), oa.optString(2), oa.optString(3)};
                list.add(new QuizQuestion(
                    qo.optString("q"),
                    qo.optString("format", "NTA Pattern"),
                    opts,
                    Math.max(0, Math.min(3, qo.optInt("ans", 0))),
                    qo.optString("exp"),
                    qo.optString("formula")
                ));
            }
            return new QuizPack(
                root.optString("id"),
                root.optString("title", "NEET Practice Test"),
                root.optString("subject", "NEET 2027"),
                root.optString("difficulty", "NTA Pattern"),
                root.optString("createdAt", ""),
                list
            );
        } catch (Exception e) {
            return null;
        }
    }

    static FlashcardDeck loadFlashcardDeck(String filePath) {
        if (filePath == null || filePath.isBlank()) return null;
        try {
            File f = new File(filePath);
            if (!f.isFile()) return null;
            byte[] bytes = java.nio.file.Files.readAllBytes(f.toPath());
            JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            JSONArray arr = root.optJSONArray("cards");
            if (arr == null || arr.length() == 0) return null;
            List<Flashcard> list = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject co = arr.optJSONObject(i);
                if (co == null) continue;
                list.add(new Flashcard(co.optString("front"), co.optString("back"), co.optString("tag", "NCERT")));
            }
            return new FlashcardDeck(root.optString("id"), root.optString("title", "NEET Flashcards"), root.optString("createdAt", ""), list);
        } catch (Exception e) {
            return null;
        }
    }

    static String buildQuizTextForPdf(QuizPack pack) {
        StringBuilder sb = new StringBuilder();
        sb.append("1. TEST DETAILS\n");
        sb.append("Topic: ").append(pack.title()).append("\n");
        sb.append("Subject: ").append(pack.subject()).append(" | Level: ").append(pack.difficulty()).append("\n");
        sb.append("Total Questions: ").append(pack.questions().size()).append(" (NEET Marking: +4 Correct, -1 Wrong)\n\n");
        sb.append("2. PRACTICE QUESTIONS (NTA 2027 PATTERN)\n");
        String[] letters = {"A", "B", "C", "D"};
        for (int i = 0; i < pack.questions().size(); i++) {
            QuizQuestion q = pack.questions().get(i);
            sb.append("Q").append(i + 1).append(" [").append(q.formatTag()).append("]: ").append(q.question()).append("\n");
            for (int k = 0; k < 4; k++) {
                sb.append("   ").append(letters[k]).append(". ").append(q.options()[k]).append("\n");
            }
            sb.append("\n");
        }
        sb.append("3. ANSWER KEY, FORMULAS & EXPLANATIONS\n");
        for (int i = 0; i < pack.questions().size(); i++) {
            QuizQuestion q = pack.questions().get(i);
            sb.append("Q").append(i + 1).append(" -> Correct: ").append(letters[q.correctIndex()]);
            if (!q.formulaHint().isEmpty()) sb.append(" | Formula/Rule: ").append(q.formulaHint());
            sb.append("\n   Explanation: ").append(q.explanation()).append("\n\n");
        }
        return sb.toString();
    }

    static String buildFlashcardsTextForPdf(FlashcardDeck deck) {
        StringBuilder sb = new StringBuilder();
        sb.append("1. FLASHCARDS DECK: ").append(deck.title()).append("\n");
        sb.append("Total Cards: ").append(deck.cards().size()).append("\n\n");
        sb.append("2. ACTIVE RECALL CARDS\n");
        for (int i = 0; i < deck.cards().size(); i++) {
            Flashcard c = deck.cards().get(i);
            sb.append("Card ").append(i + 1).append(" [").append(c.tag()).append("]\n");
            sb.append("Q: ").append(c.front()).append("\n");
            sb.append("A: ").append(c.back()).append("\n\n");
        }
        return sb.toString();
    }

    static void showFlashcardsDialog(Activity act, AbuzarVault vault, String deckPath) {
        FlashcardDeck deck = loadFlashcardDeck(deckPath);
        if (deck == null || deck.cards().isEmpty()) {
            Toast.makeText(act, "Flashcards file nahi mili.", Toast.LENGTH_SHORT).show();
            return;
        }
        float d = act.getResources().getDisplayMetrics().density;
        int total = deck.cards().size();
        final int[] idx = {0};
        final boolean[] flipped = {false};

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF07131C);
        root.setPadding(Math.round(14 * d), Math.round(12 * d), Math.round(14 * d), Math.round(12 * d));

        TextView progTv = new TextView(act);
        progTv.setTextColor(0xFF7DD3FC);
        progTv.setTextSize(12.5f);
        progTv.setTypeface(null, Typeface.BOLD);
        root.addView(progTv);

        LinearLayout cardBox = new LinearLayout(act);
        cardBox.setOrientation(LinearLayout.VERTICAL);
        cardBox.setGravity(Gravity.CENTER);
        cardBox.setPadding(Math.round(16 * d), Math.round(24 * d), Math.round(16 * d), Math.round(24 * d));
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.round(250 * d));
        cbLp.topMargin = Math.round(10 * d);
        cbLp.bottomMargin = Math.round(12 * d);
        cardBox.setLayoutParams(cbLp);

        TextView tagTv = new TextView(act);
        tagTv.setTextSize(11.5f);
        tagTv.setTypeface(null, Typeface.BOLD);
        tagTv.setPadding(0, 0, 0, Math.round(8 * d));

        TextView mainTv = new TextView(act);
        mainTv.setTextSize(15.5f);
        mainTv.setGravity(Gravity.CENTER);
        mainTv.setTypeface(null, Typeface.BOLD);

        TextView hintTv = new TextView(act);
        hintTv.setTextSize(11f);
        hintTv.setPadding(0, Math.round(14 * d), 0, 0);

        cardBox.addView(tagTv);
        cardBox.addView(mainTv);
        cardBox.addView(hintTv);
        root.addView(cardBox);

        LinearLayout navRow = new LinearLayout(act);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        Button prevBtn = makeNavBtn(act, "← Back", 0xFF102433, 0xFF93C5FD, d);
        Button pdfBtn = makeNavBtn(act, "📄 PDF", 0xFF2B144A, 0xFFE9D5FF, d);
        Button nextBtn = makeNavBtn(act, "Next →", 0xFF0E495C, 0xFFEAF9FF, d);
        LinearLayout.LayoutParams n1 = new LinearLayout.LayoutParams(0, Math.round(38 * d), 1f);
        n1.rightMargin = Math.round(6 * d);
        prevBtn.setLayoutParams(n1);
        LinearLayout.LayoutParams n2 = new LinearLayout.LayoutParams(0, Math.round(38 * d), 0.9f);
        n2.rightMargin = Math.round(6 * d);
        pdfBtn.setLayoutParams(n2);
        nextBtn.setLayoutParams(new LinearLayout.LayoutParams(0, Math.round(38 * d), 1f));
        navRow.addView(prevBtn);
        navRow.addView(pdfBtn);
        navRow.addView(nextBtn);
        root.addView(navRow);

        Runnable render = () -> {
            Flashcard c = deck.cards().get(idx[0]);
            progTv.setText("Card " + (idx[0] + 1) + " / " + total + (flipped[0] ? "  ·  ANSWER" : "  ·  QUESTION"));
            if (!flipped[0]) {
                cardBox.setBackground(pillBg(0xFF0C2236, 0xFF38BDF8, Math.round(18 * d)));
                tagTv.setText("🎯 " + c.tag());
                tagTv.setTextColor(0xFFFACC15);
                mainTv.setText(c.front());
                mainTv.setTextColor(0xFFEAF9FF);
                hintTv.setText("👆 जवाब देखने के लिए कार्ड पर टैप करें");
                hintTv.setTextColor(0xFF7DD3FC);
            } else {
                cardBox.setBackground(pillBg(0xFF0A3326, 0xFF22C55E, Math.round(18 * d)));
                tagTv.setText("✓ ANSWER & TRICK");
                tagTv.setTextColor(0xFF86EFAC);
                mainTv.setText(c.back());
                mainTv.setTextColor(0xFFD1FAE5);
                hintTv.setText("👆 वापस सवाल देखने के लिए टैप करें");
                hintTv.setTextColor(0xFFA7F3D0);
            }
            prevBtn.setEnabled(idx[0] > 0);
            prevBtn.setAlpha(idx[0] > 0 ? 1f : 0.45f);
            nextBtn.setText(idx[0] == total - 1 ? "Restart ↺" : "Next →");
        };

        cardBox.setOnClickListener(v -> {
            flipped[0] = !flipped[0];
            render.run();
        });
        prevBtn.setOnClickListener(v -> {
            if (idx[0] > 0) {
                idx[0]--;
                flipped[0] = false;
                render.run();
            }
        });
        nextBtn.setOnClickListener(v -> {
            idx[0] = (idx[0] + 1) % total;
            flipped[0] = false;
            render.run();
        });
        pdfBtn.setOnClickListener(v -> new Thread(() -> {
            ZoyaReportExporter.SavedPdf sp = ZoyaReportExporter.savePdfToDownloads(act, deck.title(), buildFlashcardsTextForPdf(deck), vault == null ? "Boss" : vault.activeSpeakerName());
            act.runOnUiThread(() -> {
                if (sp.ok() && sp.uri() != null) {
                    AbuzarBus.log("pdf", deck.title() + "|||" + sp.fileName() + "|||" + sp.uri().toString());
                    Toast.makeText(act, "✅ Flashcards PDF चैट बॉक्स में सेव हो गई!", Toast.LENGTH_SHORT).show();
                }
            });
        }).start());

        render.run();
        new AlertDialog.Builder(act)
            .setTitle("🃏 " + deck.title())
            .setView(root)
            .setNegativeButton("Close", null)
            .show();
    }

    static void showInteractiveQuizDialog(Activity act, AbuzarVault vault, String quizFilePath) {
        QuizPack pack = loadQuizPack(quizFilePath);
        if (pack == null || pack.questions().isEmpty()) {
            Toast.makeText(act, "Quiz file nahi mili — naya NEET test generate karein.", Toast.LENGTH_SHORT).show();
            return;
        }
        float d = act.getResources().getDisplayMetrics().density;
        int total = pack.questions().size();
        final int[] curIdx = {0};
        final int[] chosen = new int[total];
        for (int i = 0; i < total; i++) chosen[i] = -1;

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF07131C);
        root.setPadding(Math.round(14 * d), Math.round(12 * d), Math.round(14 * d), Math.round(12 * d));

        LinearLayout topBar = new LinearLayout(act);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        TextView progTv = new TextView(act);
        progTv.setTextColor(0xFF7DD3FC);
        progTv.setTextSize(12.2f);
        progTv.setTypeface(null, Typeface.BOLD);
        progTv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView wrongBadge = new TextView(act);
        wrongBadge.setTextColor(0xFFFFD6DC);
        wrongBadge.setTextSize(11.5f);
        wrongBadge.setTypeface(null, Typeface.BOLD);
        wrongBadge.setPadding(Math.round(9 * d), Math.round(4 * d), Math.round(9 * d), Math.round(4 * d));
        wrongBadge.setBackground(pillBg(0xFF5A1624, 0xFFF43F5E, Math.round(12 * d)));
        LinearLayout.LayoutParams wbLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        wbLp.rightMargin = Math.round(6 * d);
        wrongBadge.setLayoutParams(wbLp);

        TextView rightBadge = new TextView(act);
        rightBadge.setTextColor(0xFFD1FAE5);
        rightBadge.setTextSize(11.5f);
        rightBadge.setTypeface(null, Typeface.BOLD);
        rightBadge.setPadding(Math.round(9 * d), Math.round(4 * d), Math.round(9 * d), Math.round(4 * d));
        rightBadge.setBackground(pillBg(0xFF0A4A32, 0xFF22C55E, Math.round(12 * d)));

        topBar.addView(progTv);
        topBar.addView(wrongBadge);
        topBar.addView(rightBadge);
        root.addView(topBar);

        ScrollView scroll = new ScrollView(act);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.round(400 * d));
        scLp.topMargin = Math.round(10 * d);
        scLp.bottomMargin = Math.round(10 * d);
        scroll.setLayoutParams(scLp);

        LinearLayout body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        root.addView(scroll);

        LinearLayout navRow = new LinearLayout(act);
        navRow.setOrientation(LinearLayout.HORIZONTAL);

        Button prevBtn = makeNavBtn(act, "← Back", 0xFF102433, 0xFF93C5FD, d);
        Button jumpBtn = makeNavBtn(act, "🔢 Jump", 0xFF1A2838, 0xFFFDE68A, d);
        Button pdfBtn = makeNavBtn(act, "📄 PDF", 0xFF2B144A, 0xFFE9D5FF, d);
        Button nextBtn = makeNavBtn(act, "Next →", 0xFF0E495C, 0xFFEAF9FF, d);
        Button[] nArr = {prevBtn, jumpBtn, pdfBtn, nextBtn};
        for (int ni = 0; ni < nArr.length; ni++) {
            nArr[ni].setTextSize(11.2f);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, Math.round(38 * d), 1f);
            if (ni < nArr.length - 1) nlp.rightMargin = Math.round(5 * d);
            nArr[ni].setLayoutParams(nlp);
            navRow.addView(nArr[ni]);
        }
        root.addView(navRow);

        final Runnable[] renderRef = new Runnable[1];
        renderRef[0] = () -> {
            int okCnt = 0;
            int badCnt = 0;
            for (int i = 0; i < total; i++) {
                if (chosen[i] >= 0) {
                    if (chosen[i] == pack.questions().get(i).correctIndex()) okCnt++;
                    else badCnt++;
                }
            }
            int neetScore = okCnt * 4 - badCnt;
            wrongBadge.setText("✕ " + badCnt);
            rightBadge.setText("✓ " + okCnt);
            progTv.setText("Q " + (curIdx[0] + 1) + "/" + total + " · Score: " + neetScore + "/" + (total * 4));

            body.removeAllViews();
            QuizQuestion q = pack.questions().get(curIdx[0]);

            TextView fmtTv = new TextView(act);
            fmtTv.setText("🎯 " + q.formatTag());
            fmtTv.setTextColor(0xFFFACC15);
            fmtTv.setTextSize(11.5f);
            fmtTv.setTypeface(null, Typeface.BOLD);
            fmtTv.setPadding(0, 0, 0, Math.round(4 * d));
            body.addView(fmtTv);

            TextView qTv = new TextView(act);
            qTv.setText("Q" + (curIdx[0] + 1) + ". " + q.question());
            qTv.setTextColor(0xFFEAF9FF);
            qTv.setTextSize(14.5f);
            qTv.setTypeface(null, Typeface.BOLD);
            qTv.setPadding(0, 0, 0, Math.round(12 * d));
            body.addView(qTv);

            String[] letters = {"A", "B", "C", "D"};
            int picked = chosen[curIdx[0]];
            for (int oi = 0; oi < 4; oi++) {
                final int optIdx = oi;
                LinearLayout optCard = new LinearLayout(act);
                optCard.setOrientation(LinearLayout.VERTICAL);
                optCard.setPadding(Math.round(12 * d), Math.round(10 * d), Math.round(12 * d), Math.round(10 * d));
                LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                oLp.bottomMargin = Math.round(8 * d);
                optCard.setLayoutParams(oLp);

                int bg = 0xFF0E202E;
                int stroke = 0xFF1F475E;
                int txCol = 0xFFE3F4FF;
                String statusBadge = "";
                if (picked >= 0) {
                    if (optIdx == q.correctIndex()) {
                        bg = 0xFF0A3A28;
                        stroke = 0xFF22C55E;
                        txCol = 0xFFD1FAE5;
                        statusBadge = "   ✓ Correct answer";
                    } else if (optIdx == picked) {
                        bg = 0xFF451420;
                        stroke = 0xFFF43F5E;
                        txCol = 0xFFFFD6DC;
                        statusBadge = "   ✕ Wrong";
                    }
                }
                optCard.setBackground(pillBg(bg, stroke, Math.round(12 * d)));

                TextView optTv = new TextView(act);
                optTv.setText(letters[oi] + ".  " + q.options()[oi] + statusBadge);
                optTv.setTextColor(txCol);
                optTv.setTextSize(13.5f);
                if (picked >= 0 && (optIdx == q.correctIndex() || optIdx == picked)) {
                    optTv.setTypeface(null, Typeface.BOLD);
                }
                optCard.addView(optTv);

                if (picked >= 0 && optIdx == q.correctIndex()) {
                    if (!q.formulaHint().isEmpty()) {
                        TextView fmTv = new TextView(act);
                        fmTv.setText("📐 Formula / Rule: " + q.formulaHint());
                        fmTv.setTextColor(0xFFFDE047);
                        fmTv.setTextSize(12f);
                        fmTv.setPadding(0, Math.round(6 * d), 0, Math.round(2 * d));
                        optCard.addView(fmTv);
                    }
                    if (!q.explanation().isEmpty()) {
                        TextView exTv = new TextView(act);
                        exTv.setText("💡 " + q.explanation());
                        exTv.setTextColor(0xFFBAE6FD);
                        exTv.setTextSize(12.2f);
                        exTv.setPadding(0, Math.round(4 * d), 0, 0);
                        optCard.addView(exTv);
                    }
                }

                optCard.setOnClickListener(v -> {
                    if (chosen[curIdx[0]] < 0) {
                        chosen[curIdx[0]] = optIdx;
                        renderRef[0].run();
                    }
                });
                body.addView(optCard);
            }

            prevBtn.setEnabled(curIdx[0] > 0);
            prevBtn.setAlpha(curIdx[0] > 0 ? 1f : 0.45f);
            nextBtn.setText(curIdx[0] == total - 1 ? "Summary ✓" : "Next →");
            scroll.scrollTo(0, 0);
        };

        prevBtn.setOnClickListener(v -> {
            if (curIdx[0] > 0) {
                curIdx[0]--;
                renderRef[0].run();
            }
        });
        jumpBtn.setOnClickListener(v -> {
            String[] labels = new String[total];
            for (int i = 0; i < total; i++) {
                String st = chosen[i] < 0 ? "⚪" : (chosen[i] == pack.questions().get(i).correctIndex() ? "✅" : "❌");
                String preview = pack.questions().get(i).question();
                if (preview.length() > 38) preview = preview.substring(0, 38) + "…";
                labels[i] = st + " Q" + (i + 1) + ": " + preview;
            }
            new AlertDialog.Builder(act)
                .setTitle("Jump to Question (" + total + " Total)")
                .setItems(labels, (d2, which) -> {
                    curIdx[0] = which;
                    renderRef[0].run();
                })
                .setNegativeButton("Close", null)
                .show();
        });
        pdfBtn.setOnClickListener(v -> new Thread(() -> {
            String pdfBody = buildQuizTextForPdf(pack);
            ZoyaReportExporter.SavedPdf sp = ZoyaReportExporter.savePdfToDownloads(act, pack.title(), pdfBody, vault == null ? "Boss" : vault.activeSpeakerName());
            act.runOnUiThread(() -> {
                if (sp.ok() && sp.uri() != null) {
                    AbuzarBus.log("pdf", pack.title() + "|||" + sp.fileName() + "|||" + sp.uri().toString());
                    Toast.makeText(act, "✅ Quiz PDF चैट बॉक्स और Downloads में सेव हो गई!", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(act, "PDF error: " + sp.error(), Toast.LENGTH_SHORT).show();
                }
            });
        }).start());

        AlertDialog dlg = new AlertDialog.Builder(act)
            .setTitle("🎯 " + pack.title())
            .setView(root)
            .setNegativeButton("Close", null)
            .create();

        nextBtn.setOnClickListener(v -> {
            if (curIdx[0] < total - 1) {
                curIdx[0]++;
                renderRef[0].run();
            } else {
                int okCnt = 0;
                int badCnt = 0;
                StringBuilder mistakes = new StringBuilder();
                for (int i = 0; i < total; i++) {
                    if (chosen[i] >= 0) {
                        if (chosen[i] == pack.questions().get(i).correctIndex()) okCnt++;
                        else {
                            badCnt++;
                            mistakes.append("• Q").append(i + 1).append(": ").append(pack.questions().get(i).formulaHint().isEmpty() ? pack.questions().get(i).formatTag() : pack.questions().get(i).formulaHint()).append("\n");
                        }
                    }
                }
                int score = okCnt * 4 - badCnt;
                int attempted = okCnt + badCnt;
                int acc = attempted == 0 ? 0 : Math.round((okCnt * 100f) / attempted);
                String summary = "🏆 क्विज़ सारांश: " + pack.title()
                    + "\n✓ सही: " + okCnt + " | ✕ गलत: " + badCnt + " | छोड़े: " + (total - attempted)
                    + "\n🎯 NEET स्कोर: " + score + " / " + (total * 4) + "  (Accuracy: " + acc + "%)";
                if (mistakes.length() > 0) {
                    summary += "\n\n📌 दोबारा रिविज़न करने वाले टॉपिक्स:\n" + mistakes.toString().trim();
                }
                AbuzarBus.log("ai", summary);
                new AlertDialog.Builder(act)
                    .setTitle("🏆 क्विज़ सारांश (Score Summary)")
                    .setMessage(summary)
                    .setPositiveButton("Done", (d3, w3) -> dlg.dismiss())
                    .setNeutralButton("Review Again", null)
                    .show();
            }
        });

        renderRef[0].run();
        dlg.show();
    }

    private static Button makeNavBtn(Context ctx, String label, int bg, int tx, float d) {
        Button b = new Button(ctx);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(12f);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextColor(tx);
        b.setBackground(pillBg(bg, 0xFF22D3EE, Math.round(12 * d)));
        return b;
    }

    private static GradientDrawable pillBg(int fill, int stroke, int rad) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(rad);
        g.setStroke(2, stroke);
        return g;
    }
}
