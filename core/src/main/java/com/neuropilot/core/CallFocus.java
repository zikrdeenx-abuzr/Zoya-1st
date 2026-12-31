package com.neuropilot.core;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.*;

/** Strict single-rule grammar. Unsupported qualifiers invalidate the whole request. */
public final class CallFocus {
    private CallFocus() {}
    public record Request(CallPolicy.Mode mode,int minutes) {
        public Request {
            if ((mode!=CallPolicy.Mode.STUDY && mode!=CallPolicy.Mode.MEETING && mode!=CallPolicy.Mode.SLEEP)
                    || minutes<1 || minutes>720) throw new IllegalArgumentException("Invalid focus rule");
        }
    }
    private static final Pattern RULE=Pattern.compile("(study|meeting|sleep)(?: mode)? (?:for )?([0-9]{1,3}) (minutes?|hours?)(?: ke liye)?(?: lagao)?");
    private static final Pattern REVERSED=Pattern.compile("(?:agle )?([0-9]{1,3}) (minutes?|hours?)(?: ke liye)? (study|meeting|sleep)(?: mode)?(?: lagao)?");
    public static Request parse(String raw){
        if(raw==null || raw.length()>140)return null;
        String s=Normalizer.normalize(raw,Normalizer.Form.NFKC).strip().toLowerCase(Locale.ROOT)
                .replaceAll("ghant[ae]","hour").replaceAll("mins?\\b","minute")
                .replaceAll("\\b(?:ek|one)\\b","1").replaceAll("\\s+"," ");
        StringBuilder digits=new StringBuilder();
        s.codePoints().forEach(cp->{int n=Character.digit(cp,10);if(n>=0)digits.append(n);else digits.appendCodePoint(cp);});
        Matcher m=RULE.matcher(digits);
        boolean forward=m.matches();
        if(!forward){m=REVERSED.matcher(digits);if(!m.matches())return null;}
        String mode=m.group(forward?1:3);
        int count=Integer.parseInt(m.group(forward?2:1));
        int minutes=count*(m.group(forward?3:2).startsWith("hour")?60:1);
        return minutes<1||minutes>720?null:new Request(CallPolicy.Mode.valueOf(mode.toUpperCase(Locale.ROOT)),minutes);
    }
    public static long remaining(long start,int minutes,int boot,int currentBoot,long now) {
        if(boot<0 || currentBoot!=boot || start<0 || now<start || minutes<1 || minutes>720)return 0;
        return Math.max(0,minutes*60000L-(now-start));
    }
}
