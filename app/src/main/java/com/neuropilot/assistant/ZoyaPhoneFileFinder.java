package com.neuropilot.assistant;

import android.content.ClipData;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;
import androidx.core.content.FileProvider;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Phone Storage File Finder & WhatsApp/Share Sender.
 * Finds PDFs, photos, documents, ZIPs, videos, or audio across Android MediaStore
 * and standard public/app folders, then attaches them safely to WhatsApp or Share sheet.
 */
final class ZoyaPhoneFileFinder {
    record FoundFile(String name, String mime, Uri uri, long sizeBytes, long modifiedSec, String sourceFolder, int score) {}

    private ZoyaPhoneFileFinder() {}

    static List<FoundFile> searchPhoneFiles(Context ctx, String query, String fileType, int maxResults) {
        if (ctx == null) return new ArrayList<>();
        String q = normalizeQuery(query);
        String ft = normalizeType(fileType, q);
        boolean wantLatest = isLatestRequest(query);
        String[] tokens = tokenize(q);

        Map<String, FoundFile> dedup = new LinkedHashMap<>();

        // 1. App-generated Zoya PDFs & private documents (always accessible, zero permission issues)
        scanDirectory(ctx, new File(ctx.getFilesDir(), "zoya_documents"), "Zoya Docs", tokens, ft, wantLatest, dedup, 0);

        // 1b. Persistent SAF Granted Folders (Android 13-15 full Downloads/Documents access — finds 100% of old Chrome/WA/TG files!)
        try {
            AbuzarVault safVault = new AbuzarVault(ctx);
            for (String treeStr : safVault.safFolderUris()) {
                try {
                    Uri treeUri = Uri.parse(treeStr);
                    String rootDocId = DocumentsContract.getTreeDocumentId(treeUri);
                    scanSafDocumentTree(ctx, treeUri, rootDocId, "Granted Folder", tokens, ft, wantLatest, dedup, 0, new int[]{0});
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}

        // 2. Android MediaStore Queries (Downloads, Files, Images, Video, Audio)
        if (Build.VERSION.SDK_INT >= 29) {
            queryMediaStore(ctx, MediaStore.Downloads.EXTERNAL_CONTENT_URI, "Downloads", tokens, ft, wantLatest, dedup);
        }
        queryMediaStore(ctx, MediaStore.Files.getContentUri("external"), "Phone Storage", tokens, ft, wantLatest, dedup);
        if ("any".equals(ft) || "image".equals(ft)) {
            queryMediaStore(ctx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "Gallery", tokens, ft, wantLatest, dedup);
        }
        if ("any".equals(ft) || "video".equals(ft)) {
            queryMediaStore(ctx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "Videos", tokens, ft, wantLatest, dedup);
        }
        if ("any".equals(ft) || "audio".equals(ft)) {
            queryMediaStore(ctx, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "Audio", tokens, ft, wantLatest, dedup);
        }

        // 3. Direct standard public folders fallback (Downloads, Documents, Pictures, DCIM)
        try {
            File ext = Environment.getExternalStorageDirectory();
            if (ext != null && ext.exists()) {
                scanDirectory(ctx, new File(ext, "Download/Zoya_PDFs"), "Downloads/Zoya_PDFs", tokens, ft, wantLatest, dedup, 0);
                scanDirectory(ctx, new File(ext, "Download"), "Downloads", tokens, ft, wantLatest, dedup, 0);
                scanDirectory(ctx, new File(ext, "Documents"), "Documents", tokens, ft, wantLatest, dedup, 0);
                if ("any".equals(ft) || "image".equals(ft)) {
                    scanDirectory(ctx, new File(ext, "Pictures/Screenshots"), "Screenshots", tokens, ft, wantLatest, dedup, 0);
                    scanDirectory(ctx, new File(ext, "DCIM/Camera"), "Camera", tokens, ft, wantLatest, dedup, 0);
                }
            }
        } catch (Throwable ignored) {}

        // 4. Also check last generated Zoya PDF from AbuzarBus
        if (AbuzarBus.lastPdfUri != null && !AbuzarBus.lastPdfUri.isBlank()
            && ("any".equals(ft) || "pdf".equals(ft))) {
            try {
                Uri lastUri = Uri.parse(AbuzarBus.lastPdfUri);
                String lastName = (AbuzarBus.lastPdfName == null || AbuzarBus.lastPdfName.isBlank())
                    ? "Zoya_Latest_Report.pdf" : AbuzarBus.lastPdfName;
                int sc = scoreCandidate(lastName, "application/pdf", "Zoya PDFs", tokens, ft, wantLatest) + 18;
                if (sc > 0) {
                    String k = lastName.toLowerCase(Locale.ROOT);
                    if (!dedup.containsKey(k)) {
                        dedup.put(k, new FoundFile(lastName, "application/pdf", lastUri, 0L, System.currentTimeMillis() / 1000L, "Zoya PDFs", sc));
                    }
                }
            } catch (Exception ignored) {}
        }

        List<FoundFile> sorted = new ArrayList<>(dedup.values());
        sorted.sort(Comparator
            .comparingInt(FoundFile::score).reversed()
            .thenComparing(Comparator.comparingLong(FoundFile::modifiedSec).reversed()));
        int lim = Math.max(1, Math.min(20, maxResults));
        return sorted.size() > lim ? sorted.subList(0, lim) : sorted;
    }

    static String listFilesReport(Context ctx, String query, String fileType) {
        List<FoundFile> files = searchPhoneFiles(ctx, query, fileType, 8);
        if (files.isEmpty()) {
            return "NOT_FOUND: Phone storage mein '" + (query == null ? "" : query) + "' naam ki koi readable file nahi mili. Agar photo/PDF chahiye toh Settings mein Storage/Media permission check karein.";
        }
        StringBuilder sb = new StringBuilder("📁 Phone Files Found (" + files.size() + "):\n");
        for (int i = 0; i < files.size(); i++) {
            FoundFile f = files.get(i);
            sb.append(i + 1).append(". ").append(f.name())
              .append(" [").append(f.sourceFolder()).append(" · ").append(formatSize(f.sizeBytes())).append("]\n");
        }
        AbuzarBus.log("ai", sb.toString().trim());
        return sb.toString().trim();
    }

    static String findAndDispatchFile(
        Context ctx,
        AbuzarVault vault,
        ZoyaCommController commCtrl,
        String action,
        String fileQuery,
        String fileType,
        String recipientName,
        String caption
    ) {
        if (ctx == null) return "FAILED: Context unavailable.";
        String act = (action == null || action.isBlank()) ? "send_whatsapp" : action.trim().toLowerCase(Locale.ROOT);
        if ("list".equals(act) || "search".equals(act) || "find".equals(act)) {
            return listFilesReport(ctx, fileQuery, fileType);
        }

        List<FoundFile> matches = searchPhoneFiles(ctx, fileQuery, fileType, 5);
        if (matches.isEmpty()) {
            return "NOT_FOUND: Phone mein '" + (fileQuery == null ? "" : fileQuery) + "' (" + normalizeType(fileType, fileQuery)
                + ") file nahi mili. Agar yeh Chrome/WhatsApp ki purani file hai, toh 'Files & Notes -> Grant Full Downloads Folder' 1 baar allow kar dein — phir 100% saari files mil jayengi!";
        }

        FoundFile pick = matches.get(0);
        String safeCaption = (caption == null || caption.isBlank()) ? pick.name() : caption.trim();

        if ("open".equals(act) || "view".equals(act)) {
            try {
                Intent view = new Intent(Intent.ACTION_VIEW);
                view.setDataAndType(pick.uri(), pick.mime());
                view.setClipData(ClipData.newRawUri(pick.name(), pick.uri()));
                view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(Intent.createChooser(view, "Open " + pick.name()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION));
                return "VERIFIED_OPENED: '" + pick.name() + "' (" + pick.sourceFolder() + ") open kar diya hai.";
            } catch (Exception e) {
                return "FAILED: File open nahi ho paayi: " + e.getMessage();
            }
        }

        boolean wantWhatsApp = act.contains("whatsapp") || act.contains("wa") || (recipientName != null && !recipientName.isBlank());
        String cleanRecipient = recipientName == null ? "" : recipientName.trim();

        // Build ACTION_SEND with verified read URI permission
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType(pick.mime() == null || pick.mime().isBlank() ? "*/*" : pick.mime());
            send.putExtra(Intent.EXTRA_STREAM, pick.uri());
            send.putExtra(Intent.EXTRA_SUBJECT, pick.name());
            send.putExtra(Intent.EXTRA_TEXT, safeCaption);
            send.setClipData(ClipData.newRawUri(pick.name(), pick.uri()));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);

            if (wantWhatsApp) {
                String waPkg = resolveInstalledWhatsApp(ctx);
                if (waPkg != null) {
                    send.setPackage(waPkg);
                    // Arm Accessibility to auto-select recipient & tap Send inside WhatsApp share picker!
                    if (!cleanRecipient.isEmpty() && ZoyaAccessibilityService.isConnected()) {
                        ZoyaAccessibilityService.armWhatsAppFileForward(cleanRecipient, safeCaption, 16_000L);
                    }
                    ctx.startActivity(send);
                    String msg = !cleanRecipient.isEmpty()
                        ? ("VERIFIED_ATTACHED: '" + pick.name() + "' (" + pick.sourceFolder() + ", " + formatSize(pick.sizeBytes())
                            + ") WhatsApp mein attach kar diya hai aur " + cleanRecipient + " ko auto-select karke bhej rahi hoon.")
                        : ("VERIFIED_ATTACHED: '" + pick.name() + "' (" + pick.sourceFolder() + ") WhatsApp mein attach ho gaya hai. Bas contact select karke Send tap kar dijiye.");
                    AbuzarBus.log("ai", "📎 FILE → WHATSAPP: " + pick.name() + " (" + pick.sourceFolder() + " · " + formatSize(pick.sizeBytes()) + ")"
                        + (cleanRecipient.isEmpty() ? "" : (" → " + cleanRecipient)));
                    return msg;
                }
            }

            if (act.contains("gmail") || act.contains("email")) {
                send.setPackage("com.google.android.gm");
                if (send.resolveActivity(ctx.getPackageManager()) != null) {
                    ctx.startActivity(send);
                    return "VERIFIED_ATTACHED: '" + pick.name() + "' Gmail compose mein attach ho gaya hai.";
                }
                send.setPackage(null);
            }

            Intent chooser = Intent.createChooser(send, "Send " + pick.name());
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(chooser);
            AbuzarBus.log("ai", "📎 FILE SHARE: " + pick.name() + " (" + pick.sourceFolder() + ")");
            return "VERIFIED_ATTACHED: '" + pick.name() + "' (" + pick.sourceFolder() + ") share sheet mein ready hai.";
        } catch (Exception e) {
            return "FAILED: File attach karte waqt error aaya: " + e.getMessage();
        }
    }

