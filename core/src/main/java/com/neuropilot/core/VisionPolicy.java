package com.neuropilot.core;

import java.util.*;
/** Bounded, display-only computer vision results. No action or network interface. */
public final class VisionPolicy {
    public static final long SESSION_MS=90_000, FRAME_INTERVAL_MS=900, RESULT_MAX_AGE_MS=3_000;
    public static final int MAX_TEXT=12_000, MAX_LABELS=5, MAX_SIDE=2400;
    public static final double MIN_CONFIDENCE=.65;
    public record Size(int width,int height){}
    public record Label(String text,double confidence){}
    private VisionPolicy(){}
    public static Size decodeSize(int w,int h){
        if(!IntegrationPolicy.validImageSize(w,h))throw new IllegalArgumentException("Unsupported image size");
        double scale=Math.min(1.0,(double)MAX_SIDE/Math.max(w,h));
        return new Size(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)));
    }
    public static boolean active(boolean visible,boolean allowed,long start,long now){return visible&&allowed&&start>=0&&now>=start&&now-start<SESSION_MS;}
    public static boolean frameDue(long last,long now){return now>=0&&(last==-1||(last>=0&&now>=last&&now-last>=FRAME_INTERVAL_MS));}
    public static boolean fresh(long frame,long now){return frame>=0&&now>=frame&&now-frame<=RESULT_MAX_AGE_MS;}
    public static String cleanText(String text){
        if(text==null)return "";
        StringBuilder b=new StringBuilder();int count=0;
        for(int i=0;i<text.length()&&count<MAX_TEXT;){int c=text.codePointAt(i);i+=Character.charCount(c);int type=Character.getType(c);
            if(c=='\n'||c=='\t'||(type!=Character.CONTROL&&type!=Character.FORMAT&&type!=Character.SURROGATE)){b.appendCodePoint(c);count++;}}
        return b.toString().trim();
    }
    public static String combined(String latin,String devanagari){
        String a=cleanText(latin),b=cleanText(devanagari);
        if(a.isEmpty())return b;if(b.isEmpty()||a.equals(b))return a;
        // Give each recognizer equal space; explicitly separate independent results.
        return "Latin / English:\n"+limit(a,5900)+"\n\nDevanagari / Hindi:\n"+limit(b,5900);
    }
    private static String limit(String s,int n){return s.substring(0,s.offsetByCodePoints(0,Math.min(n,s.codePointCount(0,s.length()))));}
    public static List<Label> labels(List<Label> input){
        if(input==null)return List.of();Map<String,Label> best=new HashMap<>();
        for(Label l:input){if(l==null||!Double.isFinite(l.confidence)||l.confidence<MIN_CONFIDENCE||l.confidence>1)continue;
            String text=cleanText(l.text).replaceAll("\\s+"," ");if(text.isEmpty()||text.codePointCount(0,text.length())>80)continue;
            String key=text.toLowerCase(Locale.ROOT);Label candidate=new Label(text,l.confidence);Label old=best.get(key);
            if(old==null||candidate.confidence>old.confidence||(candidate.confidence==old.confidence&&text.compareTo(old.text)<0))best.put(key,candidate);
        }
        return best.values().stream().sorted(Comparator.comparingDouble(Label::confidence).reversed().thenComparing(Label::text)).limit(MAX_LABELS).collect(java.util.stream.Collectors.toUnmodifiableList());
    }
}
