package com.neuropilot.assistant;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.provider.Settings;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

final class ZoyaLocationEngine {
    record Fix(boolean ok, double lat, double lon, String address, String city, String error) {}
    record PlaceItem(String name, String category, double distMeters) {}

    private static final Pattern WHERE_AM_I_P = Pattern.compile(
        "(?:meri|my)\\s+(?:live\\s+|current\\s+)?location|main\\s+(?:kaha|kahan)\\s+hoon|where\\s+am\\s+i|abhi\\s+kahan\\s+hoon|location\\s+(?:kya\\s+hai|batao|check\\s+karo)",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern GPS_TOGGLE_P = Pattern.compile(
        "(?:location|gps)\\s+(?:on|off|setting|chalu|band)\\s*(?:karo|kro|kholo)?",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern NEARBY_QUERY_P = Pattern.compile(
        "(?:mere\\s+|hamare\\s+)?(?:aas\\s*paas|aaspas|paas\\s+(?:ka|ki|ke|mein|me)|nearby|nearest|near\\s+me)\\s+(.+?)(?:\\s+(?:kaun\\s*sa|kaun\\s*si|kon\\s*sa|kon\\s*si|hai|batao|bata\\s+do|dikhao|name|naam|list|read\\s+karo|search\\s+karo))?[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern NEARBY_REV_P = Pattern.compile(
        "^(?:koi\\s+)?(.+?)\\s+(?:mere\\s+)?(?:aas\\s*paas|aaspas|paas\\s+mein|paas\\s+me|near\\s+me)(?:\\s+(?:kaun\\s*sa|kaun\\s*si|hai|batao|bata\\s+do|dikhao))?[\\s.!?]*$",
        Pattern.CASE_INSENSITIVE
    );

    private final Context ctx;
    private final AbuzarVault vault;
    private final AbuzarBrainApi brainApi;
    private final Consumer<String> speaker;
    private final Runnable onFinishIdle;
    private final ExecutorService exec = Executors.newSingleThreadExecutor();

    ZoyaLocationEngine(
        Context ctx,
        AbuzarVault vault,
        AbuzarBrainApi brainApi,
        Consumer<String> speaker,
        Runnable onFinishIdle
    ) {
        this.ctx = ctx.getApplicationContext();
        this.vault = vault;
        this.brainApi = brainApi;
        this.speaker = speaker;
        this.onFinishIdle = onFinishIdle;
    }

    boolean hasPermission() {
        return ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            || ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    boolean isGpsEnabled() {
        try {
            LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return false;
            return lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
                || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        } catch (Exception e) {
            return false;
        }
    }

    void openLocationSettings() {
        try {
            ctx.startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) {}
    }

    @SuppressLint("MissingPermission")
    Fix fetchLiveFixSync() {
        if (!hasPermission()) {
            return new Fix(false, 0, 0, "", "", "Location permission missing. Please allow Location permission in the app.");
        }
        LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) {
            return new Fix(false, 0, 0, "", "", "Location service unavailable.");
        }
        if (!isGpsEnabled()) {
            openLocationSettings();
            return new Fix(false, 0, 0, "", "", "Phone ka GPS/Location OFF hai. Maine Location Settings khol di hai, please ON kar dijiye.");
        }

        Location best = null;
        try {
            String[] providers = Build.VERSION.SDK_INT >= 31
                ? new String[]{LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}
                : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER};
            for (String p : providers) {
                try {
                    Location l = lm.getLastKnownLocation(p);
                    if (l != null && (best == null || l.getTime() > best.getTime())) {
                        best = l;
                    }
                } catch (Exception ignored) {}
            }

            long ageMs = best == null ? Long.MAX_VALUE : Math.abs(System.currentTimeMillis() - best.getTime());
            if ((best == null || ageMs > 90_000L) && Build.VERSION.SDK_INT >= 30) {
                final Location[] fresh = {null};
                CountDownLatch latch = new CountDownLatch(1);
                String targetProvider = (Build.VERSION.SDK_INT >= 31 && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER))
                    ? LocationManager.FUSED_PROVIDER
                    : (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ? LocationManager.NETWORK_PROVIDER : LocationManager.GPS_PROVIDER);
                try {
                    lm.getCurrentLocation(targetProvider, null, ctx.getMainExecutor(), loc -> {
                        fresh[0] = loc;
                        latch.countDown();
                    });
                    latch.await(4500L, TimeUnit.MILLISECONDS);
                    if (fresh[0] != null) best = fresh[0];
                } catch (Exception ignored) {}
            }
        } catch (Exception e) {
            return new Fix(false, 0, 0, "", "", "Location read error: " + e.getMessage());
        }

        if (best == null) {
            return new Fix(false, 0, 0, "", "", "GPS signal abhi lock nahi hua hai. Thoda khuli jagah par 5 second baad try karein.");
        }

        double lat = best.getLatitude();
        double lon = best.getLongitude();
        String addr = "";
        String city = "";
        try {
            if (Geocoder.isPresent()) {
                Geocoder gc = new Geocoder(ctx, Locale.getDefault());
                @SuppressWarnings("deprecation")
                List<Address> list = gc.getFromLocation(lat, lon, 1);
                if (list != null && !list.isEmpty()) {
                    Address a = list.get(0);
                    StringBuilder sb = new StringBuilder();
                    if (a.getSubLocality() != null && !a.getSubLocality().isBlank()) sb.append(a.getSubLocality()).append(", ");
                    else if (a.getThoroughfare() != null && !a.getThoroughfare().isBlank()) sb.append(a.getThoroughfare()).append(", ");
                    if (a.getLocality() != null && !a.getLocality().isBlank()) {
                        city = a.getLocality();
                        sb.append(city).append(", ");
                    } else if (a.getSubAdminArea() != null && !a.getSubAdminArea().isBlank()) {
                        city = a.getSubAdminArea();
                        sb.append(city).append(", ");
                    }
                    if (a.getAdminArea() != null && !a.getAdminArea().isBlank()) sb.append(a.getAdminArea());
                    addr = sb.toString().replaceAll(",\\s*$", "").trim();
                    if (addr.isEmpty() && a.getAddressLine(0) != null) addr = a.getAddressLine(0);
                }
            }
        } catch (Exception ignored) {}

        if (addr.isEmpty()) {
            addr = String.format(Locale.US, "%.4f, %.4f", lat, lon);
        }
        String cacheLine = addr + String.format(Locale.US, " (%.4f, %.4f)", lat, lon);
        vault.setLastLocationCache(cacheLine);
        vault.setSavedLat(lat);
        vault.setSavedLon(lon);
        AbuzarBus.liveLocationLabel = addr;
        return new Fix(true, lat, lon, addr, city, "");
    }

