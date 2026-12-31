package com.neuropilot.assistant;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

final class ZoyaDocumentCreatorEngine {
    private ZoyaDocumentCreatorEngine() {}

    static String loadDocumentFromUri(Context ctx, AbuzarVault vault, Uri uri) {
        if (uri == null) return "Koi file select nahi hui.";
        String name = resolveDisplayName(ctx, uri);
        String low = name.toLowerCase(Locale.ROOT);
        String mime = ctx.getContentResolver().getType(uri);
        boolean isPdf = low.endsWith(".pdf") || (mime != null && mime.toLowerCase(Locale.ROOT).contains("pdf"));

        String extracted = isPdf ? extractPdfText(ctx, uri) : extractPlainText(ctx, uri);
        if (extracted == null || extracted.isBlank()) {
            return "File '" + name + "' se readable text extract nahi ho paaya. Clear PDF ya text/code file try karein.";
        }
        if (extracted.length() > 14000) extracted = extracted.substring(0, 14000);
        vault.setActiveDocTitle(name);
        vault.setActiveDocText(extracted);
        String msg = "✅ Document Loaded (" + name + " · " + extracted.length() + " chars)! Ab aap koi bhi sawal puch sakte hain (summary, key points, quiz, ya bug check).";
        AbuzarBus.log("sys", msg);
        return msg;
    }

    static String askAboutLoadedDocument(Context ctx, AbuzarVault vault, AbuzarBrainApi brainApi, String question) {
        String docText = vault.activeDocText();
        String title = vault.activeDocTitle();
        if (docText == null || docText.isBlank()) {
            return "Abhi koi PDF ya code document loaded nahi hai. Tools Folder -> PDF & DOC AI mein jakar pehle file load karein.";
        }
        String q = (question == null || question.isBlank()) ? "Is document ke 8 sabse important bullet points Hinglish mein samjhao." : question.trim();
        String sys = "You are " + vault.activePersonaName() + ", an expert Document Analyst & Code Reviewer. Answer in crisp Hinglish/English plain text (NO markdown ** or ##) strictly based on the attached document.";
        String prompt = "DOCUMENT: " + title + "\nCONTENT:\n" + docText + "\n\nUSER QUESTION: " + q;
        AbuzarBrainApi.Reply rep = brainApi.generateWithSystem(sys, prompt, null, false, 1200, 0.28, false);
        if (!rep.ok()) return "Document analysis error: " + rep.text();
        String clean = rep.text().replaceAll("[*_#`]", "").trim();
        vault.setLastResearchTopic("Doc: " + title);
        vault.setLastResearchReport(clean);
        AbuzarBus.log("ai", "📄 DOC ANALYSIS (" + title + "):\n\n" + clean);
        return clean.length() > 480 ? clean.substring(0, 480) : clean;
    }

    static String generateCreatorPackage(Context ctx, AbuzarVault vault, AbuzarBrainApi brainApi, String topic, String format) {
        String t = (topic == null || topic.isBlank()) ? "Black Holes & Hidden Secrets of the Universe" : topic.trim();
        String fmt = (format == null || format.isBlank()) ? "YouTube Documentary + Shorts" : format.trim();
        String sys = "You are an elite Viral Documentary & YouTube/Reels Script Architect for " + vault.activeSpeakerName() + ". "
            + "Write in engaging Hinglish/Hindi or English (plain text, NO markdown ** or ##). Structure into 5 clear sections:\n"
            + "1. VIRAL 5-SECOND HOOK (3 curiosity-gap hook options)\n"
            + "2. FULL HIGH-RETENTION SCRIPT (punchy pacing, cinematic pauses)\n"
            + "3. SCENE-BY-SCENE AI VISUAL PROMPTS (for Runway/Kling/Sora 16:9 or 9:16)\n"
            + "4. CLICK-WORTHY TITLES, THUMBNAIL TEXT & HASHTAGS\n"
            + "5. SPOKEN_BRIEF (2-sentence voice pitch).";
        AbuzarBrainApi.Reply rep = brainApi.generateWithSystem(sys, "Create a complete " + fmt + " package on topic: " + t, null, false, 1600, 0.55, false);
        if (!rep.ok()) return "Creator Studio error: " + rep.text();
        String clean = rep.text().replaceAll("[*_#`]", "").trim();
        vault.setLastResearchTopic("Script: " + t);
        vault.setLastResearchReport(clean);
        AbuzarBus.log("ai", "🎬 CREATOR STUDIO [" + fmt + "]: " + t + "\n\n" + clean);
        ZoyaInfiniteMemoryDb.get(ctx).saveMemory("CreatorScript", t + " (" + fmt + ")", 3, !vault.isPublicUserMode());
        return "Creator script & visual prompts ready for '" + t + "'! Full package chat mein aur PDF export ke liye save ho gaya hai.";
    }

