package com.neuropilot.core;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Local, conservative rules. Not an ML classifier or guaranteed fraud detector. */
public final class MessagePolicy {
    public enum Mode { OFF, MANUAL, SUGGESTION, STUDY, MEETING, SLEEP }
    public enum Risk { NORMAL, SENSITIVE, SUSPICIOUS, UNSUPPORTED }
    private static final Set<String> APPS=Set.of("com.whatsapp", "com.whatsapp.w4b", "com.google.android.apps.messaging", "com.samsung.android.messaging");
    private static final Pattern SECRET=Pattern.compile("(?iu)\\b(?:otp|passcode|password|pin|cvv|verification|one[ -]time|security code|login code|bank|banking|account number|upi|aadhaar|aadhar|passport|card number|recovery code)\\b");
    private static final Pattern DIGITS=Pattern.compile("\\p{Nd}(?:[\\p{Zs}\\-–.]?\\p{Nd}){3,}");
    private static final Pattern SCAM=Pattern.compile("(?iu)https?://|www\\.|\\b(?:bit\\.ly|tinyurl|urgent|lottery|gift card|crypto|wire transfer|click here|verify now|payment|send money|reward|prize|refund)\\b");
    private static final Pattern INVISIBLE=Pattern.compile("[\\p{Cf}\\p{Cc}&&[^\\n\\r\\t]]");
    private MessagePolicy(){}
    private static String norm(String s){return Normalizer.normalize(s==null?"":s,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);}
    public static boolean supported(String pkg){return pkg!=null&&APPS.contains(pkg);}
    public static Risk classify(String s){
        if(s==null||s.trim().isEmpty()||s.length()>1500)return Risk.UNSUPPORTED;
        String n=norm(s);
        if(INVISIBLE.matcher(n).find()||SECRET.matcher(n).find()||DIGITS.matcher(n).find())return Risk.SENSITIVE;
        if(SCAM.matcher(n).find())return Risk.SUSPICIOUS;
        return Risk.NORMAL;
    }
    public static boolean eligible(Mode mode,String pkg,boolean group,String sender,String body){
        return mode!=null&&mode!=Mode.OFF&&supported(pkg)&&!group&&sender!=null&&!sender.trim().isEmpty()&&sender.length()<=120&&classify(sender)==Risk.NORMAL&&classify(body)==Risk.NORMAL;
    }
    public static String draft(Mode mode,String body,boolean hindi){
        if(mode==null||mode==Mode.OFF||mode==Mode.MANUAL||classify(body)!=Risk.NORMAL)return "";
        return switch(mode){
            case STUDY -> "I'm studying right now. I'll reply when I'm free.";
            case MEETING -> "I'm in a meeting. I'll reply later.";
            case SLEEP -> "I'm unavailable right now. I'll reply later.";
            default -> "Thanks for your message. I'll get back to you.";
        };
    }
    public static boolean validReply(String s){return s!=null&&s.length()<=500&&classify(s)==Risk.NORMAL;}
}
