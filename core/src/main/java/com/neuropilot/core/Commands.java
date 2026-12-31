package com.neuropilot.core;
import java.util.Locale;
import java.util.regex.*;
public final class Commands {
    private Commands() {}
    public enum Kind { CAMERA, SETTINGS, VOLUME_UP, VOLUME_DOWN, DIAL, SMS_DRAFT, EMAIL_DRAFT, ALARM, UNKNOWN }
    public record Command(Kind kind, String argument, int hour, int minute) {}
    private static Command simple(Kind k) { return new Command(k, "", -1, -1); }
    private static final Pattern ALARM = Pattern.compile("alarm\\s+([0-9]{1,2}):([0-9]{2})");
    private static final Pattern DIAL = Pattern.compile("(?:dial|call)\\s+(\\+?[0-9]{7,15})");
    public static Command parse(String input) {
        if (input == null) return simple(Kind.UNKNOWN);
        String s = input.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        switch (s) {
            case "camera", "open camera": return simple(Kind.CAMERA);
            case "settings", "open settings": return simple(Kind.SETTINGS);
            case "volume up": return simple(Kind.VOLUME_UP);
            case "volume down": return simple(Kind.VOLUME_DOWN);
            case "sms", "message": return simple(Kind.SMS_DRAFT);
            case "email", "gmail": return simple(Kind.EMAIL_DRAFT);
        }
        Matcher m = ALARM.matcher(s);
        if (m.matches()) { int h=Integer.parseInt(m.group(1)), min=Integer.parseInt(m.group(2)); if(h<24 && min<60) return new Command(Kind.ALARM,"",h,min); }
        m = DIAL.matcher(s);
        if (m.matches()) return new Command(Kind.DIAL,m.group(1),-1,-1);
        return simple(Kind.UNKNOWN);
    }
}
