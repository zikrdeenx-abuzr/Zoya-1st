package com.neuropilot.assistant;

import android.content.ClipData;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Executive Publication-Grade PDF Studio for NeuroPilot Zoya.
 * Renders shaded Executive Summary / Risk Warning / Master Prompt callout boxes,
 * real bordered comparison tables (pipe-delimited), accent section headers, and crisp bullets.
 */
final class ZoyaReportExporter {
    record SavedPdf(boolean ok, String fileName, Uri uri, String error) {}

    private enum BlockType { SECTION, CALLOUT_INFO, CALLOUT_WARN, CALLOUT_PROMPT, TABLE, BULLET, PARAGRAPH, SPACER }
    private record LayoutBlock(BlockType type, String heading, List<String> lines, List<String[]> tableRows) {}

    static volatile String lastSavedPdfTitle = "";
    static volatile String lastSavedPdfText = "";

    private ZoyaReportExporter() {}

    static SavedPdf savePdfToDownloads(Context ctx, String topic, String reportBody, String authorName) {
        if (ctx == null) return new SavedPdf(false, "", null, "Context missing");
        if (reportBody == null || reportBody.isBlank()) {
            return new SavedPdf(false, "", null, "PDF ke liye koi content nahi mila.");
        }
        String safeTopic = (topic == null || topic.isBlank()) ? "Zoya Executive Report" : topic.trim();
        String slug = safeTopic.replaceAll("[^a-zA-Z0-9_-]+", "_").replaceAll("^_+|_+$", "");
        if (slug.isEmpty()) slug = "Report";
        if (slug.length() > 28) slug = slug.substring(0, 28);
        String ts = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String fileName = "Zoya_" + slug + "_" + ts + ".pdf";

        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Zoya_PDFs");

        Uri uri = null;
        try {
            uri = ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri != null) {
                String err = writePdfDocumentToUri(ctx, uri, safeTopic, reportBody, authorName);
                if (err == null) {
                    AbuzarBus.lastPdfUri = uri.toString();
                    AbuzarBus.lastPdfName = fileName;
                    lastSavedPdfTitle = safeTopic;
                    lastSavedPdfText = reportBody;
                    return new SavedPdf(true, fileName, uri, "");
                }
                try { ctx.getContentResolver().delete(uri, null, null); } catch (Exception ignored) {}
            }
        } catch (Exception e) {
            if (uri != null) {
                try { ctx.getContentResolver().delete(uri, null, null); } catch (Exception ignored) {}
            }
        }
        try {
            java.io.File privPdf = com.neuropilot.assistant.repair.PdfAttachment.create(ctx, safeTopic + "\n\n" + reportBody);
            int pages = com.neuropilot.assistant.repair.PdfAttachment.verifyPageCount(privPdf);
            if (pages <= 0) {
                return new SavedPdf(false, fileName, null, "PDF verification failed (0 readable pages)");
            }
            Uri fpUri = com.neuropilot.assistant.repair.PdfAttachment.contentUri(ctx, privPdf);
            AbuzarBus.lastPdfUri = fpUri.toString();
            AbuzarBus.lastPdfName = privPdf.getName();
            lastSavedPdfTitle = safeTopic;
            lastSavedPdfText = reportBody;
            AbuzarBus.persistDurableVerified("pdf_" + System.currentTimeMillis(), "assistant", safeTopic, 1L, true, privPdf);
            return new SavedPdf(true, privPdf.getName(), fpUri, "");
        } catch (Exception fallbackEx) {
            return new SavedPdf(false, fileName, null, fallbackEx.getMessage() == null ? "PDF creation failed" : fallbackEx.getMessage());
        }
    }

    static boolean openPdfUri(Context ctx, Uri uri) {
        if (ctx == null || uri == null) return false;
        try {
            Intent view = new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(uri, "application/pdf");
            view.setClipData(ClipData.newRawUri("PDF", uri));
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            Intent chooser = Intent.createChooser(view, "Open PDF");
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(chooser);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static boolean sharePdfUri(Context ctx, Uri uri, String targetPkg, String caption) {
        if (ctx == null || uri == null) return false;
        String safeCaption = (caption == null || caption.isBlank()) ? "Zoya Executive PDF" : caption.trim();
        try {
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("application/pdf");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.putExtra(Intent.EXTRA_SUBJECT, safeCaption);
            share.putExtra(Intent.EXTRA_TEXT, safeCaption);
            share.setClipData(ClipData.newRawUri("PDF", uri));
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            if (targetPkg != null && !targetPkg.isBlank()) {
                share.setPackage(targetPkg.trim());
                if (share.resolveActivity(ctx.getPackageManager()) != null) {
                    ctx.startActivity(share);
                    return true;
                }
                share.setPackage(null);
            }
            Intent chooser = Intent.createChooser(share, "Send PDF via WhatsApp / Gmail");
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(chooser);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static String exportResearchPdfToUri(Context ctx, Uri destUri, String topic, String reportBody, String authorName) {
        if (destUri == null) return "PDF save cancel ho gaya.";
        if (reportBody == null || reportBody.isBlank()) return "Abhi koi Deep Research report saved nahi hai. Pehle kisi topic par Deep Research chalayein.";
        String safeTopic = (topic == null || topic.isBlank()) ? "Deep Research Report" : topic.trim();
        String err = writePdfDocumentToUri(ctx, destUri, safeTopic, reportBody, authorName);
        if (err != null) return "PDF export error: " + err;
        AbuzarBus.lastPdfUri = destUri.toString();
        AbuzarBus.lastPdfName = safeTopic + ".pdf";
        return "✅ Executive Deep Research PDF successfully save ho gayi! (" + safeTopic + ")";
    }

    private static String writePdfDocumentToUri(Context ctx, Uri destUri, String safeTopic, String reportBody, String authorName) {
        String stamp = new SimpleDateFormat("dd MMM yyyy · h:mm a", Locale.US).format(new Date());
        int pageW = 595;
        int pageH = 842;
        int margin = 40;
        int maxTextW = pageW - (margin * 2);
        int bottomLimit = pageH - 48;

        Paint headerBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        headerBg.setColor(0xFF071622);

        Paint accentLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        accentLine.setColor(0xFF22D3EE);
        accentLine.setStrokeWidth(2.6f);

        Paint softRule = new Paint(Paint.ANTI_ALIAS_FLAG);
        softRule.setColor(0xFFE2E8F0);
        softRule.setStrokeWidth(1.0f);

        Paint pillBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        pillBg.setColor(0xFF0E3A4D);

        Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        titlePaint.setColor(Color.WHITE);
        titlePaint.setTextSize(17.5f);
        titlePaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

        Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        subPaint.setColor(0xFF7DD3FC);
        subPaint.setTextSize(9.5f);
        subPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

        Paint metaPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        metaPaint.setColor(0xFFCBD5E1);
        metaPaint.setTextSize(9.5f);

        Paint headPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        headPaint.setColor(0xFF0B2E42);
        headPaint.setTextSize(12.2f);
        headPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

        Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bodyPaint.setColor(0xFF1E293B);
        bodyPaint.setTextSize(10.6f);
        bodyPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));

        Paint bulletDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bulletDotPaint.setColor(0xFF0EA5E9);

        Paint tblHdrBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        tblHdrBg.setColor(0xFF0D2A3D);

        Paint tblHdrTxt = new Paint(Paint.ANTI_ALIAS_FLAG);
        tblHdrTxt.setColor(Color.WHITE);
        tblHdrTxt.setTextSize(9.5f);
        tblHdrTxt.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

        Paint tblCellTxt = new Paint(Paint.ANTI_ALIAS_FLAG);
        tblCellTxt.setColor(0xFF1E293B);
        tblCellTxt.setTextSize(9.2f);

        Paint tblZebra = new Paint(Paint.ANTI_ALIAS_FLAG);
        tblZebra.setColor(0xFFF8FAFC);

        Paint tblBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
        tblBorder.setColor(0xFFCBD5E1);
        tblBorder.setStyle(Paint.Style.STROKE);
        tblBorder.setStrokeWidth(0.8f);

        Paint footPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        footPaint.setColor(0xFF64748B);
        footPaint.setTextSize(8.8f);

        List<LayoutBlock> blocks = parseExecutiveBlocks(reportBody, bodyPaint, maxTextW);
        PdfDocument doc = new PdfDocument();
        try {
            int pageNum = 1;
            PdfDocument.Page page = doc.startPage(new PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create());
            Canvas canvas = page.getCanvas();
            int y = drawPageHeader(canvas, pageNum, pageW, margin, safeTopic, authorName, stamp, headerBg, accentLine, pillBg, subPaint, titlePaint, metaPaint, footPaint);

            for (LayoutBlock blk : blocks) {
                if (pageNum > 36) break;

                if (blk.type() == BlockType.SPACER) {
                    y += 6;
                    continue;
                }

                if (blk.type() == BlockType.SECTION) {
                    if (y + 34 > bottomLimit) {
                        drawPageFooter(canvas, pageNum, pageW, pageH, margin, softRule, footPaint);
                        doc.finishPage(page);
                        pageNum++;
                        page = doc.startPage(new PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create());
                        canvas = page.getCanvas();
                        y = drawPageHeader(canvas, pageNum, pageW, margin, safeTopic, authorName, stamp, headerBg, accentLine, pillBg, subPaint, titlePaint, metaPaint, footPaint);
                    }
                    y += 8;
                    Paint barP = new Paint(Paint.ANTI_ALIAS_FLAG);
                    barP.setColor(0xFF0EA5E9);
                    canvas.drawRoundRect(new RectF(margin, y - 11, margin + 3.5f, y + 3), 2f, 2f, barP);
                    List<String> hLines = wrapSingleParagraph(blk.heading(), headPaint, maxTextW - 12);
                    for (String hl : hLines) {
                        canvas.drawText(hl, margin + 10, y, headPaint);
                        y += 15;
                    }
                    canvas.drawLine(margin, y - 6, pageW - margin, y - 6, softRule);
                    y += 5;
                    continue;
                }

                if (blk.type() == BlockType.CALLOUT_INFO || blk.type() == BlockType.CALLOUT_WARN || blk.type() == BlockType.CALLOUT_PROMPT) {
                    int fillCol = blk.type() == BlockType.CALLOUT_WARN ? 0xFFFEF2F2
                        : (blk.type() == BlockType.CALLOUT_PROMPT ? 0xFFF1F5F9 : 0xFFEDF7FC);
                    int stripeCol = blk.type() == BlockType.CALLOUT_WARN ? 0xFFEF4444
                        : (blk.type() == BlockType.CALLOUT_PROMPT ? 0xFF6366F1 : 0xFF0EA5E9);
                    int titleCol = blk.type() == BlockType.CALLOUT_WARN ? 0xFF991B1B
                        : (blk.type() == BlockType.CALLOUT_PROMPT ? 0xFF312E81 : 0xFF075985);

                    List<String> cLines = blk.lines();
                    int idx = 0;
                    boolean firstSlice = true;
                    while (idx < cLines.size() || firstSlice) {
                        int avail = bottomLimit - y;
                        int minNeeded = (firstSlice ? 46 : 32);
                        if (avail < minNeeded) {
                            drawPageFooter(canvas, pageNum, pageW, pageH, margin, softRule, footPaint);
                            doc.finishPage(page);
                            pageNum++;
                            if (pageNum > 36) break;
                            page = doc.startPage(new PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create());
                            canvas = page.getCanvas();
                            y = drawPageHeader(canvas, pageNum, pageW, margin, safeTopic, authorName, stamp, headerBg, accentLine, pillBg, subPaint, titlePaint, metaPaint, footPaint);
                            avail = bottomLimit - y;
                        }
                        int headerSpace = firstSlice && !blk.heading().isEmpty() ? 20 : 4;
                        int maxFitLines = Math.max(1, (avail - headerSpace - 20) / 14);
                        int end = Math.min(cLines.size(), idx + maxFitLines);
                        int sliceCount = Math.max(0, end - idx);
                        int boxH = headerSpace + (sliceCount * 14) + 16;

                        Paint boxFill = new Paint(Paint.ANTI_ALIAS_FLAG);
                        boxFill.setColor(fillCol);
                        RectF boxR = new RectF(margin, y, pageW - margin, y + boxH);
                        canvas.drawRoundRect(boxR, 8f, 8f, boxFill);

                        Paint stripeP = new Paint(Paint.ANTI_ALIAS_FLAG);
                        stripeP.setColor(stripeCol);
                        canvas.drawRoundRect(new RectF(margin, y, margin + 4.5f, y + boxH), 3f, 3f, stripeP);

                        int cy = y + 15;
                        if (firstSlice && !blk.heading().isEmpty()) {
                            Paint ctP = new Paint(headPaint);
                            ctP.setTextSize(10.8f);
                            ctP.setColor(titleCol);
                            canvas.drawText(blk.heading(), margin + 14, cy, ctP);
                            cy += 18;
                        }
                        for (int k = idx; k < end; k++) {
                            canvas.drawText(cLines.get(k), margin + 14, cy, bodyPaint);
                            cy += 14;
                        }
                        y += boxH + 10;
                        idx = end;
                        firstSlice = false;
                        if (idx >= cLines.size()) break;
                    }
                    continue;
                }

                if (blk.type() == BlockType.TABLE && blk.tableRows() != null && !blk.tableRows().isEmpty()) {
                    List<String[]> rows = blk.tableRows();
                    int cols = Math.max(2, Math.min(4, rows.get(0).length));
                    float colW = (float) maxTextW / cols;
                    for (int rIdx = 0; rIdx < rows.size(); rIdx++) {
                        String[] row = rows.get(rIdx);
                        boolean isHdr = (rIdx == 0);
                        Paint cellP = isHdr ? tblHdrTxt : tblCellTxt;
                        List<List<String>> wrappedCells = new ArrayList<>();
                        int maxLines = 1;
                        for (int cIdx = 0; cIdx < cols; cIdx++) {
                            String cellVal = cIdx < row.length ? row[cIdx].trim() : "";
                            List<String> wl = wrapSingleParagraph(cellVal, cellP, (int) (colW - 12));
                            if (wl.isEmpty()) wl.add("");
                            wrappedCells.add(wl);
                            if (wl.size() > maxLines) maxLines = wl.size();
                        }
                        int rowH = (maxLines * 12) + 12;
                        if (y + rowH > bottomLimit) {
                            drawPageFooter(canvas, pageNum, pageW, pageH, margin, softRule, footPaint);
                            doc.finishPage(page);
                            pageNum++;
                            if (pageNum > 36) break;
                            page = doc.startPage(new PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create());
                            canvas = page.getCanvas();
                            y = drawPageHeader(canvas, pageNum, pageW, margin, safeTopic, authorName, stamp, headerBg, accentLine, pillBg, subPaint, titlePaint, metaPaint, footPaint);
                        }
                        RectF rowRect = new RectF(margin, y, pageW - margin, y + rowH);
                        if (isHdr) {
                            canvas.drawRect(rowRect, tblHdrBg);
                        } else if (rIdx % 2 == 0) {
                            canvas.drawRect(rowRect, tblZebra);
                        }
                        canvas.drawRect(rowRect, tblBorder);
                        for (int cIdx = 0; cIdx < cols; cIdx++) {
                            float cx = margin + cIdx * colW;
                            if (cIdx > 0) canvas.drawLine(cx, y, cx, y + rowH, tblBorder);
                            List<String> wl = wrappedCells.get(cIdx);
                            float ty = y + 14;
                            for (String s : wl) {
                                canvas.drawText(s, cx + 6, ty, cellP);
                                ty += 12;
                            }
                        }
                        y += rowH;
                    }
                    y += 10;
                    continue;
                }

                // BULLET or PARAGRAPH
                boolean isBullet = blk.type() == BlockType.BULLET;
                int xOff = isBullet ? (margin + 14) : margin;
                for (int li = 0; li < blk.lines().size(); li++) {
                    if (y + 16 > bottomLimit) {
                        drawPageFooter(canvas, pageNum, pageW, pageH, margin, softRule, footPaint);
                        doc.finishPage(page);
                        pageNum++;
                        if (pageNum > 36) break;
                        page = doc.startPage(new PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create());
                        canvas = page.getCanvas();
                        y = drawPageHeader(canvas, pageNum, pageW, margin, safeTopic, authorName, stamp, headerBg, accentLine, pillBg, subPaint, titlePaint, metaPaint, footPaint);
                    }
                    if (isBullet && li == 0) {
                        canvas.drawCircle(margin + 5, y - 3.5f, 2.3f, bulletDotPaint);
                    }
                    canvas.drawText(blk.lines().get(li), xOff, y, bodyPaint);
                    y += 14;
                }
                y += isBullet ? 3 : 5;
            }

            drawPageFooter(canvas, pageNum, pageW, pageH, margin, softRule, footPaint);
            doc.finishPage(page);

            try (OutputStream out = ctx.getContentResolver().openOutputStream(destUri)) {
                if (out == null) return "PDF file write nahi ho paayi.";
                doc.writeTo(out);
                out.flush();
            }
            return null;
        } catch (Exception e) {
            return e.getMessage() == null ? "Write failed" : e.getMessage();
        } finally {
            doc.close();
        }
    }

    private static int drawPageHeader(
        Canvas canvas,
        int pageNum,
        int pageW,
        int margin,
        String safeTopic,
        String authorName,
        String stamp,
        Paint headerBg,
        Paint accentLine,
        Paint pillBg,
        Paint subPaint,
        Paint titlePaint,
        Paint metaPaint,
        Paint footPaint
    ) {
        canvas.drawColor(Color.WHITE);
        if (pageNum == 1) {
            List<String> tLines = wrapSingleParagraph(safeTopic, titlePaint, pageW - (margin * 2));
            if (tLines.size() > 2) tLines = tLines.subList(0, 2);
            int bannerH = 92 + (tLines.size() > 1 ? 20 : 0);
            canvas.drawRect(0, 0, pageW, bannerH, headerBg);
            canvas.drawLine(0, bannerH, pageW, bannerH, accentLine);

            canvas.drawRoundRect(new RectF(margin, 16, margin + 218, 34), 9f, 9f, pillBg);
            canvas.drawText("NEUROPILOT ZOYA · EXECUTIVE PDF", margin + 10, 28, subPaint);

            int ty = 56;
            for (String tl : tLines) {
                canvas.drawText(tl, margin, ty, titlePaint);
                ty += 21;
            }
            String who = (authorName == null || authorName.isBlank()) ? "Boss" : authorName;
            canvas.drawText("Prepared for: " + who + "   |   " + stamp + "   |   Multi-Stage Verified Brief", margin, bannerH - 13, metaPaint);
            return bannerH + 22;
        }
        String disp = safeTopic.length() > 58 ? safeTopic.substring(0, 58) + "…" : safeTopic;
        canvas.drawText("NEUROPILOT ZOYA  ·  " + disp, margin, 32, footPaint);
        canvas.drawLine(margin, 40, pageW - margin, 40, accentLine);
        return 60;
    }

    private static void drawPageFooter(Canvas canvas, int pageNum, int pageW, int pageH, int margin, Paint softRule, Paint footPaint) {
        canvas.drawLine(margin, pageH - 34, pageW - margin, pageH - 34, softRule);
        canvas.drawText("Generated by NeuroPilot Zoya v15.5 Ω · Executive Research Studio", margin, pageH - 18, footPaint);
        String pStr = "Page " + pageNum;
        canvas.drawText(pStr, pageW - margin - footPaint.measureText(pStr), pageH - 18, footPaint);
    }

    private static List<LayoutBlock> parseExecutiveBlocks(String text, Paint bodyPaint, int maxW) {
        List<LayoutBlock> out = new ArrayList<>();
        String[] rawLines = text.replace("\r\n", "\n").split("\n");
        int i = 0;
        while (i < rawLines.length) {
            String ln = rawLines[i].trim();
            if (ln.isEmpty()) {
                out.add(new LayoutBlock(BlockType.SPACER, "", List.of(), null));
                i++;
                continue;
            }

            // Detect pipe-delimited table blocks (at least 2 rows with >= 1 pipe)
            if (ln.contains("|") && !ln.startsWith("http")) {
                List<String[]> tRows = new ArrayList<>();
                int j = i;
                while (j < rawLines.length) {
                    String rl = rawLines[j].trim();
                    if (!rl.contains("|")) break;
                    String cleaned = rl.replaceAll("^\\||\\|$", "").trim();
                    // Skip markdown separator row like ---|---|---
                    if (cleaned.matches("^[\\-:|\\s]+$")) {
                        j++;
                        continue;
                    }
                    String[] parts = cleaned.split("\\|");
                    if (parts.length >= 2) tRows.add(parts);
                    j++;
                }
                if (tRows.size() >= 2) {
                    out.add(new LayoutBlock(BlockType.TABLE, "", List.of(), tRows));
                    i = j;
                    continue;
                }
            }

            // Detect Numbered Executive Sections (1. EXECUTIVE SUMMARY, 4. PEHLE SE WARNING, 6. MASTER PROMPT, etc.)
            if (ln.matches("^[1-9]\\.\\s+[A-Z].*")) {
                String up = ln.toUpperCase(Locale.ROOT);
                BlockType calloutType = null;
                if (up.contains("EXECUTIVE SUMMARY") || up.contains("BOTTOM LINE")) {
                    calloutType = BlockType.CALLOUT_INFO;
                } else if (up.contains("WARNING") || up.contains("RISK") || up.contains("MISTAKE")) {
                    calloutType = BlockType.CALLOUT_WARN;
                } else if (up.contains("MASTER PROMPT") || up.contains("READY-TO-USE PROMPT")) {
                    calloutType = BlockType.CALLOUT_PROMPT;
                }

                if (calloutType != null) {
                    String heading = ln;
                    List<String> collected = new ArrayList<>();
                    int colonIdx = ln.indexOf(':');
                    if (colonIdx > 4 && colonIdx < ln.length() - 2) {
                        heading = ln.substring(0, colonIdx).trim();
                        String inlineTail = ln.substring(colonIdx + 1).trim();
                        if (!inlineTail.isEmpty()) {
                            collected.addAll(wrapSingleParagraph(inlineTail, bodyPaint, maxW - 28));
                        }
                    }
                    int j = i + 1;
                    while (j < rawLines.length) {
                        String nxt = rawLines[j].trim();
                        if (nxt.matches("^[1-9]\\.\\s+[A-Z].*")) break;
                        if (nxt.contains("|") && j + 1 < rawLines.length && rawLines[j + 1].contains("|")) break;
                        if (!nxt.isEmpty()) {
                            collected.addAll(wrapSingleParagraph(nxt, bodyPaint, maxW - 28));
                        }
                        j++;
                    }
                    out.add(new LayoutBlock(calloutType, heading, collected, null));
                    i = j;
                    continue;
                }

                out.add(new LayoutBlock(BlockType.SECTION, ln, List.of(), null));
                i++;
                continue;
            }

            if (ln.startsWith("• ") || ln.startsWith("- ") || ln.startsWith("* ")) {
                String cleanB = ln.substring(2).trim();
                out.add(new LayoutBlock(BlockType.BULLET, "", wrapSingleParagraph(cleanB, bodyPaint, maxW - 18), null));
                i++;
                continue;
            }

            out.add(new LayoutBlock(BlockType.PARAGRAPH, "", wrapSingleParagraph(ln, bodyPaint, maxW), null));
            i++;
        }
        return out;
    }

    private static List<String> wrapSingleParagraph(String text, Paint paint, int maxWidth) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        String trimmed = text.trim();
        if (trimmed.isEmpty()) return out;
        int safeW = Math.max(80, maxWidth);
        String[] words = trimmed.split("\\s+");
        StringBuilder cur = new StringBuilder();
        for (String w : words) {
            String test = cur.length() == 0 ? w : (cur + " " + w);
            if (paint.measureText(test) <= safeW) {
                cur.setLength(0);
                cur.append(test);
            } else {
                if (cur.length() > 0) out.add(cur.toString());
                cur.setLength(0);
                cur.append(w);
            }
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }
}
