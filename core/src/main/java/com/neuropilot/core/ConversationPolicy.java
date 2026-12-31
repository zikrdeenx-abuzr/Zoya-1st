package com.neuropilot.core;
import java.util.*;

/** In-memory, explicit cloud text conversation. No actions, stored memory or audio. */
public final class ConversationPolicy {
    private ConversationPolicy(){}
    public static final int MAX_HISTORY=2, MAX_REPLY=600;
    public static boolean allowed(String s){return BrainPolicy.cloudAllowed(s)&&!s.matches("(?is).*\\b(?:payment|send money|crypto)\\b.*");}
    public static boolean validReply(String s){return s!=null&&!s.trim().isEmpty()&&s.length()<=MAX_REPLY&&!s.matches("(?s).*[\\p{Cc}\\p{Cf}\\p{Cs}<>].*");}
    public static boolean route(List<String> p){return p!=null&&p.size()>=1&&p.size()<=2&&p.stream().allMatch(x->x!=null&&Set.of("gemini","openai","claude").contains(x))&&new HashSet<>(p).size()==p.size();}
    public static final class Session {
        private final ArrayDeque<String> history=new ArrayDeque<>();
        private long generation;private boolean busy;
        public List<String> context(boolean include){return include?List.copyOf(history):List.of();}
        public long begin(){if(busy)return -1;busy=true;return ++generation;}
        public boolean current(long t){return busy&&t==generation;}
        public boolean busy(){return busy;}
        public boolean finish(long t,String question,String reply){if(!current(t))return false;busy=false;generation++;if(!allowed(question)||!validReply(reply))return false;history.addLast(question);while(history.size()>MAX_HISTORY)history.removeFirst();return true;}
        public void fail(long t){if(current(t)){busy=false;generation++;}}
        public void clear(){busy=false;generation++;history.clear();}
    }
}