    static String summarizeLecture(Context ctx, AbuzarVault vault, AbuzarBrainApi brainApi, String rawNotes) {
        if (rawNotes == null || rawNotes.isBlank()) return "Summarize karne ke liye lecture ya voice note text daalein.";
        String sys = "You are an elite Study Coach. Convert the notes into plain text (NO ** or ##): 1. CORE SUMMARY (3 lines), 2. KEY BULLETS, 3. ACTION CHECKLIST.";
        AbuzarBrainApi.Reply rep = brainApi.generateWithSystem(sys, rawNotes.trim(), null, false, 900, 0.25, false);
        if (!rep.ok()) return "Summary error: " + rep.text();
        String clean = rep.text().replaceAll("[*_#`]", "").trim();
        vault.setLastResearchTopic("Lecture Summary");
        vault.setLastResearchReport(clean);
        AbuzarBus.log("ai", "📝 LECTURE SUMMARY:\n\n" + clean);
        ZoyaInfiniteMemoryDb.get(ctx).saveMemory("StudyNotes", clean.length() > 260 ? clean.substring(0, 260) : clean, 4, !vault.isPublicUserMode());
        return clean.length() > 420 ? clean.substring(0, 420) : clean;
    }

    static String copyScreenOrPdfToClipboard(Context ctx, AbuzarVault vault, String source, String customText) {
        if (ctx == null) return "FAILED: Context unavailable.";
        String src = source == null ? "auto" : source.trim().toLowerCase(Locale.ROOT);
        String direct = customText == null ? "" : customText.trim();
        if (!direct.isEmpty()) {
            copyPlainText(ctx, "Zoya Copy", direct);
            String prev = direct.length() > 140 ? direct.substring(0, 140) + "..." : direct;
            AbuzarBus.log("ai", "📋 COPIED TO CLIPBOARD:\n" + direct);
            return "VERIFIED_COPIED: Clipboard par copy kar diya hai (" + direct.length() + " chars): " + prev;
        }

        if (ZoyaScreenVisionService.isProtectedScreenDetected()) {
            return "PROTECTED_SCREEN_DETECTED: Banking/UPI screen par copy allowed nahi hai.";
        }

        String activePkg = ZoyaAccessibilityService.activePackageName().toLowerCase(Locale.ROOT);
        boolean onSelfApp = activePkg.contains("neuropilot");
        boolean onPdfViewer = activePkg.contains("pdf") || activePkg.contains("drive") || activePkg.contains("docs")
            || activePkg.contains("files") || activePkg.contains("adobe") || activePkg.contains("wps")
            || activePkg.contains("office") || activePkg.contains("reader");

        String extracted = "";
        String originLabel = "";

        // 0) If user is inside NeuroPilot Zoya app itself and asks to copy PDF text, prefer the stored/generated PDF text first (do not OCR Zoya's own chat buttons!)
        if (onSelfApp && ("pdf".equals(src) || "stored_pdf".equals(src))) {
            if (ZoyaReportExporter.lastSavedPdfText != null && !ZoyaReportExporter.lastSavedPdfText.isBlank()) {
                extracted = ZoyaReportExporter.lastSavedPdfText.trim();
                originLabel = "Last Generated PDF (" + ZoyaReportExporter.lastSavedPdfTitle + ")";
            } else if (vault != null && vault.activeDocText() != null && !vault.activeDocText().isBlank()) {
                extracted = vault.activeDocText().trim();
                originLabel = "Loaded PDF/Doc (" + vault.activeDocTitle() + ")";
            }
        }

        // 1) If user is viewing an external PDF viewer or screen, run high-res on-device ML Kit OCR on live screen pixels!
        if (extracted.isEmpty() && !"stored_pdf".equals(src) && (onPdfViewer || !onSelfApp || "screen".equals(src))) {
            Bitmap scrBmp = ZoyaAccessibilityService.captureNonProtectedScreenBitmap();
            if (scrBmp == null) {
                scrBmp = ZoyaScreenVisionService.latestScreenBitmapCopy();
            }
            if (scrBmp != null) {
                try {
                    String ocrHi = "";
                    try { ocrHi = LocalVision.text(scrBmp, true); } catch (Throwable ignored) {}
                    String ocrLat = "";
                    try { ocrLat = LocalVision.text(scrBmp, false); } catch (Throwable ignored) {}
                    String best = (ocrHi != null && ocrHi.trim().length() >= (ocrLat == null ? 0 : ocrLat.trim().length()))
                        ? (ocrHi == null ? "" : ocrHi.trim())
                        : (ocrLat == null ? "" : ocrLat.trim());
                    if (best.length() >= 8) {
                        extracted = best;
                        originLabel = onPdfViewer ? "Open PDF Screen OCR" : "Live Screen OCR";
                    }
                } finally {
                    if (!scrBmp.isRecycled()) scrBmp.recycle();
                }
            }
        }

        // 2) If screen OCR returned empty or user specifically asked for loaded/generated PDF
        if (extracted.isEmpty() && ("pdf".equals(src) || "stored_pdf".equals(src) || "auto".equals(src))) {
            if (ZoyaReportExporter.lastSavedPdfText != null && !ZoyaReportExporter.lastSavedPdfText.isBlank()) {
                extracted = ZoyaReportExporter.lastSavedPdfText.trim();
                originLabel = "Last Generated PDF (" + ZoyaReportExporter.lastSavedPdfTitle + ")";
            } else if (vault != null && vault.activeDocText() != null && !vault.activeDocText().isBlank()) {
                extracted = vault.activeDocText().trim();
                originLabel = "Loaded PDF/Doc (" + vault.activeDocTitle() + ")";
            } else if (vault != null && vault.lastResearchReport() != null && !vault.lastResearchReport().isBlank()) {
                extracted = vault.lastResearchReport().trim();
                originLabel = "Last Report (" + vault.lastResearchTopic() + ")";
            }
        }

        // 3) Fallback to Accessibility clean screen text
        if (extracted.isEmpty()) {
            String accTxt = ZoyaAccessibilityService.extractCleanScreenText();
            if (accTxt != null && accTxt.length() >= 4) {
                extracted = accTxt;
                originLabel = "Active Screen Text";
            }
        }

        if (extracted.isEmpty()) {
            return "FAILED: Screen ya PDF se readable text nahi mila. Kripya PDF ko screen par khol kar rakhein ya Tools Folder -> PDF & DOC AI mein load karein.";
        }

        copyPlainText(ctx, "Zoya " + originLabel, extracted);
        String preview = extracted.length() > 160 ? extracted.substring(0, 160) + "..." : extracted;
        AbuzarBus.log("ai", "📋 COPIED (" + originLabel + "):\n" + extracted);
        return "VERIFIED_COPIED: " + originLabel + " ka poora text (" + extracted.length() + " chars) clipboard par copy kar diya hai. Preview: " + preview;
    }

