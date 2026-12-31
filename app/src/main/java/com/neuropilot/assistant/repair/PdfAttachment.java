package com.neuropilot.assistant.repair;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.text.StaticLayout;
import android.text.TextPaint;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.UUID;

/** Execute on IO worker. Keeps files private, verifies via PdfRenderer, attaches via scoped FileProvider. */
public final class PdfAttachment {
    public static final String AUTHORITY_SUFFIX = ".fileprovider";

    private PdfAttachment() {}

    public static File create(Context context, String text) throws IOException {
        if (text == null || text.trim().isEmpty() || text.length() > 100_000) {
            throw new IllegalArgumentException("Invalid document length");
        }
        File dir = new File(context.getFilesDir(), "zoya_documents");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Cannot create output directory");
        }
        File target = new File(dir, "Zoya_" + UUID.randomUUID().toString().substring(0, 8) + ".pdf");
        File temp = new File(dir, target.getName() + ".tmp");
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(12);
        StaticLayout layout = StaticLayout.Builder.obtain(text, 0, text.length(), paint, 515)
            .setLineSpacing(2, 1)
            .build();
        PdfDocument doc = new PdfDocument();
        try {
            int line = 0, page = 1;
            while (line < layout.getLineCount()) {
                int start = line;
                int top = layout.getLineTop(start);
                while (line < layout.getLineCount() && layout.getLineBottom(line) - top <= 760) line++;
                if (line == start) line++;
                PdfDocument.Page p = doc.startPage(new PdfDocument.PageInfo.Builder(595, 842, page++).create());
                p.getCanvas().save();
                p.getCanvas().clipRect(40, 40, 555, 40 + Math.min(760, layout.getLineBottom(line - 1) - top));
                p.getCanvas().translate(40, 40 - top);
                layout.draw(p.getCanvas());
                p.getCanvas().restore();
                doc.finishPage(p);
            }
            try (FileOutputStream out = new FileOutputStream(temp)) {
                doc.writeTo(out);
                out.getFD().sync();
            }
            if (temp.length() < 8 || !temp.renameTo(target)) {
                throw new IOException("PDF commit failed");
            }
            int verifiedPages = verifyPageCount(target);
            if (verifiedPages <= 0) {
                target.delete();
                throw new IOException("PDF verification failed");
            }
            return target;
        } finally {
            doc.close();
            if (temp.exists()) temp.delete();
        }
    }

    public static int verifyPageCount(File pdfFile) {
        if (pdfFile == null || !pdfFile.isFile() || pdfFile.length() < 8) return 0;
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(pfd)) {
            return renderer.getPageCount();
        } catch (Exception e) {
            return 0;
        }
    }

    public static Uri contentUri(Context context, File privatePdf) {
        return FileProvider.getUriForFile(
            context.getApplicationContext(),
            context.getPackageName() + AUTHORITY_SUFFIX,
            privatePdf
        );
    }
}