    String resolveNearbyPlacesReport(String rawCategory, boolean alsoOpenMap) {
        Fix fix = fetchLiveFixSync();
        if (!fix.ok()) return fix.error();

        String cleanCat = rawCategory == null ? "" : rawCategory.trim();
        cleanCat = cleanCat.replaceAll("(?i)\\b(kaun\\s*sa|kaun\\s*si|kon\\s*sa|kon\\s*si|best|good|achha|achhi|nearest|nearby|paas\\s+ka|paas\\s+ki|batao|dikhao|hai)\\b", "").trim();
        if (cleanCat.isEmpty()) cleanCat = "shop";

        List<PlaceItem> osmPlaces = queryOverpassNearby(fix.lat(), fix.lon(), cleanCat);
        if (!osmPlaces.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            sb.append(vault.activeSpeakerName()).append(", aapki live location ").append(fix.address()).append(" ke aas paas ye ").append(cleanCat).append(" mile hain: ");
            int limit = Math.min(5, osmPlaces.size());
            for (int i = 0; i < limit; i++) {
                PlaceItem p = osmPlaces.get(i);
                String distStr = p.distMeters() < 1000
                    ? Math.round(p.distMeters()) + " meter"
                    : String.format(Locale.US, "%.1f km", p.distMeters() / 1000.0);
                sb.append(i + 1).append(". ").append(p.name()).append(" (").append(distStr).append("). ");
            }
            if (alsoOpenMap) {
                ZoyaNavSosEngine.openMapDirect(ctx, cleanCat + " near " + fix.address(), false);
            }
            return sb.toString().trim();
        }

        if (AbuzarNet.isOnline(ctx) && !vault.apiKey().isBlank() && brainApi != null) {
            String sys = "You are Zoya, a helpful local assistant in India. Reply in clear natural Hinglish without markdown symbols. "
                + "Give 3 to 5 real well-known nearby place names with brief landmark/road directions based on the user's exact GPS area. Keep it clear and ready to speak aloud.";
            String prompt = "User exact GPS location: " + fix.address()
                + String.format(Locale.US, " (Latitude %.5f, Longitude %.5f).", fix.lat(), fix.lon())
                + " Find the nearest real " + cleanCat + " near this exact location and list their names clearly.";
            AbuzarBrainApi.Reply r = brainApi.generateWithSystem(sys, prompt, null, false, 360, 0.3, true);
            if (r.ok()) {
                if (alsoOpenMap) {
                    ZoyaNavSosEngine.openMapDirect(ctx, cleanCat + " near " + fix.address(), false);
                }
                return r.text().replaceAll("[*_#`]", "").trim();
            }
        }

        ZoyaNavSosEngine.openMapDirect(ctx, cleanCat + " near " + fix.address(), false);
        return vault.activeSpeakerName() + ", aapki location " + fix.address() + " mil gayi hai. Aas paas ke " + cleanCat + " maine Google Maps par khol diye hain.";
    }

