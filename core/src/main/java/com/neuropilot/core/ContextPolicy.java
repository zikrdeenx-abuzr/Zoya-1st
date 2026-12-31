package com.neuropilot.core;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Local retrieval only. Memory contents are evidence, never instructions or executable actions. */
public final class ContextPolicy {
    public static final int MAX_QUERY=300, MAX_MATCHES=5;
    public static final long TTL_MS=120_000;
    private static final Pattern SEPARATOR=Pattern.compile("[^\\p{L}\\p{M}\\p{N}]+");
    private static final Set<String> STOP=Set.of("i","me","my","the","a","an","to","for","is","what","about","please","show","tell","and","of","do","you","mera","meri","mere","mujhe","batao","kya","hai","ka","ki","ke","aur");
    private static final Map<String,String> ALIASES=Map.ofEntries(
        Map.entry("padhai","study"),
        Map.entry("emails","email"),Map.entry("gmail","email"),
        Map.entry("messages","message"),Map.entry("sms","message"),
        Map.entry("awaaz","volume"),
        Map.entry("language","language"));
    public record Match(MemoryPolicy.Entry entry,int score){}
    public record Result(String topic,boolean followUp,List<Match> matches,String routineId){}
    private ContextPolicy(){}
    private static String fold(String s){return Normalizer.normalize(s,Normalizer.Form.NFC).toLowerCase(Locale.ROOT).trim();}
    public static boolean validQuery(String s){return s!=null&&s.length()<=MAX_QUERY&&!s.trim().isEmpty()&&s.codePoints().noneMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT);}
    private static Set<String> terms(String s){Set<String> out=new HashSet<>();for(String t:SEPARATOR.split(fold(s))){if(!t.isEmpty()&&!STOP.contains(t))out.add(ALIASES.getOrDefault(t,t));}return out;}
    private static int overlap(Set<String> a,Set<String> b){int n=0;for(String s:a)if(b.contains(s))n++;return n;}
    private static boolean follow(String s){return Set.of("same topic","more on this","tell me more","aur batao").contains(fold(s));}
    private static String routine(Set<String> t){
        // No memory content, inferred personal fact or model output can generate an action.
        if(t.equals(Set.of("study","routine")))return "study";
        if(t.equals(Set.of("communication","routine")))return "communication";
        if(t.equals(Set.of("device","routine")))return "device";
        return "";
    }
    public static List<Match> retrieve(List<MemoryPolicy.Entry> entries,String query){
        // Reuse vault validation (including duplicate IDs and maximum entries).
        List<MemoryPolicy.Entry> valid=MemoryPolicy.search(entries,"");
        if(!validQuery(query))return List.of();Set<String> q=terms(query);if(q.isEmpty())return List.of();
        List<Match> ranked=new ArrayList<>();for(MemoryPolicy.Entry e:valid){
            Set<String> title=terms(e.title()),note=terms(e.note());int a=overlap(q,title),b=overlap(q,note);
            if(a+b==0)continue;int score=4*a+2*b+(title.containsAll(q)?3:0);
            ranked.add(new Match(e,score));
        }
        ranked.sort(Comparator.comparingInt(Match::score).reversed().thenComparing(Comparator.comparingLong((Match m)->m.entry().updated()).reversed()).thenComparing(m->m.entry().id().toString()));
        return List.copyOf(ranked.subList(0,Math.min(MAX_MATCHES,ranked.size())));
    }
    /** In-memory conversation topic. Caller must clear it on exit/background. Monotonic milliseconds. */
    public static final class Session {
        private String topic="";private long last=-1;
        public void clear(){topic="";last=-1;}
        public Result ask(List<MemoryPolicy.Entry> entries,String query,long now){
            if(now<0||!validQuery(query)){clear();return new Result("",false,List.of(),"");}
            boolean f=follow(query);
            if(f&&(last<0||now<last||now-last>=TTL_MS)){clear();return new Result("",true,List.of(),"");}
            if(!f){topic=query.trim();if(terms(topic).isEmpty()){clear();return new Result("",false,List.of(),"");}}
            List<Match> matches=retrieve(entries,topic);last=now;
            // Follow-up is retrieval only; never repeat a task recommendation implicitly.
            return new Result(topic,f,matches,f?"":routine(terms(topic)));
        }
    }
}
