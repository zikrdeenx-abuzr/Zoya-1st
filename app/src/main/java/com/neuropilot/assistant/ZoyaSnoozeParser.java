package com.neuropilot.assistant;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v16.9 Natural Reminder Snooze Parser (ported from EricTechPro/jarvis snooze.mjs).
 * Parses "snooze 10 minutes", "15 min baad yaad dilana", "tonight", "aaj raat", "kal subah".
 */
final class ZoyaSnoozeParser {
    private static final Pattern SNOOZE_TRIGGER_P = Pattern.compile(
        "(?:snooze|remind\\s+me\\s+again|baad\\s+mein\\s+yaad|baad\\s+yaad\\s+dilana|thodi\\s+der\\s+baad)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern NUM_UNIT_P = Pattern.compile(
        "(\\d+)\\s*(seconds?|secs?|sec|minutes?|mins?|min|hours?|hrs?|hr|ghante|ghanta)",
        Pattern.CASE_INSENSITIVE
    );

    private ZoyaSnoozeParser() {}

    static boolean isSnoozeCommand(String text) {
        return text != null && SNOOZE_TRIGGER_P.matcher(text).find();
    }

    /** Returns delay in seconds (clamped 15s..48h), or -1 if unparseable. */
    static int parseSnoozeDelaySeconds(String text) {
        if (text == null || text.isBlank()) return -1;
        String low = text.trim().toLowerCase(Locale.ROOT);
        Matcher m = NUM_UNIT_P.matcher(low);
        if (m.find()) {
            int n = ZoyaSafeUtil.parseIntClamped(m.group(1), 10, 1, 1440);
            String unit = m.group(2) == null ? "m" : m.group(2).toLowerCase(Locale.ROOT);
            int secs;
            if (unit.startsWith("h") || unit.startsWith("g")) secs = n * 3600;
            else if (unit.startsWith("s")) secs = n;
            else secs = n * 60;
            return Math.max(15, Math.min(172800, secs));
        }
        long now = System.currentTimeMillis();
        Calendar cal = Calendar.getInstance();
        if (low.contains("tomorrow") || low.contains("kal")) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
            cal.set(Calendar.HOUR_OF_DAY, 9);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            return (int) Math.max(60L, Math.min(172800L, (cal.getTimeInMillis() - now) / 1000L));
        }
        if (low.contains("tonight") || low.contains("aaj raat")) {
            cal.set(Calendar.HOUR_OF_DAY, 20);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            if (cal.getTimeInMillis() <= now) cal.add(Calendar.DAY_OF_YEAR, 1);
            return (int) Math.max(60L, Math.min(172800L, (cal.getTimeInMillis() - now) / 1000L));
        }
        // Default quick snooze: 10 minutes
        return 600;
    }
}
