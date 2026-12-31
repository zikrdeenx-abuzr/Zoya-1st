package com.neuropilot.assistant;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.BatteryManager;
import android.os.SystemClock;
import android.provider.CalendarContract;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

final class ZoyaProactiveRadar {
    private final Context ctx;
    private final AbuzarVault vault;
    private boolean lowBatteryWarned = false;
    private boolean fullBatteryWarned = false;
    private long lastThermalWarnMs = 0L;
    private long lastAccKillWarnMs = 0L;
    private final Set<String> alertedEvents = new HashSet<>();

    ZoyaProactiveRadar(Context ctx, AbuzarVault vault) {
        this.ctx = ctx.getApplicationContext();
        this.vault = vault;
    }

    String pollAlert() {
        if (!AbuzarBus.serviceRunning || !vault.autoStart() || !vault.proactiveRadarEnabled()) {
            return null;
        }
        String accAlert = checkAccessibilityWatchdog();
        if (accAlert != null) return accAlert;
        String battAlert = checkBatteryAndThermal();
        if (battAlert != null) return battAlert;
        String meetAlert = checkImminentMeeting();
        if (meetAlert != null) return meetAlert;
        String namazAlert = checkPrayerTimeAlert();
        if (namazAlert != null) return namazAlert;
        return checkScheduledDailyResearch();
    }

    private String checkAccessibilityWatchdog() {
        if (!vault.wasAccessibilityEverEnabled() || ZoyaAccessibilityService.isConnected()) {
            return null;
        }
        long now = SystemClock.elapsedRealtime();
        if (now - lastAccKillWarnMs < 30 * 60_000L) return null;
        lastAccKillWarnMs = now;
        return "ACCESSIBILITY_KILLED_ALERT::Phone OS ne battery optimization ke liye Zoya Android Control (Accessibility) band kar diya hai. Automation aur Website Control ke liye notification par tap karke dubara ON karein.";
    }

    private String checkBatteryAndThermal() {
        try {
            Intent st = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (st == null) return null;
            int level = st.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = st.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int status = st.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            float tempC = st.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
            if (level < 0 || scale <= 0) return null;

            int pct = Math.round((level * 100f) / scale);
            boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;

            if (tempC >= 42.5f) {
                long now = SystemClock.elapsedRealtime();
                if (now - lastThermalWarnMs > 45 * 60_000L) {
                    lastThermalWarnMs = now;
                    return vault.activeSpeakerName() + ", thermal warning: phone ka temperature "
                        + String.format(Locale.US, "%.1f°C", tempC) + " ho gaya hai. Thoda break dein ya heavy apps band kar dein.";
                }
            }

            if (!charging && pct <= 15) {
                if (!lowBatteryWarned) {
                    lowBatteryWarned = true;
                    return vault.activeSpeakerName() + ", battery sirf " + pct + "% bachi hai. Kripya charger connect kar lijiye.";
                }
            } else if (pct >= 22) {
                lowBatteryWarned = false;
            }

            if (charging && pct >= 100) {
                if (!fullBatteryWarned) {
                    fullBatteryWarned = true;
                    return vault.activeSpeakerName() + ", battery 100% full charge ho chuki hai. Charger hata sakte hain.";
                }
            } else if (pct < 96) {
                fullBatteryWarned = false;
            }
        } catch (Exception ignored) {}
        return null;
    }

    private String checkImminentMeeting() {
        if (ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            return null;
        }
        long now = System.currentTimeMillis();
        long minStart = now + 60_000L;
        long maxStart = now + 16 * 60_000L;
        String[] proj = new String[]{
            CalendarContract.Events._ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DTSTART
        };
        String sel = CalendarContract.Events.DTSTART + " >= ? AND " + CalendarContract.Events.DTSTART + " <= ?";
        String[] args = new String[]{String.valueOf(minStart), String.valueOf(maxStart)};
        try (Cursor c = ctx.getContentResolver().query(CalendarContract.Events.CONTENT_URI, proj, sel, args, CalendarContract.Events.DTSTART + " ASC")) {
            if (c != null) {
                while (c.moveToNext()) {
                    String id = c.getString(0);
                    String title = c.getString(1);
                    long startMs = c.getLong(2);
                    String key = id + "_" + startMs;
                    if (title == null || title.isBlank() || alertedEvents.contains(key)) continue;
                    alertedEvents.add(key);
                    if (alertedEvents.size() > 40) alertedEvents.clear();
                    long minsLeft = Math.max(1L, Math.round((startMs - now) / 60_000.0));
                    String timeStr = new SimpleDateFormat("h:mm a", Locale.US).format(new Date(startMs));
                    return vault.activeSpeakerName() + ", meeting reminder: '" + title + "' " + minsLeft + " minute mein (" + timeStr + ") shuru hone wali hai.";
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private String checkScheduledDailyResearch() {
        String topic = vault.dailyResearchTopic();
        if (topic == null || topic.isBlank()) return null;
        java.util.Calendar cal = java.util.Calendar.getInstance();
        int curHour = cal.get(java.util.Calendar.HOUR_OF_DAY);
        int targetHour = vault.dailyResearchHour();
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        if (curHour >= targetHour && !today.equals(vault.dailyResearchLastRunDate())) {
            vault.setDailyResearchLastRunDate(today);
            return "DAILY_RESEARCH_TRIGGER::" + topic;
        }
        return null;
    }

    private String checkPrayerTimeAlert() {
        try {
            ZoyaDeenIbadahEngine.PrayerSchedule ps = ZoyaDeenIbadahEngine.computeToday(vault.savedLat(), vault.savedLon(), vault.hanafiAsr());
            if (ps.minutesUntilNext() <= 3 && ps.minutesUntilNext() >= 0) {
                String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
                String key = today + "_" + ps.nextName();
                if (!key.equals(vault.lastNamazAlertKey())) {
                    vault.setLastNamazAlertKey(key);
                    return vault.activeSpeakerName() + ", " + ps.nextName() + " ki namaz ka waqt (" + ps.nextTime() + ") shuru hone wala hai.";
                }
            }
        } catch (Exception ignored) {}
        return null;
    }
}
