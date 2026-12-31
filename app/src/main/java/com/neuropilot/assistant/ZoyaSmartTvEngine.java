package com.neuropilot.assistant;

import android.content.Context;
import android.content.Intent;
import android.hardware.ConsumerIrManager;
import android.provider.Settings;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

final class ZoyaSmartTvEngine {
    record TvInfo(String name, String ip, String brand, int dialPort) {}

    private static final Pattern LOC_P = Pattern.compile("(?im)^LOCATION:\\s*(http://[^\\r\\n]+)");
    private static final Pattern FNAME_P = Pattern.compile("<friendlyName>([^<]+)</friendlyName>", Pattern.CASE_INSENSITIVE);
    private static final Pattern MFR_P = Pattern.compile("<manufacturer>([^<]+)</manufacturer>", Pattern.CASE_INSENSITIVE);

    private ZoyaSmartTvEngine() {}

    static boolean hasIrBlaster(Context ctx) {
        try {
            ConsumerIrManager ir = (ConsumerIrManager) ctx.getSystemService(Context.CONSUMER_IR_SERVICE);
            return ir != null && ir.hasIrEmitter();
        } catch (Exception e) {
            return false;
        }
    }

    static boolean checkTvLiveStatus(Context ctx, AbuzarVault vault) {
        if (ctx == null || vault == null) return false;
        String ip = vault.tvIp().trim();
        String name = vault.tvName().trim();
        if (name.isEmpty()) {
            name = "haier".equalsIgnoreCase(vault.tvBrand()) ? "Haier Home TV" : "Home Smart TV";
        }
        if (ip.isEmpty() || !AbuzarNet.isOnline(ctx)) {
            AbuzarBus.setTvConnectionState(false, name, ip);
            return false;
        }
        boolean online = isTvReachableOnWifi(ip);
        AbuzarBus.setTvConnectionState(online, name, ip);
        return online;
    }

