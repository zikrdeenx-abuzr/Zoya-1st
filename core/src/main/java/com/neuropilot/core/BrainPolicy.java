package com.neuropilot.core;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Plans are proposals only; the Android UI must confirm each action independently. */
public final class BrainPolicy {
    private BrainPolicy() {}
    public static final int MAX_STEPS=4;
    public static final int MAX_INPUT=300;
    private static final Set<String> CLOUD=Set.of("camera","settings","volume up","volume down","call manager","message manager","gmail manager");
    private static final Pattern SPLIT=Pattern.compile("\\s*(?:;|\\b(?:and then|then|and)\\b|\\baur\\b|\\bphir\\b)\\s*",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    private static final Pattern PRIVATE=Pattern.compile("[\\p{Nd}@]|https?://|www\\.|\\b(?:otp|password|passcode|pin|token|secret|api[ -]?key|bank|cvv|upi|email address)\\b",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    private static final Map<String,String> ALIASES=Map.ofEntries(
        Map.entry("open the camera","camera"),Map.entry("camera kholo","camera"),
        Map.entry("open phone settings","settings"),Map.entry("settings kholo","settings"),
        Map.entry("lower volume","volume down"),Map.entry("turn down the volume","volume down"),Map.entry("volume kam karo","volume down"),
        Map.entry("raise volume","volume up"),Map.entry("turn up the volume","volume up"),Map.entry("volume badhao","volume up"),
        Map.entry("open gmail manager","gmail manager"),Map.entry("gmail manager kholo","gmail manager"),
        Map.entry("open personal memory","personal memory"),Map.entry("memory kholo","personal memory"),
        Map.entry("open digital secretary","digital secretary"),Map.entry("secretary kholo","digital secretary"),Map.entry("open context intelligence","context intelligence"),Map.entry("open voice assistant","voice assistant"),Map.entry("open security center","security center"),
        Map.entry("open call manager","call manager"),Map.entry("open message manager","message manager"));
    private static String normalize(String s){return Normalizer.normalize(s,Normalizer.Form.NFKC).trim().toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");}
    public static boolean validInput(String s){return s!=null&&!s.trim().isEmpty()&&s.length()<=MAX_INPUT&&!Pattern.compile("[\\p{Cc}\\p{Cf}]").matcher(s).find();}
    public static boolean cloudAllowed(String s){return validInput(s)&&!PRIVATE.matcher(normalize(s)).find()&&MessagePolicy.classify(s)==MessagePolicy.Risk.NORMAL;}
    /** Exact cloud allowlist: never accept arbitrary URIs, numbers, messages or intents. */
    public static List<String> validateCloud(List<String> items){
        if(items==null||items.isEmpty()||items.size()>MAX_STEPS)return List.of();
        for(String item:items)if(item==null||!CLOUD.contains(item))return List.of();
        return List.copyOf(items);
    }
    public static boolean validStep(String step){return step!=null&&(CLOUD.contains(step)||IntegrationPolicy.localModule(step)||Commands.parse(step).kind()!=Commands.Kind.UNKNOWN)&&step.length()<=MAX_INPUT;}
    public static List<String> localPlan(String input){
        if(!validInput(input))return List.of();
        String s=normalize(input);String[] pieces=SPLIT.split(s,-1);if(pieces.length>MAX_STEPS)return List.of();
        List<String> result=new ArrayList<>();
        for(String piece:pieces){String p=piece.trim().replaceFirst("^(?:please |plz )", "").replaceFirst("(?: please)$", "").replaceFirst("[.!]$", "").trim();
            p=ALIASES.getOrDefault(p,p);
            if(CLOUD.contains(p)||IntegrationPolicy.localModule(p)){result.add(p);continue;}
            Commands.Command c=Commands.parse(p);
            String canonical=switch(c.kind()){
                case CAMERA -> "camera";case SETTINGS -> "settings";case VOLUME_UP -> "volume up";case VOLUME_DOWN -> "volume down";
                case DIAL -> "dial "+c.argument();case ALARM -> String.format(Locale.ROOT,"alarm %02d:%02d",c.hour(),c.minute());
                case SMS_DRAFT -> "sms";case EMAIL_DRAFT -> "email";default -> null;};
            if(canonical==null)return List.of();result.add(canonical);
        }
        return List.copyOf(result);
    }
}
