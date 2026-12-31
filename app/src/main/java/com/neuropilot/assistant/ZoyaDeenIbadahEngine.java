package com.neuropilot.assistant;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

final class ZoyaDeenIbadahEngine {
    record PrayerSchedule(
        String fajr,
        String sunrise,
        String dhuhr,
        String asr,
        String maghrib,
        String isha,
        String nextName,
        String nextTime,
        int minutesUntilNext
    ) {}

    private ZoyaDeenIbadahEngine() {}

    static double calculateQiblaBearing(double latDeg, double lonDeg) {
        double lat1 = Math.toRadians(latDeg);
        double lon1 = Math.toRadians(lonDeg);
        double lat2 = Math.toRadians(21.422487);
        double lon2 = Math.toRadians(39.826206);
        double dLon = lon2 - lon1;
        double y = Math.sin(dLon);
        double x = Math.cos(lat1) * Math.tan(lat2) - Math.sin(lat1) * Math.cos(dLon);
        double deg = Math.toDegrees(Math.atan2(y, x));
        return (deg + 360.0) % 360.0;
    }

    static PrayerSchedule computeToday(double lat, double lon, boolean hanafiAsr) {
        Calendar cal = Calendar.getInstance();
        int year = cal.get(Calendar.YEAR);
        int month = cal.get(Calendar.MONTH) + 1;
        int day = cal.get(Calendar.DAY_OF_MONTH);
        double tzHours = TimeZone.getDefault().getOffset(cal.getTimeInMillis()) / 3_600_000.0;

        double jd = julianDate(year, month, day) - lon / (15.0 * 24.0);
        double d = jd - 2451545.0;
        double g = fixAngle(357.529 + 0.98560028 * d);
        double q = fixAngle(280.459 + 0.98564736 * d);
        double l = fixAngle(q + 1.915 * Math.sin(Math.toRadians(g)) + 0.020 * Math.sin(Math.toRadians(2.0 * g)));
        double e = 23.439 - 0.00000036 * d;
        double ra = Math.toDegrees(Math.atan2(Math.cos(Math.toRadians(e)) * Math.sin(Math.toRadians(l)), Math.cos(Math.toRadians(l)))) / 15.0;
        double eqTime = q / 15.0 - fixHour(ra);
        double decl = Math.toDegrees(Math.asin(Math.sin(Math.toRadians(e)) * Math.sin(Math.toRadians(l))));

        double dhuhr = fixHour(12.0 + tzHours - lon / 15.0 - eqTime);
        double sunrise = dhuhr - hourAngle(0.833, lat, decl);
        double maghrib = dhuhr + hourAngle(0.833, lat, decl);
        double fajr = dhuhr - hourAngle(18.0, lat, decl);
        double isha = dhuhr + hourAngle(18.0, lat, decl);

        double asrFactor = hanafiAsr ? 2.0 : 1.0;
        double asrAngle = -Math.toDegrees(Math.atan(1.0 / (asrFactor + Math.tan(Math.toRadians(Math.abs(lat - decl))))));
        double asr = dhuhr + hourAngle(asrAngle, lat, decl);

        int nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        String[] names = {"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"};
        double[] hrs = {fajr, dhuhr, asr, maghrib, isha};
        String nextN = "Fajr";
        String nextT = formatTime(fajr);
        int minLeft = 0;
        boolean found = false;
        for (int i = 0; i < names.length; i++) {
            int pm = toMinutes(hrs[i]);
            if (pm > nowMin) {
                nextN = names[i];
                nextT = formatTime(hrs[i]);
                minLeft = pm - nowMin;
                found = true;
                break;
            }
        }
        if (!found) {
            minLeft = (24 * 60 - nowMin) + toMinutes(fajr);
        }

        return new PrayerSchedule(
            formatTime(fajr),
            formatTime(sunrise),
            formatTime(dhuhr),
            formatTime(asr),
            formatTime(maghrib),
            formatTime(isha),
            nextN,
            nextT,
            minLeft
        );
    }