    static boolean isTvReachableOnWifi(String ip) {
        if (ip == null || ip.isBlank()) return false;
        int[] ports = {8008, 8009, 6466, 6467, 56789, 8001, 8060, 49152, 5555};
        for (int p : ports) {
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(ip, p), 320);
                return true;
            } catch (Exception ignored) {}
        }
        try {
            return InetAddress.getByName(ip).isReachable(700);
        } catch (Exception e) {
            return false;
        }
    }

    static String brandDisplayName(String brand) {
        if (brand == null || brand.isBlank()) return "Haier Google TV";
        return switch (brand.trim().toLowerCase(Locale.ROOT)) {
            case "haier" -> "Haier Smart TV";
            case "samsung" -> "Samsung Tizen TV";
            case "lg" -> "LG WebOS TV";
            case "mi" -> "Mi / Xiaomi TV";
            case "roku" -> "Roku TV";
            case "oneplus" -> "OnePlus TV";
            default -> "Android / Google TV";
        };
    }

    static String discoverTvsOnWifi(Context ctx, AbuzarVault vault) {
        if (!AbuzarNet.isOnline(ctx)) {
            return "Wi-Fi / Internet OFF hai. Phone aur Smart TV ko same Wi-Fi par connect karein.";
        }
        Map<String, TvInfo> found = new LinkedHashMap<>();
        String[] targets = {
            "urn:dial-multiscreen-org:service:dial:1",
            "urn:schemas-upnp-org:device:MediaRenderer:1",
            "ssdp:all"
        };
        DatagramSocket sock = null;
        try {
            sock = new DatagramSocket();
            sock.setSoTimeout(650);
            InetAddress mcast = InetAddress.getByName("239.255.255.250");
            for (String st : targets) {
                String req = "M-SEARCH * HTTP/1.1\r\n"
                    + "HOST: 239.255.255.250:1900\r\n"
                    + "MAN: \"ssdp:discover\"\r\n"
                    + "MX: 2\r\n"
                    + "ST: " + st + "\r\n\r\n";
                byte[] b = req.getBytes(StandardCharsets.UTF_8);
                sock.send(new DatagramPacket(b, b.length, mcast, 1900));
            }

            long deadline = System.currentTimeMillis() + 2400L;
            byte[] buf = new byte[2048];
            while (System.currentTimeMillis() < deadline && found.size() < 8) {
                try {
                    DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                    sock.receive(pkt);
                    String ip = pkt.getAddress() == null ? "" : pkt.getAddress().getHostAddress();
                    if (ip == null || ip.isEmpty() || found.containsKey(ip)) continue;
                    String resp = new String(pkt.getData(), 0, pkt.getLength(), StandardCharsets.UTF_8);
                    String low = resp.toLowerCase(Locale.ROOT);
                    boolean looksTv = low.contains("dial") || low.contains("samsung") || low.contains("webos")
                        || low.contains("lg") || low.contains("roku") || low.contains("sony")
                        || low.contains("bravia") || low.contains("android") || low.contains("google")
                        || low.contains("chromecast") || low.contains("mediarenderer") || low.contains("tv")
                        || low.contains("haier") || low.contains("xiaomi") || low.contains("mi ") || low.contains("oneplus") || low.contains("google tv");
                    if (!looksTv) continue;

                    String friendly = "Smart TV (" + ip + ")";
                    String brand = inferBrand(low);
                    int dialPort = 8008;
                    Matcher lm = LOC_P.matcher(resp);
                    if (lm.find()) {
                        String locUrl = lm.group(1).trim();
                        try {
                            URI u = URI.create(locUrl);
                            if (u.getPort() > 0) dialPort = u.getPort();
                            String xml = rawHttpGet(u.getHost(), u.getPort() > 0 ? u.getPort() : 80, u.getRawPath());
                            if (!xml.isEmpty()) {
                                Matcher fm = FNAME_P.matcher(xml);
                                if (fm.find()) friendly = fm.group(1).trim();
                                Matcher mm = MFR_P.matcher(xml);
                                if (mm.find()) {
                                    String mfr = mm.group(1).trim();
                                    String b2 = inferBrand((mfr + " " + friendly).toLowerCase(Locale.ROOT));
                                    if (!"android_tv".equals(b2)) brand = b2;
                                }
                            }
                        } catch (Exception ignored) {}
                    }
                    found.put(ip, new TvInfo(friendly, ip, brand, dialPort));
                } catch (Exception ignored) {}
            }
        } catch (Exception e) {
            return "Wi-Fi TV scan error: " + e.getMessage();
        } finally {
            if (sock != null) {
                try { sock.close(); } catch (Exception ignored) {}
            }
        }

        if (found.isEmpty()) {
            String irNote = hasIrBlaster(ctx)
                ? " Good news: Aapke phone mein built-in IR Blaster hai, isliye bina Wi-Fi ke bhi TV directly control ho sakta hai!"
                : " Aap TV ka IP manually SMART TV box mein daal sakte hain ya 'Cast Phone Screen' use kar sakte hain.";
            return "Same Wi-Fi par koi Smart TV auto-detect nahi hua." + irNote;
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Wi-Fi par ").append(found.size()).append(" Smart TV device(s) mile:\n");
        TvInfo first = null;
        int idx = 1;
        for (TvInfo info : found.values()) {
            if (first == null) first = info;
            sb.append(idx++).append(") ").append(info.name()).append(" — IP: ").append(info.ip()).append(" [").append(info.brand()).append("]\n");
        }
        if (first != null && vault != null) {
            vault.setTvIp(first.ip());
            if (vault.tvName().isBlank()) vault.setTvName(first.name());
            if (vault.tvBrand().isBlank() || "android_tv".equalsIgnoreCase(vault.tvBrand())) vault.setTvBrand(first.brand());
            String dispName = vault.tvName().isBlank() ? first.name() : vault.tvName();
            AbuzarBus.setTvConnectionState(true, dispName, first.ip());
            sb.append("Connected & Saved: ").append(dispName).append(" (").append(first.ip()).append(")");
        }
        String res = sb.toString().trim();
        AbuzarBus.log("sys", "📺 " + res);
        return res;
    }

    private static String inferBrand(String low) {
        if (low.contains("haier") || low.contains("le32") || low.contains("le43") || low.contains("le50") || low.contains("le55") || low.contains("le58") || low.contains("p7gt")) return "haier";
        if (low.contains("samsung") || low.contains("tizen")) return "samsung";
        if (low.contains("lg") || low.contains("webos")) return "lg";
        if (low.contains("sony") || low.contains("bravia")) return "sony";
        if (low.contains("roku")) return "roku";
        if (low.contains("xiaomi") || low.contains("redmi") || low.contains("mi tv")) return "mi";
        if (low.contains("oneplus")) return "oneplus";
        return "android_tv";
    }

    static String sendTvCommand(Context ctx, AbuzarVault vault, String rawCmd, String target) {
        String cmd = normalizeCmd(rawCmd);
        String tgt = target == null ? "" : target.trim();
        String tvName = vault == null ? "" : vault.tvName();
        String tvIp = vault == null ? "" : vault.tvIp();
        String brand = vault == null ? "android_tv" : vault.tvBrand();

        if ("discover".equals(cmd)) {
            return discoverTvsOnWifi(ctx, vault);
        }
        if ("status".equals(cmd) || "ping".equals(cmd) || "check".equals(cmd)) {
            boolean ok = checkTvLiveStatus(ctx, vault);
            String label = tvName.isBlank() ? brandDisplayName(brand) : tvName;
            return ok
                ? ("✅ " + label + " (" + tvIp + ") Wi-Fi par Connected hai!")
                : ("⚪ " + label + " abhi offline dikh raha hai. TV ON karein aur same Wi-Fi par Auto-Scan dabayein.");
        }
        if ("cast_screen".equals(cmd)) {
            return startWirelessScreenCast(ctx, tvName, tgt);
        }
        if ("open_remote".equals(cmd)) {
            return openVirtualTvRemoteApp(ctx, tvName);
        }
        if ("cast_youtube".equals(cmd) || "youtube".equals(cmd)) {
            return castOrLaunchApp(ctx, tvIp, brand, "YouTube", tgt);
        }
        if ("netflix".equals(cmd) || "prime".equals(cmd) || "hotstar".equals(cmd)) {
            return castOrLaunchApp(ctx, tvIp, brand, cmd, tgt);
        }

        if (!tvIp.isBlank()) {
            if ("samsung".equalsIgnoreCase(brand)) {
                String samKey = mapSamsungKey(cmd);
                if (samKey != null && sendSamsungWsKey(tvIp, samKey)) {
                    String ok = "📺 Samsung TV (" + tvIp + ") par '" + cmd + "' command bhej di hai.";
                    AbuzarBus.log("sys", ok);
                    return ok;
                }
            }
            if ("roku".equalsIgnoreCase(brand)) {
                String rokuKey = mapRokuKey(cmd);
                if (rokuKey != null && sendRokuKey(tvIp, rokuKey)) {
                    String ok = "📺 Roku TV (" + tvIp + ") par '" + cmd + "' command bhej di hai.";
                    AbuzarBus.log("sys", ok);
                    return ok;
                }
            }
            if ("play".equals(cmd) || "pause".equals(cmd) || "play_pause".equals(cmd)) {
                if (sendUpnpTransport(tvIp, "pause".equals(cmd) ? "Pause" : "Play")) {
                    AbuzarBus.setTvConnectionState(true, tvName.isBlank() ? brandDisplayName(brand) : tvName, tvIp);
                    String ok = "📺 " + (tvName.isBlank() ? brandDisplayName(brand) : tvName) + " (" + tvIp + ") par '" + cmd + "' execute ho gaya.";
                    AbuzarBus.log("sys", ok);
                    return ok;
                }
            }
            if ("mute".equals(cmd)) {
                if (sendUpnpMute(tvIp, true)) {
                    AbuzarBus.setTvConnectionState(true, tvName.isBlank() ? brandDisplayName(brand) : tvName, tvIp);
                    String ok = "🔇 " + (tvName.isBlank() ? brandDisplayName(brand) : tvName) + " mute kar diya hai.";
                    AbuzarBus.log("sys", ok);
                    return ok;
                }
            }
        }

        if (hasIrBlaster(ctx)) {
            boolean sentIr = transmitIrCommand(ctx, brand, cmd);
            if (sentIr) {
                String ok = "📡 Phone IR Blaster se TV par '" + cmd + "' (" + brand.toUpperCase(Locale.ROOT) + ") signal bhej diya hai!";
                AbuzarBus.log("sys", ok);
                return ok;
            }
        }

        if (ZoyaAccessibilityService.isConnected()) {
            String remoteRes = openVirtualTvRemoteApp(ctx, tvName);
            return "Wi-Fi direct key is TV par active nahi mili" + (hasIrBlaster(ctx) ? "" : " (aur is phone mein IR Blaster nahi hai)")
                + ". " + remoteRes + " Ab main screen padh kar '" + cmd + "' button tap kar sakti hoon!";
        }
        return openVirtualTvRemoteApp(ctx, tvName);
    }

    private static String normalizeCmd(String raw) {
        if (raw == null || raw.isBlank()) return "home";
        String c = raw.trim().toLowerCase(Locale.ROOT);
        if (c.contains("discover") || c.contains("scan") || c.contains("find tv")) return "discover";
        if (c.contains("cast_screen") || c.contains("mirror") || c.equals("cast") || c.contains("screen cast")) return "cast_screen";
        if (c.contains("cast_youtube") || (c.contains("youtube") && c.contains("cast"))) return "cast_youtube";
        if (c.contains("remote")) return "open_remote";
        if (c.contains("youtube")) return "youtube";
        if (c.contains("netflix")) return "netflix";
        if (c.contains("prime")) return "prime";
        if (c.contains("hotstar") || c.contains("jio")) return "hotstar";
        if (c.contains("power") || c.contains("band") || c.equals("off") || c.equals("on") || c.contains("tv off") || c.contains("tv on") || c.contains("turn off") || c.contains("turn on")) return "power";
        if (c.contains("vol_up") || c.contains("volume up") || c.contains("awaz badha") || c.contains("awaaz badha") || c.contains("tez")) return "vol_up";
        if (c.contains("vol_down") || c.contains("volume down") || c.contains("awaz kam") || c.contains("awaaz kam") || c.contains("dheere")) return "vol_down";
        if (c.contains("mute") || c.contains("chup")) return "mute";
        if (c.contains("ch_up") || c.contains("next channel")) return "ch_up";
        if (c.contains("ch_down") || c.contains("prev channel")) return "ch_down";
        if (c.equals("up") || c.contains("upar")) return "up";
        if (c.equals("down") || c.contains("neeche") || c.contains("niche")) return "down";
        if (c.equals("left") || c.contains("baaye")) return "left";
        if (c.equals("right") || c.contains("daaye")) return "right";
        if (c.equals("ok") || c.contains("enter") || c.contains("select") || c.contains("click")) return "ok";
        if (c.contains("back") || c.contains("peeche") || c.contains("wapas")) return "back";
        if (c.contains("home")) return "home";
        if (c.contains("menu") || c.contains("setting")) return "menu";
        if (c.contains("source") || c.contains("hdmi") || c.contains("input")) return "source";
        if (c.contains("pause") || c.contains("rok")) return "pause";
        if (c.contains("play") || c.contains("chala")) return "play";
        if (c.contains("next") || c.contains("agla")) return "next";
        if (c.contains("prev") || c.contains("pichla")) return "prev";
        if (c.contains("youtube")) return "youtube";
        if (c.contains("netflix")) return "netflix";
        if (c.contains("prime")) return "prime";
        if (c.contains("hotstar") || c.contains("jio")) return "hotstar";
        return c;
    }

    private static String startWirelessScreenCast(Context ctx, String savedTvName, String overrideTvName) {
        String targetTv = (overrideTvName != null && !overrideTvName.isBlank()) ? overrideTvName.trim() : savedTvName;
        if (ZoyaAccessibilityService.isConnected() && targetTv != null && !targetTv.isBlank()) {
            ZoyaAccessibilityService.armCastAutoSelect(targetTv, 9500L);
        }
        try {
            Intent cast = new Intent(Settings.ACTION_CAST_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(cast);
            String msg = (targetTv != null && !targetTv.isBlank() && ZoyaAccessibilityService.isConnected())
                ? ("📡 Wireless Screen Cast khol diya hai aur '" + targetTv + "' ko auto-select kar rahi hoon!")
                : "📡 Wireless Screen Cast settings khol di hai — apne Home TV ke naam par tap karein, ya TV ka naam SMART TV mein save kar dein taaki main auto-tap kar sakoon.";
            AbuzarBus.log("sys", msg);
            return msg;
        } catch (Exception e) {
            return "Cast Settings nahi khul paayi: " + e.getMessage();
        }
    }

    private static String openVirtualTvRemoteApp(Context ctx, String tvName) {
        String[] pkgs = {
            "com.google.android.videos",
            "com.google.android.apps.chromecast.app",
            "com.samsung.android.oneconnect",
            "com.xiaomi.smarthome"
        };
        for (String p : pkgs) {
            try {
                Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(p);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(launch);
                    String appLbl = p.contains("videos") ? "Google TV Remote"
                        : (p.contains("chromecast") ? "Google Home TV Remote"
                        : (p.contains("oneconnect") ? "Samsung SmartThings" : "Mi Home TV"));
                    String msg = "📺 " + appLbl + " khol diya hai" + (tvName == null || tvName.isBlank() ? "" : (" (" + tvName + ")"))
                        + ". Main read_screen aur control_phone se iske virtual remote buttons tap kar sakti hoon.";
                    AbuzarBus.log("sys", msg);
                    return msg;
                }
            } catch (Exception ignored) {}
        }
        return startWirelessScreenCast(ctx, tvName, "");
    }

    private static String castOrLaunchApp(Context ctx, String tvIp, String brand, String appName, String queryOrVideo) {
        String qv = queryOrVideo == null ? "" : queryOrVideo.trim();
        if (tvIp != null && !tvIp.isBlank()) {
            String dialApp = "YouTube";
            if ("netflix".equalsIgnoreCase(appName)) dialApp = "Netflix";
            else if ("prime".equalsIgnoreCase(appName)) dialApp = "AmazonInstantVideo";
            else if ("hotstar".equalsIgnoreCase(appName)) dialApp = "Hotstar";

            String body = "";
            if ("YouTube".equals(dialApp) && !qv.isEmpty()) {
                String vid = extractYouTubeVideoId(qv);
                try {
                    body = vid.isEmpty()
                        ? ("q=" + URLEncoder.encode(qv, StandardCharsets.UTF_8.name()))
                        : ("v=" + URLEncoder.encode(vid, StandardCharsets.UTF_8.name()));
                } catch (Exception ignored) {}
            }
            int[] dialPorts = {8008, 8060, 56789, 8080};
            for (int port : dialPorts) {
                if (rawHttpPost(tvIp, port, "/apps/" + dialApp, "text/plain; charset=utf-8", body, null)) {
                    AbuzarBus.setTvConnectionState(true, brandDisplayName(brand), tvIp);
                    String ok = "📺 " + brandDisplayName(brand) + " (" + tvIp + ") par " + dialApp
                        + (qv.isEmpty() ? " launch kar diya hai!" : (" mein '" + qv + "' cast kar diya hai!"));
                    AbuzarBus.log("sys", ok);
                    return ok;
                }
            }
            if ("samsung".equalsIgnoreCase(brand) && "YouTube".equals(dialApp)) {
                if (sendSamsungWsKey(tvIp, "KEY_HOME")) {
                    return "📺 Samsung TV Home khol diya hai. YouTube cast ke liye phone YouTube app mein Cast icon tap kar sakte hain.";
                }
            }
        }
        if ("YouTube".equalsIgnoreCase(appName)) {
            try {
                Intent yt = ctx.getPackageManager().getLaunchIntentForPackage("com.google.android.youtube");
                if (yt != null) {
                    yt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(yt);
                    return "TV IP par DIAL port nahi mila, isliye phone mein YouTube khol diya hai. Upar Cast icon tap karke ya 'cast_screen' bol kar TV par chala sakte hain.";
                }
            } catch (Exception ignored) {}
        }
        return startWirelessScreenCast(ctx, "", "");
    }

    private static String extractYouTubeVideoId(String s) {
        if (s == null) return "";
        Matcher m = Pattern.compile("(?:v=|youtu\\.be/|shorts/)([A-Za-z0-9_-]{11})").matcher(s);
        return m.find() ? m.group(1) : "";
    }

    private static String mapSamsungKey(String cmd) {
        return switch (cmd) {
            case "power" -> "KEY_POWER";
            case "vol_up" -> "KEY_VOLUP";
            case "vol_down" -> "KEY_VOLDOWN";
            case "mute" -> "KEY_MUTE";
            case "up" -> "KEY_UP";
            case "down" -> "KEY_DOWN";
            case "left" -> "KEY_LEFT";
            case "right" -> "KEY_RIGHT";
            case "ok" -> "KEY_ENTER";
            case "back" -> "KEY_RETURN";
            case "home" -> "KEY_HOME";
            case "menu" -> "KEY_MENU";
            case "source" -> "KEY_SOURCE";
            case "play", "play_pause" -> "KEY_PLAY";
            case "pause" -> "KEY_PAUSE";
            case "ch_up" -> "KEY_CHUP";
            case "ch_down" -> "KEY_CHDOWN";
            default -> null;
        };
    }

    private static boolean sendSamsungWsKey(String ip, String keyCode) {
        try (Socket sock = new Socket()) {
            sock.connect(new InetSocketAddress(ip, 8001), 2200);
            sock.setSoTimeout(2500);
            String appNameB64 = Base64.encodeToString("NeuroPilotZoya".getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
            byte[] nonce = new byte[16];
            new SecureRandom().nextBytes(nonce);
            String wsKey = Base64.encodeToString(nonce, Base64.NO_WRAP);
            String hs = "GET /api/v2/channels/samsung.remote.control?name=" + appNameB64 + " HTTP/1.1\r\n"
                + "Host: " + ip + ":8001\r\n"
                + "Upgrade: websocket\r\n"
                + "Connection: Upgrade\r\n"
                + "Sec-WebSocket-Key: " + wsKey + "\r\n"
                + "Sec-WebSocket-Version: 13\r\n\r\n";
            OutputStream out = sock.getOutputStream();
            out.write(hs.getBytes(StandardCharsets.UTF_8));
            out.flush();

            InputStream in = sock.getInputStream();
            byte[] respBuf = new byte[1024];
            int n = in.read(respBuf);
            if (n <= 0) return false;
            String respHead = new String(respBuf, 0, n, StandardCharsets.UTF_8);
            if (!respHead.contains("101")) return false;

            JSONObject params = new JSONObject()
                .put("Cmd", "Click")
                .put("DataOfCmd", keyCode)
                .put("Option", "false")
                .put("TypeOfRemote", "SendRemoteKey");
            JSONObject msg = new JSONObject()
                .put("method", "ms.remote.control")
                .put("params", params);
            byte[] payload = msg.toString().getBytes(StandardCharsets.UTF_8);
            byte[] frame = buildMaskedWsTextFrame(payload);
            out.write(frame);
            out.flush();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static byte[] buildMaskedWsTextFrame(byte[] payload) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        bos.write(0x81);
        int len = payload.length;
        if (len <= 125) {
            bos.write(0x80 | len);
        } else {
            bos.write(0x80 | 126);
            bos.write((len >> 8) & 0xFF);
            bos.write(len & 0xFF);
        }
        byte[] mask = new byte[4];
        new SecureRandom().nextBytes(mask);
        bos.write(mask, 0, 4);
        for (int i = 0; i < len; i++) {
            bos.write(payload[i] ^ mask[i % 4]);
        }
        return bos.toByteArray();
    }

    private static String mapRokuKey(String cmd) {
        return switch (cmd) {
            case "power" -> "Power";
            case "vol_up" -> "VolumeUp";
            case "vol_down" -> "VolumeDown";
            case "mute" -> "VolumeMute";
            case "up" -> "Up";
            case "down" -> "Down";
            case "left" -> "Left";
            case "right" -> "Right";
            case "ok" -> "Select";
            case "back" -> "Back";
            case "home" -> "Home";
            case "menu" -> "Info";
            case "play", "pause", "play_pause" -> "Play";
            case "next" -> "Fwd";
            case "prev" -> "Rev";
            default -> null;
        };
    }

    private static boolean sendRokuKey(String ip, String rokuKey) {
        return rawHttpPost(ip, 8060, "/keypress/" + rokuKey, "text/plain", "", null);
    }

    private static boolean sendUpnpTransport(String ip, String action) {
        String soap = "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
            + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">"
            + "<s:Body><u:" + action + " xmlns:u=\"urn:schemas-upnp-org:service:AVTransport:1\">"
            + "<InstanceID>0</InstanceID>"
            + ("Play".equals(action) ? "<Speed>1</Speed>" : "")
            + "</u:" + action + "></s:Body></s:Envelope>";
        String hdr = "SOAPACTION: \"urn:schemas-upnp-org:service:AVTransport:1#" + action + "\"\r\n";
        int[] ports = {1400, 49152, 8008, 8080};
        for (int p : ports) {
            if (rawHttpPost(ip, p, "/AVTransport/control", "text/xml; charset=\"utf-8\"", soap, hdr)) return true;
        }
        return false;
    }

    private static boolean sendUpnpMute(String ip, boolean mute) {
        String body = "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
            + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">"
            + "<s:Body><u:SetMute xmlns:u=\"urn:schemas-upnp-org:service:RenderingControl:1\">"
            + "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredMute>" + (mute ? "1" : "0") + "</DesiredMute></u:SetMute></s:Body></s:Envelope>";
        String hdr = "SOAPACTION: \"urn:schemas-upnp-org:service:RenderingControl:1#SetMute\"\r\n";
        int[] ports = {1400, 49152, 8008, 8080};
        for (int p : ports) {
            if (rawHttpPost(ip, p, "/RenderingControl/control", "text/xml; charset=\"utf-8\"", body, hdr)) return true;
        }
        return false;
    }

    private static boolean transmitIrCommand(Context ctx, String brand, String cmd) {
        try {
            ConsumerIrManager ir = (ConsumerIrManager) ctx.getSystemService(Context.CONSUMER_IR_SERVICE);
            if (ir == null || !ir.hasIrEmitter()) return false;
            long necCode = lookupIrCode(brand, cmd);
            if (necCode == 0L) return false;
            int[] pattern = encodeNec32(necCode, "samsung".equalsIgnoreCase(brand));
            ir.transmit(38000, pattern);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static long lookupIrCode(String brand, String cmd) {
        String b = brand == null ? "lg" : brand.toLowerCase(Locale.ROOT);
        if ("samsung".equals(b)) {
            return switch (cmd) {
                case "power" -> 0xE0E040BFL;
                case "vol_up" -> 0xE0E0E01FL;
                case "vol_down" -> 0xE0E0D02FL;
                case "mute" -> 0xE0E0F00FL;
                case "up" -> 0xE0E006F9L;
                case "down" -> 0xE0E08679L;
                case "left" -> 0xE0E0A659L;
                case "right" -> 0xE0E046B9L;
                case "ok" -> 0xE0E016E9L;
                case "back" -> 0xE0E01AE5L;
                case "home" -> 0xE0E09E61L;
                case "menu" -> 0xE0E058A7L;
                case "source" -> 0xE0E0807FL;
                case "ch_up" -> 0xE0E048B7L;
                case "ch_down" -> 0xE0E008F7L;
                default -> 0L;
            };
        }
        if ("haier".equals(b)) {
            return switch (cmd) {
                case "power" -> 0x1CE348B7L;
                case "vol_up" -> 0x1CE3708FL;
                case "vol_down" -> 0x1CE3F00FL;
                case "mute" -> 0x1CE318E7L;
                case "up" -> 0x1CE350AFL;
                case "down" -> 0x1CE3D02FL;
                case "left" -> 0x1CE3B04FL;
                case "right" -> 0x1CE330CFL;
                case "ok" -> 0x1CE3906FL;
                case "back" -> 0x1CE328D7L;
                case "home" -> 0x1CE3A857L;
                case "menu" -> 0x1CE3E817L;
                case "source" -> 0x1CE3C837L;
                case "ch_up" -> 0x1CE358A7L;
                case "ch_down" -> 0x1CE3D827L;
                default -> 0L;
            };
        }
        if ("mi".equals(b)) {
            return switch (cmd) {
                case "power" -> 0x40BF48B7L;
                case "vol_up" -> 0x40BF18E7L;
                case "vol_down" -> 0x40BF9867L;
                case "mute" -> 0x40BF38C7L;
                case "up" -> 0x40BF58A7L;
                case "down" -> 0x40BFD827L;
                case "left" -> 0x40BF28D7L;
                case "right" -> 0x40BFA857L;
                case "ok" -> 0x40BF7887L;
                case "back" -> 0x40BF6897L;
                case "home" -> 0x40BFE817L;
                default -> 0L;
            };
        }
        return switch (cmd) {
            case "power" -> 0x20DF10EFL;
            case "vol_up" -> 0x20DF40BFL;
            case "vol_down" -> 0x20DFC03FL;
            case "mute" -> 0x20DF906FL;
            case "up" -> 0x20DF02FDL;
            case "down" -> 0x20DF827DL;
            case "left" -> 0x20DFE01FL;
            case "right" -> 0x20DF609FL;
            case "ok" -> 0x20DF22DDL;
            case "back" -> 0x20DF14EBL;
            case "home" -> 0x20DF3EC1L;
            case "menu" -> 0x20DFC23DL;
            case "source" -> 0x20DFD02FL;
            case "ch_up" -> 0x20DF00FFL;
            case "ch_down" -> 0x20DF807FL;
            default -> 0L;
        };
    }

    private static int[] encodeNec32(long code, boolean samsungHeader) {
        int[] p = new int[68];
        p[0] = samsungHeader ? 4500 : 9000;
        p[1] = 4500;
        int idx = 2;
        for (int i = 31; i >= 0; i--) {
            p[idx++] = 560;
            p[idx++] = (((code >> i) & 1L) == 1L) ? 1690 : 560;
        }
        p[idx++] = 560;
        p[idx] = 39000;
        return p;
    }

    private static String rawHttpGet(String host, int port, String path) {
        try (Socket sock = new Socket()) {
            sock.connect(new InetSocketAddress(host, port), 1400);
            sock.setSoTimeout(1500);
            String p = (path == null || path.isEmpty()) ? "/" : path;
            String req = "GET " + p + " HTTP/1.1\r\nHost: " + host + ":" + port + "\r\nConnection: close\r\n\r\n";
            OutputStream out = sock.getOutputStream();
            out.write(req.getBytes(StandardCharsets.UTF_8));
            out.flush();
            InputStream in = sock.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int n;
            while ((n = in.read(buf)) != -1) {
                bos.write(buf, 0, n);
                if (bos.size() > 32768) break;
            }
            return bos.toString(StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean rawHttpPost(String host, int port, String path, String contentType, String body, String extraHeaders) {
        try (Socket sock = new Socket()) {
            sock.connect(new InetSocketAddress(host, port), 1500);
            sock.setSoTimeout(2000);
            byte[] b = (body == null ? "" : body).getBytes(StandardCharsets.UTF_8);
            String req = "POST " + path + " HTTP/1.1\r\n"
                + "Host: " + host + ":" + port + "\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + (extraHeaders == null ? "" : extraHeaders)
                + "Content-Length: " + b.length + "\r\n"
                + "Connection: close\r\n\r\n";
            OutputStream out = sock.getOutputStream();
            out.write(req.getBytes(StandardCharsets.UTF_8));
            if (b.length > 0) out.write(b);
            out.flush();
            InputStream in = sock.getInputStream();
            byte[] resp = new byte[256];
            int n = in.read(resp);
            if (n <= 0) return false;
            String head = new String(resp, 0, n, StandardCharsets.UTF_8);
            return head.contains(" 200") || head.contains(" 201") || head.contains(" 204");
        } catch (Exception e) {
            return false;
        }
    }
}