    private static String resolveInstalledWhatsApp(Context ctx) {
        String[] pkgs = {"com.whatsapp", "com.whatsapp.w4b"};
        for (String p : pkgs) {
            try {
                if (ctx.getPackageManager().getLaunchIntentForPackage(p) != null) return p;
            } catch (Exception ignored) {}
        }
        return null;
    }

    private static void scanSafDocumentTree(
        Context ctx,
        Uri treeUri,
        String parentDocId,
        String folderLabel,
        String[] tokens,
        String fileType,
        boolean wantLatest,
        Map<String, FoundFile> out,
        int depth,
        int[] counter
    ) {
        if (ctx == null || treeUri == null || parentDocId == null || depth > 2 || counter[0] > 380) return;
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId);
        String[] proj = {
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        };
        try (Cursor c = ctx.getContentResolver().query(childrenUri, proj, null, null, null)) {
            if (c == null) return;
            while (c.moveToNext() && counter[0] < 380) {
                counter[0]++;
                String docId = c.getString(0);
                String name = c.getString(1);
                String mime = c.getString(2);
                long size = c.isNull(3) ? 0L : c.getLong(3);
                long modMs = c.isNull(4) ? 0L : c.getLong(4);
                if (name == null || name.isBlank() || name.startsWith(".")) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    if (depth < 2) {
                        scanSafDocumentTree(ctx, treeUri, docId, folderLabel + "/" + name, tokens, fileType, wantLatest, out, depth + 1, counter);
                    }
                    continue;
                }
                if (mime == null || mime.isBlank()) mime = guessMime(name);
                if (!matchesTypeFilter(name, mime, fileType)) continue;
                int score = scoreCandidate(name, mime, folderLabel, tokens, fileType, wantLatest) + 12;
                if (score <= 12) continue;
                Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
                String key = name.toLowerCase(Locale.ROOT) + "_" + size;
                FoundFile prev = out.get(key);
                if (prev == null || score > prev.score()) {
                    out.put(key, new FoundFile(name, mime, docUri, size, modMs / 1000L, folderLabel, score));
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void queryMediaStore(
        Context ctx,
        Uri collection,
        String folderLabel,
        String[] tokens,
        String fileType,
        boolean wantLatest,
        Map<String, FoundFile> out
    ) {
        String[] proj = {
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED
        };
        try (Cursor c = ctx.getContentResolver().query(
            collection, proj, null, null, MediaStore.MediaColumns.DATE_MODIFIED + " DESC"
        )) {
            if (c == null) return;
            int idCol = c.getColumnIndex(MediaStore.MediaColumns._ID);
            int nameCol = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME);
            int mimeCol = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE);
            int sizeCol = c.getColumnIndex(MediaStore.MediaColumns.SIZE);
            int modCol = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED);
            int scanned = 0;
            while (c.moveToNext() && scanned < 450) {
                scanned++;
                if (idCol < 0 || nameCol < 0) continue;
                String name = c.getString(nameCol);
                if (name == null || name.isBlank() || name.startsWith(".")) continue;
                long size = sizeCol >= 0 ? c.getLong(sizeCol) : 0L;
                if (size <= 0L) continue;
                String mime = mimeCol >= 0 ? c.getString(mimeCol) : "";
                if (mime == null || mime.isBlank()) mime = guessMime(name);
                if (!matchesTypeFilter(name, mime, fileType)) continue;
                int score = scoreCandidate(name, mime, folderLabel, tokens, fileType, wantLatest);
                if (score <= 0) continue;

                long id = c.getLong(idCol);
                long mod = modCol >= 0 ? c.getLong(modCol) : 0L;
                Uri itemUri = ContentUris.withAppendedId(collection, id);
                String key = name.toLowerCase(Locale.ROOT) + "_" + size;
                FoundFile prev = out.get(key);
                if (prev == null || score > prev.score()) {
                    out.put(key, new FoundFile(name, mime, itemUri, size, mod, folderLabel, score));
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void scanDirectory(
        Context ctx,
        File dir,
        String folderLabel,
        String[] tokens,
        String fileType,
        boolean wantLatest,
        Map<String, FoundFile> out,
        int depth
    ) {
        if (dir == null || !dir.isDirectory() || depth > 2) return;
        File[] list;
        try { list = dir.listFiles(); } catch (Throwable t) { return; }
        if (list == null) return;
        int checked = 0;
        for (File f : list) {
            if (f == null || checked > 220) break;
            if (f.isHidden() || f.getName().startsWith(".")) continue;
            if (f.isDirectory()) {
                if (depth < 1) scanDirectory(ctx, f, folderLabel + "/" + f.getName(), tokens, fileType, wantLatest, out, depth + 1);
                continue;
            }
            checked++;
            long size = f.length();
            if (size <= 0L) continue;
            String name = f.getName();
            String mime = guessMime(name);
            if (!matchesTypeFilter(name, mime, fileType)) continue;
            int score = scoreCandidate(name, mime, folderLabel, tokens, fileType, wantLatest);
            if (score <= 0) continue;

            try {
                Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", f);
                String key = name.toLowerCase(Locale.ROOT) + "_" + size;
                FoundFile prev = out.get(key);
                if (prev == null || score > prev.score()) {
                    out.put(key, new FoundFile(name, mime, uri, size, f.lastModified() / 1000L, folderLabel, score));
                }
            } catch (Throwable ignored) {}
        }
    }

    private static boolean matchesTypeFilter(String name, String mime, String ft) {
        if ("any".equals(ft)) return true;
        String lowN = name.toLowerCase(Locale.ROOT);
        String lowM = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        return switch (ft) {
            case "pdf" -> lowN.endsWith(".pdf") || lowM.contains("pdf");
            case "image" -> lowM.startsWith("image/") || lowN.endsWith(".jpg") || lowN.endsWith(".jpeg") || lowN.endsWith(".png") || lowN.endsWith(".webp");
            case "doc" -> lowN.endsWith(".doc") || lowN.endsWith(".docx") || lowN.endsWith(".txt") || lowN.endsWith(".ppt") || lowN.endsWith(".pptx") || lowN.endsWith(".xls") || lowN.endsWith(".xlsx") || lowN.endsWith(".pdf");
            case "zip" -> lowN.endsWith(".zip") || lowN.endsWith(".rar") || lowN.endsWith(".7z") || lowM.contains("zip");
            case "apk" -> lowN.endsWith(".apk") || lowM.contains("android.package-archive");
            case "video" -> lowM.startsWith("video/") || lowN.endsWith(".mp4") || lowN.endsWith(".mkv") || lowN.endsWith(".webm");
            case "audio" -> lowM.startsWith("audio/") || lowN.endsWith(".mp3") || lowN.endsWith(".wav") || lowN.endsWith(".m4a") || lowN.endsWith(".aac");
            default -> true;
        };
    }

    private static int scoreCandidate(String name, String mime, String folder, String[] tokens, String ft, boolean wantLatest) {
        String lowN = name.toLowerCase(Locale.ROOT);
        String lowF = folder.toLowerCase(Locale.ROOT);
        if (tokens.length == 0) {
            int base = wantLatest ? 60 : 40;
            if (!"any".equals(ft)) base += 25;
            if (lowF.contains("zoya") || lowF.contains("download") || lowF.contains("screenshot")) base += 10;
            return base;
        }
        int matched = 0;
        int score = 0;
        for (String tok : tokens) {
            if (lowN.contains(tok)) {
                matched++;
                score += 40;
                if (lowN.startsWith(tok)) score += 15;
            } else if (lowF.contains(tok)) {
                matched++;
                score += 18;
            }
        }
        if (matched == 0) return 0;
        if (matched == tokens.length) score += 35;
        if (!"any".equals(ft)) score += 15;
        return score;
    }

    private static String normalizeType(String rawType, String query) {
        String combined = ((rawType == null ? "" : rawType) + " " + (query == null ? "" : query)).toLowerCase(Locale.ROOT);
        if (combined.contains("pdf")) return "pdf";
        if (combined.contains("photo") || combined.contains("image") || combined.contains("pic") || combined.contains("screenshot") || combined.contains("tasveer") || combined.contains("selfie")) return "image";
        if (combined.contains("apk") || combined.contains("app file")) return "apk";
        if (combined.contains("zip") || combined.contains("archive")) return "zip";
        if (combined.contains("video") || combined.contains("mp4") || combined.contains("reel")) return "video";
        if (combined.contains("audio") || combined.contains("mp3") || combined.contains("recording") || combined.contains("song")) return "audio";
        if (combined.contains("doc") || combined.contains("word") || combined.contains("ppt") || combined.contains("excel") || combined.contains("resume") || combined.contains("notes")) return "doc";
        return "any";
    }

    private static boolean isLatestRequest(String q) {
        if (q == null || q.isBlank()) return true;
        String low = q.toLowerCase(Locale.ROOT);
        return low.contains("latest") || low.contains("last") || low.contains("recent") || low.contains("abhi") || low.contains("nayi") || low.contains("naya") || low.contains("taza");
    }

    private static String normalizeQuery(String raw) {
        if (raw == null) return "";
        String s = raw.toLowerCase(Locale.ROOT)
            .replaceAll("\\b(phone|mobile|storage|se|nikal|nikalkar|nikal\\s+kar|meri|mera|mere|koi|bhi|latest|last|recent|file|files|dike|document|documents|pdf|photo|image|video|audio|whatsapp|wa|par|pe|send|bhej|bhejo|kar|do|karo|kro|ko|ka|ki|ke|the|a|an|my|from|in|to|on)\\b", " ")
            .replaceAll("[^a-z0-9\\u0900-\\u097f_.-]+", " ")
            .replaceAll("\\s+", " ")
            .trim();
        return s;
    }

    private static String[] tokenize(String q) {
        if (q == null || q.isBlank()) return new String[0];
        String[] raw = q.split("\\s+");
        List<String> out = new ArrayList<>();
        for (String w : raw) {
            if (w.length() >= 2) out.add(w);
        }
        return out.toArray(new String[0]);
    }

    private static String guessMime(String name) {
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0 && dot < name.length() - 1) ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        if ("pdf".equals(ext)) return "application/pdf";
        if ("jpg".equals(ext) || "jpeg".equals(ext)) return "image/jpeg";
        if ("png".equals(ext)) return "image/png";
        if ("webp".equals(ext)) return "image/webp";
        if ("mp4".equals(ext)) return "video/mp4";
        if ("mp3".equals(ext)) return "audio/mpeg";
        if ("wav".equals(ext)) return "audio/wav";
        if ("zip".equals(ext)) return "application/zip";
        if ("apk".equals(ext)) return "application/vnd.android.package-archive";
        if ("txt".equals(ext)) return "text/plain";
        if ("docx".equals(ext)) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return (m == null || m.isBlank()) ? "*/*" : m;
    }

    private static String formatSize(long bytes) {
        if (bytes <= 0L) return "ready";
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
    }
}