    static void copyPlainText(Context ctx, String label, String text) {
        if (ctx == null || text == null || text.isEmpty()) return;
        Runnable job = () -> {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(android.content.ClipData.newPlainText(label == null ? "Zoya Copy" : label, text));
                }
            } catch (Throwable ignored) {}
        };
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            job.run();
        } else {
            new android.os.Handler(android.os.Looper.getMainLooper()).post(job);
        }
    }

    static String extractTextFromUriForCopy(Context ctx, Uri uri) {
        if (ctx == null || uri == null) return "";
        String name = resolveDisplayName(ctx, uri).toLowerCase(Locale.ROOT);
        String mime = ctx.getContentResolver().getType(uri);
        boolean isPdf = name.endsWith(".pdf") || (mime != null && mime.toLowerCase(Locale.ROOT).contains("pdf"));
        return isPdf ? extractPdfText(ctx, uri) : extractPlainText(ctx, uri);
    }

    private static String extractPdfText(Context ctx, Uri uri) {
        StringBuilder sb = new StringBuilder();
        try (ParcelFileDescriptor pfd = ctx.getContentResolver().openFileDescriptor(uri, "r")) {
            if (pfd == null) return "";
            try (PdfRenderer renderer = new PdfRenderer(pfd)) {
                int pages = Math.min(6, renderer.getPageCount());
                for (int i = 0; i < pages; i++) {
                    try (PdfRenderer.Page page = renderer.openPage(i)) {
                        int w = Math.min(1100, Math.max(480, page.getWidth() * 2));
                        int h = Math.max(600, (w * page.getHeight()) / Math.max(1, page.getWidth()));
                        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                        Canvas c = new Canvas(bmp);
                        c.drawColor(Color.WHITE);
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                        try {
                            String txt = LocalVision.text(bmp, true);
                            if (txt != null && !txt.isBlank()) {
                                sb.append("--- Page ").append(i + 1).append(" ---\n").append(txt.trim()).append("\n\n");
                            }
                        } catch (Exception | LinkageError ignored) {
                        } finally {
                            bmp.recycle();
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return sb.toString().trim();
    }

    private static String extractPlainText(Context ctx, Uri uri) {
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            if (in == null) return "";
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                if (out.size() > 64000) break;
            }
            return out.toString(StandardCharsets.UTF_8.name()).trim();
        } catch (Exception e) {
            return "";
        }
    }

    private static String resolveDisplayName(Context ctx, Uri uri) {
        try (Cursor c = ctx.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && !n.isBlank()) return n;
            }
        } catch (Exception ignored) {}
        return "Selected_Document";
    }
}
