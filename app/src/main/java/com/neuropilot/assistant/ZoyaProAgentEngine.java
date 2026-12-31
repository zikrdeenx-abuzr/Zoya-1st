package com.neuropilot.assistant;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

final class ZoyaProAgentEngine {
    private ZoyaProAgentEngine() {}

    static String fetchYouTubeChannelStats(Context ctx, AbuzarVault vault, String overrideHandle) {
        String key = vault.youtubeApiKey();
        if (key.isBlank()) {
            return "YouTube Data API v3 Key abhi Settings mein save nahi hai. Google Cloud Console se YouTube Data API v3 enable karke API Key Settings mein daal dijiye.";
        }
        if (!AbuzarNet.isOnline(ctx)) {
            return "Internet OFF hai, YouTube channel analytics check nahi ho paaye.";
        }
        String target = (overrideHandle != null && !overrideHandle.isBlank())
            ? overrideHandle.trim()
            : vault.youtubeChannelHandle();
        if (target.isBlank()) {
            return "Settings mein apna YouTube Channel Handle (jaise @YourChannel) ya Channel ID save karein, ya bol kar channel ka naam batayein.";
        }

        try {
            String queryUrl;
            String enc = URLEncoder.encode(target, StandardCharsets.UTF_8.name());
            if (target.startsWith("UC") && target.length() >= 20) {
                queryUrl = "https://www.googleapis.com/youtube/v3/channels?part=snippet,statistics,contentDetails&id=" + enc + "&key=" + URLEncoder.encode(key, StandardCharsets.UTF_8.name());
            } else {
                String handle = target.startsWith("@") ? target : ("@" + target.replaceAll("\\s+", ""));
                queryUrl = "https://www.googleapis.com/youtube/v3/channels?part=snippet,statistics,contentDetails&forHandle=" + URLEncoder.encode(handle, StandardCharsets.UTF_8.name()) + "&key=" + URLEncoder.encode(key, StandardCharsets.UTF_8.name());
            }

            Request req = new Request.Builder().url(queryUrl).get().build();
            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) {
                    return "YouTube API error (HTTP " + resp.code() + "). Check karein ki Google Cloud mein YouTube Data API v3 enabled hai aur API key sahi hai.";
                }
                JSONObject j = new JSONObject(resp.body().string());
                JSONArray items = j.optJSONArray("items");
                if (items == null || items.length() == 0) {
                    return "YouTube channel '" + target + "' nahi mila. Sahi @handle ya UC channel ID check karein.";
                }
                JSONObject ch = items.optJSONObject(0);
                JSONObject sn = ch.optJSONObject("snippet");
                JSONObject st = ch.optJSONObject("statistics");
                JSONObject cd = ch.optJSONObject("contentDetails");
                String title = sn == null ? target : sn.optString("title", target);
                String subs = st == null ? "0" : st.optString("subscriberCount", "0");
                String views = st == null ? "0" : st.optString("viewCount", "0");
                String vids = st == null ? "0" : st.optString("videoCount", "0");

                StringBuilder sb = new StringBuilder();
                sb.append("YouTube Channel: ").append(title)
                    .append(" | Subscribers: ").append(subs)
                    .append(" | Total Views: ").append(views)
                    .append(" | Videos: ").append(vids);

                String uploadsId = "";
                if (cd != null) {
                    JSONObject rel = cd.optJSONObject("relatedPlaylists");
                    if (rel != null) uploadsId = rel.optString("uploads", "");
                }
                if (!uploadsId.isEmpty()) {
                    String plUrl = "https://www.googleapis.com/youtube/v3/playlistItems?part=snippet&maxResults=3&playlistId="
                        + URLEncoder.encode(uploadsId, StandardCharsets.UTF_8.name())
                        + "&key=" + URLEncoder.encode(key, StandardCharsets.UTF_8.name());
                    try (Response pResp = AbuzarNet.client().newCall(new Request.Builder().url(plUrl).get().build()).execute()) {
                        if (pResp.isSuccessful() && pResp.body() != null) {
                            JSONObject pj = new JSONObject(pResp.body().string());
                            JSONArray pItems = pj.optJSONArray("items");
                            if (pItems != null && pItems.length() > 0) {
                                sb.append(". Latest Videos: ");
                                for (int i = 0; i < pItems.length(); i++) {
                                    JSONObject ps = pItems.optJSONObject(i).optJSONObject("snippet");
                                    if (ps != null) {
                                        if (i > 0) sb.append(" ; ");
                                        sb.append(i + 1).append(") ").append(ps.optString("title", ""));
                                    }
                                }
                            }
                        }
                    } catch (Exception ignored) {}
                }
                AbuzarBus.log("sys", "📺 " + sb);
                return sb.toString();
            }
        } catch (Exception e) {
            return "YouTube analytics fetch error: " + e.getMessage();
        }
    }

    static String listUpcomingMeetings(Context ctx, int daysAhead) {
        if (ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            return "Calendar permission abhi OFF hai. Settings mein 'Allow Calendar Permission' ON karein taaki main aapki Google Calendar meetings padh aur schedule kar sakoon.";
        }
        int days = Math.max(1, Math.min(30, daysAhead));
        long now = System.currentTimeMillis();
        long end = now + (days * 86_400_000L);
        String[] proj = new String[]{
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.EVENT_LOCATION
        };
        String sel = CalendarContract.Events.DTSTART + " >= ? AND " + CalendarContract.Events.DTSTART + " <= ?";
        String[] selArgs = new String[]{String.valueOf(now - 1_800_000L), String.valueOf(end)};
        StringBuilder sb = new StringBuilder();
        SimpleDateFormat fmt = new SimpleDateFormat("EEE dd MMM, h:mm a", Locale.US);
        int count = 0;
        try (Cursor c = ctx.getContentResolver().query(CalendarContract.Events.CONTENT_URI, proj, sel, selArgs, CalendarContract.Events.DTSTART + " ASC")) {
            if (c != null) {
                while (c.moveToNext() && count < 8) {
                    String title = c.getString(0);
                    long startMs = c.getLong(1);
                    String loc = c.getString(2);
                    if (title == null || title.isBlank()) continue;
                    if (count > 0) sb.append(" | ");
                    sb.append(count + 1).append(") ").append(title).append(" (").append(fmt.format(new Date(startMs))).append(")");
                    if (loc != null && !loc.isBlank()) sb.append(" @ ").append(loc);
                    count++;
                }
            }
        } catch (Exception e) {
            return "Calendar read error: " + e.getMessage();
        }
        if (count == 0) {
            return "Agle " + days + " dino mein Google Calendar mein koi scheduled meeting nahi hai.";
        }
        String out = "Upcoming Meetings (" + count + "): " + sb;
        AbuzarBus.log("sys", "📅 " + out);
        return out;
    }

    static String createCalendarMeeting(Context ctx, String title, int hour24, int minute, int daysFromToday, int durationMin) {
        String cleanTitle = (title == null || title.isBlank()) ? "Zoya Meeting" : title.trim();
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, Math.max(0, Math.min(365, daysFromToday)));
        cal.set(Calendar.HOUR_OF_DAY, Math.max(0, Math.min(23, hour24)));
        cal.set(Calendar.MINUTE, Math.max(0, Math.min(59, minute)));
        cal.set(Calendar.SECOND, 0);
        long startMs = cal.getTimeInMillis();
        long endMs = startMs + Math.max(15, Math.min(480, durationMin)) * 60_000L;
        SimpleDateFormat fmt = new SimpleDateFormat("EEE dd MMM, h:mm a", Locale.US);

        if (ctx.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
            && ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) {
            long calId = findPrimaryCalendarId(ctx.getContentResolver());
            if (calId > 0L) {
                try {
                    ContentValues cv = new ContentValues();
                    cv.put(CalendarContract.Events.CALENDAR_ID, calId);
                    cv.put(CalendarContract.Events.TITLE, cleanTitle);
                    cv.put(CalendarContract.Events.DTSTART, startMs);
                    cv.put(CalendarContract.Events.DTEND, endMs);
                    cv.put(CalendarContract.Events.EVENT_TIMEZONE, cal.getTimeZone().getID());
                    Uri uri = ctx.getContentResolver().insert(CalendarContract.Events.CONTENT_URI, cv);
                    if (uri != null) {
                        String ok = "Meeting '" + cleanTitle + "' Google Calendar mein " + fmt.format(new Date(startMs)) + " par save kar di hai.";
                        AbuzarBus.log("sys", "📅 " + ok);
                        return ok;
                    }
                } catch (Exception ignored) {}
            }
        }

        try {
            Intent ins = new Intent(Intent.ACTION_INSERT)
                .setData(CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, cleanTitle)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(ins);
            return "Calendar event screen '" + cleanTitle + "' (" + fmt.format(new Date(startMs)) + ") ke saath khol di hai — bas Save par tap kar dijiye.";
        } catch (Exception e) {
            return "Calendar event create nahi ho paaya: " + e.getMessage();
        }
    }

    private static long findPrimaryCalendarId(ContentResolver cr) {
        String[] proj = new String[]{CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY};
        try (Cursor c = cr.query(CalendarContract.Calendars.CONTENT_URI, proj, CalendarContract.Calendars.VISIBLE + " = 1", null, null)) {
            long firstId = -1L;
            if (c != null) {
                while (c.moveToNext()) {
                    long id = c.getLong(0);
                    if (firstId < 0L) firstId = id;
                    if (c.getInt(1) == 1) return id;
                }
            }
            return firstId;
        } catch (Exception e) {
            return -1L;
        }
    }

    static String openMovieBookingOrWeb(Context ctx, AbuzarVault vault, String movieName, String cityOverride) {
        return openMovieBookingOrWeb(ctx, vault, movieName, cityOverride, "", "", null);
    }

    static String openMovieBookingOrWeb(
        Context ctx,
        AbuzarVault vault,
        String movieName,
        String cityOverride,
        String dateHint,
        String timeHint,
        ZoyaAutonomousWebAgent webAgent
    ) {
        String movie = (movieName == null || movieName.isBlank()) ? "latest movies" : movieName.trim();
        String city = (cityOverride != null && !cityOverride.isBlank()) ? cityOverride.trim() : "";
        if (city.isEmpty()) {
            String cachedLoc = vault.lastLocationCache();
            if (!cachedLoc.isEmpty()) {
                String[] parts = cachedLoc.split(",");
                city = parts.length >= 2 ? parts[1].trim() : parts[0].trim();
            }
        }
        String citySlug = city.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (citySlug.contains("new-delhi") || citySlug.equals("delhi")) citySlug = "national-capital-region-ncr";

        String directUrl = citySlug.isEmpty()
            ? "https://in.bookmyshow.com/"
            : ("https://in.bookmyshow.com/explore/movies-" + citySlug);

        if (webAgent != null && ZoyaAccessibilityService.isConnected()) {
            String goal = "Book movie tickets for '" + movie + "'"
                + (city.isEmpty() ? "" : (" in " + city))
                + (dateHint == null || dateHint.isBlank() ? "" : (" for date/day: " + dateHint.trim()))
                + (timeHint == null || timeHint.isBlank() ? "" : (" around time: " + timeHint.trim()))
                + ". Open the movie page, click Book tickets, select the exact day/date, and stop at seat selection or checkout for Boss confirmation.";
            return webAgent.startTaskAsync(goal, directUrl, "movie");
        }

        try {
            Intent bms = ctx.getPackageManager().getLaunchIntentForPackage("com.bt.bms");
            if (bms != null) {
                bms.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(bms);
                return "BookMyShow app khol diya hai ('" + movie + "'). Auto-navigation ke liye Accessibility ON rakhein.";
            }
            Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse(directUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(web);
            String msg = "Direct BookMyShow (" + directUrl + ") khol diya hai '" + movie + "' ke liye. Auto-click aur day selection ke liye Settings -> Accessibility mein NeuroPilot Zoya ON rakhein.";
            AbuzarBus.log("sys", "🎬 " + msg);
            return msg;
        } catch (Exception e) {
            return "Browser open nahi ho paaya: " + e.getMessage();
        }
    }
}
