package com.neuropilot.assistant;

import java.util.regex.Pattern;

/**
 * v16.9 Spoken Reply & Echo Cleaner (ported from EricTechPro/jarvis speech.mjs + reply.mjs).
 * Removes leaked tool echoes ("[called ...]", "Tool use:"), internal thought/emote tags,
 * code blocks, URLs, markdown tables, and "Sources:" lines before TTS speaks — keeping voice
 * 100% natural while full text/links stay visible in chat.
 */
final class ZoyaSpeechCleaner {
    private static final Pattern CODE_BLOCK_P = Pattern.compile("(?s)```.*?```");
    private static final Pattern INLINE_CODE_P = Pattern.compile("`[^`]+`");
    private static final Pattern TOOL_ECHO_P = Pattern.compile("(?im)^[ \\t]*(?:\\[called [^\\n]*\\]|Tool (?:use|result):[^\\n]*)[ \\t]*$");
    private static final Pattern BRACKET_TAG_P = Pattern.compile("\\[(?:hype|upset|remind|motivate|wave|thinking|thought|silent|pause|called\\s+[^\\]]+)\\]", Pattern.CASE_INSENSITIVE);
    private static final Pattern MD_LINK_P = Pattern.compile("\\[([^\\]]+)\\]\\([^)]+\\)");
    private static final Pattern URL_P = Pattern.compile("https?://\\S+|www\\.\\S+", Pattern.CASE_INSENSITIVE);
    private static final Pattern SOURCES_LINE_P = Pattern.compile("(?im)^\\s*sources?\\s*:.*$");
    private static final Pattern TABLE_LINE_P = Pattern.compile("(?m)^\\s*\\|.*\\|\\s*$");
    private static final Pattern FILE_PATH_P = Pattern.compile("(?:[A-Za-z]:\\\\|/(?:storage|sdcard|data|Users|home)/)\\S+");

    private ZoyaSpeechCleaner() {}

    /** Clean raw AI text for on-screen chat display (strips leaked tool echoes only). */
    static String cleanForDisplay(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String s = TOOL_ECHO_P.matcher(raw).replaceAll("");
        s = BRACKET_TAG_P.matcher(s).replaceAll("");
        return s.replaceAll("\\n{3,}", "\n\n").trim();
    }

    /** Clean text specifically for natural spoken TTS (drops URLs, code blocks, tables, markdown). */
    static String cleanForSpeech(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String s = cleanForDisplay(raw);
        s = CODE_BLOCK_P.matcher(s).replaceAll(" code screen par dikha diya hai. ");
        s = INLINE_CODE_P.matcher(s).replaceAll(" ");
        s = MD_LINK_P.matcher(s).replaceAll("$1");
        s = URL_P.matcher(s).replaceAll("");
        s = FILE_PATH_P.matcher(s).replaceAll("");
        s = SOURCES_LINE_P.matcher(s).replaceAll("");
        s = TABLE_LINE_P.matcher(s).replaceAll("");
        s = s.replaceAll("<[^>]+>", " ");
        s = s.replaceAll("[*_#>`~|]", " ");
        s = s.replaceAll("\\s+", " ").trim();
        return s;
    }
}
