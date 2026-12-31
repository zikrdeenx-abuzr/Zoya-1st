package com.neuropilot.assistant;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.VibrationEffect;
import android.os.Vibrator;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ZoyaNavSosEngine {
    private static final Pattern NAV_EN_P = Pattern.compile(
        "(?:navigate\\s+to|directions?\\s+to|route\\s+to|take\\s+me\\s+to|go\\s+to)\\s+(.+)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern NAV_HI_P = Pattern.compile(
        "^(.+?)\\s+(?:ka\\s+rasta|jaane\\s+ka\\s+rasta|tak\\s+ka\\s+rasta|le\\s+chalo|chalna\\s+hai)(?:\\s+(?:dikhao|batao|kholo))?[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern MAP_PREFIX_P = Pattern.compile(
        "^(?:google\\s+)?maps?\\s+(?:me|mein|par|pe|open\\s+karke|khol\\s+kar|for|open\\s+karo|kholo)\\s+(.+)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern MAP_SUFFIX_P = Pattern.compile(
        "^(.+?)\\s+(?:ko\\s+)?(?:google\\s+)?maps?\\s+(?:me|mein|par|pe|open|kholo|dikhao|dikha\\s+do|dikha\\s+de|batao|search\\s+karo).*$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern MAP_EN_SHOW_P = Pattern.compile(
        "^(?:show|find|locate|search|open)\\s+(.+?)\\s+(?:on|in)\\s+(?:google\\s+)?maps?[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern WHERE_HI_P = Pattern.compile(
        "^(.+?)\\s+(?:kaha|kahan|kidhar)(?:\\s+par|\\s+pe)?\\s+(?:hai|h|padta\\s+hai|milega|milegi)[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern WHERE_EN_P = Pattern.compile(
        "^(?:where\\s+is|locate|find\\s+location\\s+of|location\\s+of)\\s+(.+?)[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern LOC_HI_P = Pattern.compile(
        "^(.+?)\\s+(?:ki\\s+|ka\\s+)?location\\s*(?:dikhao|dikha\\s+do|batao|kholo|open\\s+karo)?[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern NEAR_P = Pattern.compile(
        "(?:nearest|nearby|near\\s+me|paas\\s+ka|paas\\s+ki|paas\\s+ke|paas\\s+mein|aas\\s*paas\\s+(?:ka|ki|ke|mein)?)\\s+(.+)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern SHOP_HI_P = Pattern.compile(
        "^(.+?\\b(?:shop|store|dukaan|dukan|mall|market|cafe|restaurant|hotel|hospital|clinic|medical|pharmacy|atm|bank|station|airport|petrol\\s+pump|mandir|masjid|park|gym|salon|bakery|showroom))\\s+(?:dikhao|dikha\\s+do|kholo|open\\s+karo|batao|dhoondo)[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );

    private final Context ctx;
    private final AbuzarVault vault;
    private final Consumer<String> speaker;
    private final Consumer<Boolean> flashCtrl;
    private final ZoyaCommController commCtrl;
    private final ExecutorService sosExec = Executors.newSingleThreadExecutor();
    private volatile boolean sosRunning = false;

    ZoyaNavSosEngine(
        Context ctx,
        AbuzarVault vault,
        Consumer<String> speaker,
        Consumer<Boolean> flashCtrl,
        ZoyaCommController commCtrl
    ) {
        this.ctx = ctx.getApplicationContext();
        this.vault = vault;
        this.speaker = speaker;
        this.flashCtrl = flashCtrl;
        this.commCtrl = commCtrl;
    }

    private void reply(String text) {
        AbuzarBus.log("ai", text);
        speaker.accept(text);
    }

    static String cleanPlaceQuery(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        s = s.replaceAll("(?i)^(?:please|zoya|hey\\s+zoya|mujhe|mere\\s+liye|ek|koi|best|good)\\s+", "");
        s = s.replaceAll("(?i)\\s+(?:dikhao|dikha\\s+do|dikha\\s+de|dikha\\s+dijiye|kholo|khol\\s+do|open\\s+karo|open\\s+kro|open\\s+kar\\s+do|batao|bata\\s+do|search\\s+karo|please|on\\s+map|in\\s+maps?|map\\s+me|map\\s+mein|map\\s+par|map\\s+pe)+$", "");
        s = s.replaceAll("(?i)^(?:ki|ka|ke|ko|me|mein|par|pe)\\s+", "");
        s = s.replaceAll("[?!.,]+$", "").trim();
        return s;
    }

    static boolean openMapDirect(Context ctx, String rawQuery, boolean navigate) {
        Context app = ctx.getApplicationContext();
        String q = cleanPlaceQuery(rawQuery);
        String lowQ = q.toLowerCase(Locale.ROOT);
        if (lowQ.contains("youtube") || lowQ.contains("http") || lowQ.contains(".com") || lowQ.contains("www.") || lowQ.contains("spotify") || lowQ.contains("whatsapp") || lowQ.equals("music") || lowQ.equals("song")) {
            return false;
        }
        if (q.isEmpty()) {
            Intent launch = app.getPackageManager().getLaunchIntentForPackage("com.google.android.apps.maps");
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { app.startActivity(launch); return true; } catch (Exception ignored) {}
            }
            try {
                app.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        Uri primaryUri = navigate
            ? Uri.parse("google.navigation:q=" + Uri.encode(q))
            : Uri.parse("geo:0,0?q=" + Uri.encode(q));

        try {
            Intent gm = new Intent(Intent.ACTION_VIEW, primaryUri)
                .setPackage("com.google.android.apps.maps")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            app.startActivity(gm);
            return true;
        } catch (Exception ignored) {}

        try {
            Intent generic = new Intent(Intent.ACTION_VIEW, primaryUri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            app.startActivity(generic);
            return true;
        } catch (Exception ignored) {}

        try {
            String webUrl = navigate
                ? "https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(q)
                : "https://www.google.com/maps/search/?api=1&query=" + Uri.encode(q);
            app.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    boolean handle(String raw) {
        if (raw == null) return false;
        String t = raw.trim();
        String low = t.toLowerCase(Locale.ROOT);

        if (low.contains("emergency sos") || low.contains("sos alert") || low.contains("help me sos") || low.contains("bachao sos") || low.equals("sos")) {
            AbuzarBus.log("me", t);
            triggerSos();
            return true;
        }
        if (low.contains("stop sos") || low.contains("sos band")) {
            AbuzarBus.log("me", t);
            stopSos();
            reply("Emergency SOS band kar diya hai, " + vault.activeSpeakerName() + ".");
            return true;
        }
        if (low.equals("open maps") || low.equals("open google maps") || low.equals("map kholo") || low.equals("map open karo") || low.equals("google map kholo")) {
            AbuzarBus.log("me", t);
            openMapDirect(ctx, "", false);
            reply("Google Maps khol diya hai, " + vault.activeSpeakerName() + ".");
            return true;
        }
        if (low.contains("ghar ka rasta") || low.contains("take me home") || low.contains("navigate home")) {
            AbuzarBus.log("me", t);
            String home = vault.homeAddress();
            if (home.isEmpty()) {
                reply(vault.activeSpeakerName() + ", pehle Settings mein apna Home Address save kar dijiye, phir ek command par ghar ka rasta khul jayega.");
            } else {
                launchMapsNavigation(home);
            }
            return true;
        }

        Matcher nm = NAV_EN_P.matcher(t);
        if (nm.find()) {
            String dest = cleanPlaceQuery(nm.group(1));
            if (!dest.isEmpty()) {
                AbuzarBus.log("me", t);
                launchMapsNavigation(dest);
                return true;
            }
        }
        Matcher hm = NAV_HI_P.matcher(t);
        if (hm.find()) {
            String dest = cleanPlaceQuery(hm.group(1));
            if (!dest.isEmpty()) {
                AbuzarBus.log("me", t);
                launchMapsNavigation(dest);
                return true;
            }
        }

        Matcher mp1 = MAP_PREFIX_P.matcher(t);
        if (mp1.find()) {
            String place = cleanPlaceQuery(mp1.group(1));
            if (!place.isEmpty()) {
                AbuzarBus.log("me", t);
                launchMapsSearch(place);
                return true;
            }
        }
        Matcher mp2 = MAP_SUFFIX_P.matcher(t);
        if (mp2.find()) {
            String place = cleanPlaceQuery(mp2.group(1));
            if (!place.isEmpty()) {
                AbuzarBus.log("me", t);
                launchMapsSearch(place);
                return true;
            }
        }
        Matcher me = MAP_EN_SHOW_P.matcher(t);
        if (me.find()) {
            String place = cleanPlaceQuery(me.group(1));
            if (!place.isEmpty()) {
                AbuzarBus.log("me", t);
                launchMapsSearch(place);
                return true;
            }
        }
        Matcher near = NEAR_P.matcher(t);
        if (near.find()) {
            String place = cleanPlaceQuery(near.group(1));
            if (!place.isEmpty()) {
                AbuzarBus.log("me", t);
                launchMapsSearch(place);
                return true;
            }
        }
        Matcher wh = WHERE_HI_P.matcher(t);
        if (wh.find()) {
            String place = cleanPlaceQuery(wh.group(1));
            if (place.length() >= 3 && !place.toLowerCase(Locale.ROOT).contains("mera phone")) {
                AbuzarBus.log("me", t);
                launchMapsSearch(place);
                return true;
            }
        }
        Matcher we = WHERE_EN_P.matcher(t);
        if (we.find()) {
            String place = cleanPlaceQuery(we.group(1));
            if (place.length() >= 3) {
                AbuzarBus.log("me", t);
                launchMapsSearch(place);
                return true;
            }
        }
        Matcher lh = LOC_HI_P.matcher(t);
        if (lh.find()) {
            String place = cleanPlaceQuery(lh.group(1));
            if (place.length() >= 3) {
                AbuzarBus.log("me", t);
                launchMapsSearch(place);
                return true;
            }
        }
        Matcher sh = SHOP_HI_P.matcher(t);
        if (sh.find()) {
            String place = cleanPlaceQuery(sh.group(1));
            if (!place.isEmpty()) {
                AbuzarBus.log("me", t);
                launchMapsSearch(place);
                return true;
            }
        }
        return false;
    }

    void launchMapsNavigation(String destination) {
        String clean = cleanPlaceQuery(destination);
        if (openMapDirect(ctx, clean, true)) {
            reply(clean + " ke liye Google Maps navigation shuru kar diya hai, " + vault.activeSpeakerName() + ".");
        } else {
            reply("Google Maps open nahi ho paaya.");
        }
    }

    void launchMapsSearch(String query) {
        String clean = cleanPlaceQuery(query);
        if (openMapDirect(ctx, clean, false)) {
            reply(clean + " ko Google Maps par open kar diya hai, " + vault.activeSpeakerName() + ".");
        } else {
            reply("Google Maps open nahi ho paaya.");
        }
    }

    void triggerSos() {
        sosRunning = true;
        AbuzarBus.update(AbuzarBus.OrbState.WATCH, "🚨 EMERGENCY SOS ACTIVE");
        String warn = "⚠ Emergency SOS activate ho gaya hai, " + vault.activeSpeakerName() + "! Flashlight SOS blink kar rahi hai.";
        AbuzarBus.log("ai", warn);
        speaker.accept(warn);

        try {
            Vibrator vib = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            if (vib != null && vib.hasVibrator()) {
                long[] pat = {0, 220, 140, 220, 140, 220, 260, 500, 140, 500, 140, 500};
                vib.vibrate(VibrationEffect.createWaveform(pat, -1));
            }
        } catch (Exception ignored) {}

        sosExec.execute(() -> {
            int[] durations = {180, 180, 180, 480, 480, 480, 180, 180, 180};
            for (int cycle = 0; cycle < 2 && sosRunning; cycle++) {
                for (int d : durations) {
                    if (!sosRunning) break;
                    try {
                        flashCtrl.accept(true);
                        Thread.sleep(d);
                        flashCtrl.accept(false);
                        Thread.sleep(160);
                    } catch (InterruptedException ie) {
                        sosRunning = false;
                        break;
                    } catch (Exception ignored) {}
                }
            }
            try { flashCtrl.accept(false); } catch (Exception ignored) {}
            sosRunning = false;
        });

        String contact = vault.emergencyContact();
        if (!contact.isEmpty() && commCtrl != null) {
            commCtrl.sendWhatsApp(contact, "EMERGENCY SOS! I need urgent help right now. Please call me immediately.");
        } else {
            AbuzarBus.log("sys", "Tip: Save an Emergency Contact in ⚙ Settings for instant SOS WhatsApp/Dial.");
        }
    }

    void stopSos() {
        sosRunning = false;
        try { flashCtrl.accept(false); } catch (Exception ignored) {}
    }

    void shutdown() {
        stopSos();
        sosExec.shutdownNow();
    }
}
