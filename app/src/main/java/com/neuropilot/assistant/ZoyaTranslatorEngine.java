package com.neuropilot.assistant;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

final class ZoyaTranslatorEngine {
    private static final Map<String, String[]> OFFLINE_PHRASES = buildOfflinePhrasebook();

    private ZoyaTranslatorEngine() {}

    static String normalizeLanguage(String rawLang) {
        if (rawLang == null || rawLang.isBlank()) return "English";
        String l = rawLang.trim().toLowerCase(Locale.ROOT);
        if (l.equals("en") || l.contains("eng")) return "English";
        if (l.equals("hi") || l.contains("hind")) return "Hindi";
        if (l.equals("ur") || l.contains("urd")) return "Urdu";
        if (l.equals("de") || l.contains("germ") || l.contains("deutsch")) return "German";
        if (l.equals("ar") || l.contains("arab")) return "Arabic";
        if (l.equals("fr") || l.contains("fren")) return "French";
        if (l.equals("es") || l.contains("span")) return "Spanish";
        if (l.equals("ja") || l.contains("japan")) return "Japanese";
        if (l.equals("ko") || l.contains("korea")) return "Korean";
        return rawLang.trim();
    }

    static String translate(Context ctx, AbuzarVault vault, AbuzarBrainApi brainApi, String text, String targetLang) {
        if (text == null || text.isBlank()) return "Translate karne ke liye kuch boliye ya likhiye.";
        String cleanText = text.trim();
        String lang = normalizeLanguage(targetLang);

        if (!AbuzarNet.isOnline(ctx) || brainApi == null) {
            String offline = lookupOffline(cleanText, lang);
            if (!offline.isEmpty()) {
                copyToClipboardSafe(ctx, offline);
                AbuzarBus.log("ai", "🌐 Offline Translate → " + lang + ":\n" + offline);
                return offline + " (Offline phrasebook · copied)";
            }
            return "Internet OFF hai aur '" + cleanText + "' offline phrasebook mein nahi mila. Online hone par full AI translation chalega.";
        }

        String sys = "You are a precision real-time 2-way voice interpreter. Translate the user text accurately, idiomatically, and naturally into " + lang
            + ". Return ONLY the clean translation (plus a concise pronunciation hint in brackets if non-Latin script). Do NOT add explanations or markdown symbols.";
        AbuzarBrainApi.Reply rep = brainApi.generateWithSystem(sys, cleanText, null, false, 420, 0.22, false);
        if (!rep.ok()) {
            String offline = lookupOffline(cleanText, lang);
            if (!offline.isEmpty()) return offline + " (Offline fallback)";
            return "Translation error: " + rep.text();
        }
        String out = rep.text().replaceAll("[*_#`]", "").trim();
        copyToClipboardSafe(ctx, out);
        AbuzarBus.log("ai", "🌐 Translate → " + lang + " (Copied):\n" + out);
        return out;
    }

    static String dailyLanguageLesson(Context ctx, AbuzarVault vault, AbuzarBrainApi brainApi, String language) {
        String lang = (language == null || language.isBlank()) ? "German A1" : language.trim();
        if (!AbuzarNet.isOnline(ctx) || brainApi == null) {
            return "🎓 Offline German A1 Quick Drill:\n1. Guten Morgen (Good morning)\n2. Wie geht es dir? (Kaise ho?)\n3. Ich lerne Deutsch (Main German seekh raha hoon)\n4. Danke schön (Bahut shukriya)\n5. Zum Bahnhof (Station ki taraf — zu + dem = zum)";
        }
        String sys = "You are an elite Language Coach. Give a crisp, structured daily micro-lesson for " + lang
            + " in plain text (NO ** or ##): 5 high-frequency daily words with pronunciation + Hinglish meaning, 1 practical grammar rule (like Nominativ/Akkusativ/Dativ if German), and 2 real speaking practice sentences.";
        AbuzarBrainApi.Reply rep = brainApi.generateWithSystem(sys, "Give today's fresh practical lesson for " + lang, null, false, 700, 0.42, false);
        if (!rep.ok()) return "Language Coach error: " + rep.text();
        String out = rep.text().replaceAll("[*_#`]", "").trim();
        AbuzarBus.log("ai", "🎓 LANGUAGE COACH (" + lang + "):\n\n" + out);
        ZoyaInfiniteMemoryDb.get(ctx).saveMemory("LanguageCoach", lang + ": " + (out.length() > 220 ? out.substring(0, 220) : out), 3, vault == null || !vault.isPublicUserMode());
        return out.length() > 450 ? out.substring(0, 450) : out;
    }

    private static String lookupOffline(String raw, String lang) {
        String low = raw.toLowerCase(Locale.ROOT).replaceAll("[?.!]+$", "").trim();
        int idx = "German".equalsIgnoreCase(lang) ? 0 : ("Hindi".equalsIgnoreCase(lang) ? 1 : ("Urdu".equalsIgnoreCase(lang) ? 2 : 3));
        String[] row = OFFLINE_PHRASES.get(low);
        if (row != null && idx < row.length) return row[idx];
        for (Map.Entry<String, String[]> e : OFFLINE_PHRASES.entrySet()) {
            if (low.contains(e.getKey())) return e.getValue()[idx];
        }
        return "";
    }

    private static void copyToClipboardSafe(Context ctx, String text) {
        if (ctx == null || text == null || text.isBlank()) return;
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Zoya Translation", text));
        } catch (Throwable ignored) {}
    }

    private static Map<String, String[]> buildOfflinePhrasebook() {
        Map<String, String[]> m = new LinkedHashMap<>();
        // key -> {German, Hindi, Urdu, English}
        m.put("hello", new String[]{"Hallo", "नमस्ते (Namaste)", "السلام علیکم / ہیلو", "Hello"});
        m.put("good morning", new String[]{"Guten Morgen", "सुप्रभात (Good morning)", "صبح بخیر", "Good morning"});
        m.put("good night", new String[]{"Gute Nacht", "शुभ रात्रि", "شب بخیر", "Good night"});
        m.put("thank you", new String[]{"Danke schön", "धन्यवाद (Dhanyavaad)", "شکریہ (Shukriya)", "Thank you"});
        m.put("shukriya", new String[]{"Danke schön", "धन्यवाद", "شکریہ", "Thank you"});
        m.put("how are you", new String[]{"Wie geht es dir?", "आप कैसे हैं? (Aap kaise hain?)", "آپ کیسے ہیں؟", "How are you?"});
        m.put("kaise ho", new String[]{"Wie geht es dir?", "कैसे हो?", "کیسے ہو؟", "How are you?"});
        m.put("sorry", new String[]{"Entschuldigung", "माफ़ कीजिए (Maaf kijiye)", "معاف کیجیے", "I am sorry"});
        m.put("please", new String[]{"Bitte", "कृपया (Kripya)", "براہِ کرم", "Please"});
        m.put("water", new String[]{"Wasser", "पानी (Paani)", "پانی", "Water"});
        m.put("help", new String[]{"Hilfe! Bitte helfen Sie mir.", "मदद कीजिए!", "مدد کیجیے!", "Please help me."});
        m.put("where is", new String[]{"Wo ist...?", "कहाँ है...?", "کہاں ہے...؟", "Where is...?"});
        return m;
    }
}