    private List<PlaceItem> queryOverpassNearby(double lat, double lon, String category) {
        List<PlaceItem> out = new ArrayList<>();
        if (!AbuzarNet.isOnline(ctx)) return out;
        String low = category.toLowerCase(Locale.ROOT);
        String filter;
        if (low.contains("hotel") || low.contains("lodge") || low.contains("stay") || low.contains("oyo")) {
            filter = "[\"tourism\"~\"hotel|guest_house|hostel|motel\"]";
        } else if (low.contains("hospital") || low.contains("clinic") || low.contains("doctor")) {
            filter = "[\"amenity\"~\"hospital|clinic|doctors\"]";
        } else if (low.contains("medical") || low.contains("pharmacy") || low.contains("chemist") || low.contains("dawai")) {
            filter = "[\"amenity\"=\"pharmacy\"]";
        } else if (low.contains("barber") || low.contains("hair") || low.contains("salon") || low.contains("naai") || low.contains("parlour")) {
            filter = "[\"shop\"~\"hairdresser|beauty\"]";
        } else if (low.contains("petrol") || low.contains("fuel") || low.contains("pump") || low.contains("gas")) {
            filter = "[\"amenity\"=\"fuel\"]";
        } else if (low.contains("atm") || low.contains("bank")) {
            filter = "[\"amenity\"~\"atm|bank\"]";
        } else if (low.contains("restaurant") || low.contains("dhaba") || low.contains("food") || low.contains("khana") || low.contains("cafe") || low.contains("chai")) {
            filter = "[\"amenity\"~\"restaurant|cafe|fast_food\"]";
        } else if (low.contains("bakery") || low.contains("cake") || low.contains("sweet") || low.contains("mithai")) {
            filter = "[\"shop\"~\"bakery|confectionery\"]";
        } else if (low.contains("mobile") || low.contains("electronics") || low.contains("repair")) {
            filter = "[\"shop\"~\"mobile_phone|electronics|computer\"]";
        } else if (low.contains("grocery") || low.contains("kirana") || low.contains("mart") || low.contains("supermarket")) {
            filter = "[\"shop\"~\"supermarket|convenience|general\"]";
        } else if (low.contains("masjid") || low.contains("mosque") || low.contains("mandir") || low.contains("temple")) {
            filter = "[\"amenity\"=\"place_of_worship\"]";
        } else {
            filter = "[\"shop\"][\"name\"]";
        }

        int radius = 3500;
        String q = String.format(
            Locale.US,
            "[out:json][timeout:8];(node%s(around:%d,%.5f,%.5f);way%s(around:%d,%.5f,%.5f););out center 15;",
            filter, radius, lat, lon, filter, radius, lat, lon
        );
        try {
            String form = "data=" + URLEncoder.encode(q, StandardCharsets.UTF_8.name());
            Request req = new Request.Builder()
                .url("https://overpass-api.de/api/interpreter")
                .header("User-Agent", "NeuroPilotZoya/7.5")
                .post(RequestBody.create(form, MediaType.parse("application/x-www-form-urlencoded")))
                .build();
            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) return out;
                JSONObject j = new JSONObject(resp.body().string());
                JSONArray els = j.optJSONArray("elements");
                if (els == null) return out;
                for (int i = 0; i < els.length(); i++) {
                    JSONObject e = els.optJSONObject(i);
                    if (e == null) continue;
                    JSONObject tags = e.optJSONObject("tags");
                    if (tags == null) continue;
                    String name = tags.optString("name", "").trim();
                    if (name.isEmpty()) continue;
                    double elat = e.optDouble("lat", Double.NaN);
                    double elon = e.optDouble("lon", Double.NaN);
                    if (Double.isNaN(elat)) {
                        JSONObject c = e.optJSONObject("center");
                        if (c != null) {
                            elat = c.optDouble("lat", Double.NaN);
                            elon = c.optDouble("lon", Double.NaN);
                        }
                    }
                    if (Double.isNaN(elat) || Double.isNaN(elon)) continue;
                    float[] res = new float[1];
                    Location.distanceBetween(lat, lon, elat, elon, res);
                    boolean dup = false;
                    for (PlaceItem existing : out) {
                        if (existing.name().equalsIgnoreCase(name)) { dup = true; break; }
                    }
                    if (!dup) out.add(new PlaceItem(name, category, res[0]));
                }
            }
            out.sort(Comparator.comparingDouble(PlaceItem::distMeters));
        } catch (Exception ignored) {}
        return out;
    }

    boolean handle(String raw) {
        if (raw == null) return false;
        String t = raw.trim();

        if (GPS_TOGGLE_P.matcher(t).find() && !t.toLowerCase(Locale.ROOT).contains("kya hai") && !t.toLowerCase(Locale.ROOT).contains("batao")) {
            AbuzarBus.log("me", t);
            openLocationSettings();
            String msg = vault.activeSpeakerName() + ", maine phone ki Location / GPS settings khol di hain. Aap yahan se ek tap mein ON ya OFF kar sakte hain.";
            AbuzarBus.log("ai", msg);
            speaker.accept(msg);
            return true;
        }

        if (WHERE_AM_I_P.matcher(t).find()) {
            AbuzarBus.log("me", t);
            runLiveLocationCheck();
            return true;
        }

        Matcher m1 = NEARBY_QUERY_P.matcher(t);
        if (m1.find()) {
            String cat = m1.group(1).trim();
            if (!cat.isEmpty()) {
                AbuzarBus.log("me", t);
                runNearbyLookup(cat, t.toLowerCase(Locale.ROOT).contains("map"));
                return true;
            }
        }
        Matcher m2 = NEARBY_REV_P.matcher(t);
        if (m2.find()) {
            String cat = m2.group(1).trim();
            if (!cat.isEmpty()) {
                AbuzarBus.log("me", t);
                runNearbyLookup(cat, t.toLowerCase(Locale.ROOT).contains("map"));
                return true;
            }
        }
        return false;
    }

    void runLiveLocationCheck() {
        AbuzarBus.update(AbuzarBus.OrbState.THINK, "Checking live GPS location…");
        exec.execute(() -> {
            try {
                Fix f = fetchLiveFixSync();
                String msg = f.ok()
                    ? vault.activeSpeakerName() + ", aapki abhi ki live location hai: " + f.address() + "."
                    : f.error();
                AbuzarBus.log("ai", "📍 " + msg);
                speaker.accept(msg);
            } catch (Exception e) {
                AbuzarBus.log("sys", "Location error: " + e.getMessage());
                onFinishIdle.run();
            }
        });
    }

    void runNearbyLookup(String category, boolean openMap) {
        AbuzarBus.update(AbuzarBus.OrbState.THINK, "Finding nearby " + category + "…");
        exec.execute(() -> {
            try {
                String report = resolveNearbyPlacesReport(category, openMap);
                AbuzarBus.log("ai", "📍 " + report);
                speaker.accept(report);
            } catch (Exception e) {
                AbuzarBus.log("sys", "Nearby lookup error: " + e.getMessage());
                onFinishIdle.run();
            }
        });
    }

    void shutdown() {
        exec.shutdownNow();
    }
}