    static String formatFullSchedule(double lat, double lon, boolean hanafiAsr) {
        PrayerSchedule ps = computeToday(lat, lon, hanafiAsr);
        double qibla = calculateQiblaBearing(lat, lon);
        return "🕌 Aaj ke Namaz Timings (" + (hanafiAsr ? "Hanafi" : "Standard") + "):\n"
            + "• Fajr: " + ps.fajr() + "\n"
            + "• Sunrise: " + ps.sunrise() + "\n"
            + "• Dhuhr: " + ps.dhuhr() + "\n"
            + "• Asr: " + ps.asr() + "\n"
            + "• Maghrib: " + ps.maghrib() + "\n"
            + "• Isha: " + ps.isha() + "\n"
            + "⏰ Next Namaz: " + ps.nextName() + " at " + ps.nextTime() + " (" + ps.minutesUntilNext() + " min left)\n"
            + "🧭 Qibla Direction: " + String.format(Locale.US, "%.1f°", qibla) + " from North";
    }

    static String masnoonAzkaar(String period) {
        String p = period == null ? "" : period.trim().toLowerCase(Locale.ROOT);
        int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        boolean morning = p.contains("morning") || p.contains("subah") || p.contains("fajr") || (p.isEmpty() && hr >= 4 && hr < 15);
        if (morning) {
            return "🌅 Subah ke Masnoon Azkaar (Verified):\n"
                + "1) Ayat al-Kursi [Surah Al-Baqarah 2:255] — 1x (Hifazat ke liye).\n"
                + "2) Surah Al-Ikhlas, Al-Falaq, An-Nas — 3x each [Sunan Abi Dawud #5082, Sahih].\n"
                + "3) Hasbunallahu wa ni'mal wakeel [Surah Aal-e-Imran 3:173] — har pareshani mein Allah par bharosa.\n"
                + "4) Allahumma bika asbahna wa bika amsayna wa bika nahya wa bika namutu wa ilaykan-nushur [Tirmidhi #3391, Sahih].\n"
                + "5) SubhanAllahi wa bihamdihi (100x) [Sahih Muslim #2692].";
        }
        return "🌙 Shaam / Raat ke Masnoon Azkaar (Verified):\n"
            + "1) Ayat al-Kursi [Surah Al-Baqarah 2:255] — sone se pehle 1x [Sahih al-Bukhari #2311].\n"
            + "2) Surah Al-Ikhlas, Al-Falaq, An-Nas — 3x each [Sunan Abi Dawud #5082, Sahih].\n"
            + "3) Bismillahillazi la yadurru ma'asmihi shai'un fil-ardi wa la fis-sama'i wa huwas-Sami'ul-Alim — 3x [Tirmidhi #3388, Sahih].\n"
            + "4) Dua of Hazrat Yunus (A.S.): La ilaha illa Anta Subhanaka inni kuntu minaz-zalimin [Surah Al-Anbiya 21:87].\n"
            + "5) Astaghfirullahal-Azim & Durood Sharif — dil ke sukoon aur barkat ke liye.";
    }

    private static double julianDate(int y, int m, int d) {
        if (m <= 2) { y -= 1; m += 12; }
        int a = y / 100;
        int b = 2 - a + a / 4;
        return Math.floor(365.25 * (y + 4716)) + Math.floor(30.6001 * (m + 1)) + d + b - 1524.5;
    }

    private static double hourAngle(double angleDeg, double latDeg, double declDeg) {
        double num = -Math.sin(Math.toRadians(angleDeg)) - Math.sin(Math.toRadians(latDeg)) * Math.sin(Math.toRadians(declDeg));
        double den = Math.cos(Math.toRadians(latDeg)) * Math.cos(Math.toRadians(declDeg));
        double cosH = Math.max(-1.0, Math.min(1.0, num / Math.max(1e-6, den)));
        return Math.toDegrees(Math.acos(cosH)) / 15.0;
    }

    private static double fixAngle(double a) {
        double r = a % 360.0;
        return r < 0 ? r + 360.0 : r;
    }

    private static double fixHour(double h) {
        double r = h % 24.0;
        return r < 0 ? r + 24.0 : r;
    }

    private static int toMinutes(double hours) {
        int m = (int) Math.round(fixHour(hours) * 60.0);
        return Math.max(0, Math.min(24 * 60 - 1, m));
    }

    private static String formatTime(double hours) {
        int totalMin = toMinutes(hours);
        int h24 = (totalMin / 60) % 24;
        int min = totalMin % 60;
        String ap = h24 >= 12 ? "PM" : "AM";
        int h12 = h24 % 12;
        if (h12 == 0) h12 = 12;
        return String.format(Locale.US, "%d:%02d %s", h12, min, ap);
    }
}
