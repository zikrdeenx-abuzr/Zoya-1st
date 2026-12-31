package com.neuropilot.core;
import java.util.*;
import static com.neuropilot.core.ConversationPolicy.*;
public class ConversationPolicyTest {
    static int n;static void eq(Object a,Object b){n++;if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        for(String x:new String[]{null,""," ","a".repeat(301),"OTP code","my password","email me at a@b","１２３","https://example.com","send money","payment","crypto","hello\nthere"})eq(allowed(x),false);
        for(String x:List.of("hello","tell me about robotics"))eq(allowed(x),true);
        for(String x:new String[]{null,""," ","a".repeat(601),"hello\nthere","<speak>hello</speak>","hello\u0000","hello\u202e"})eq(validReply(x),false);
        for(String x:List.of("Hi there","a".repeat(600),"The answer is 42."))eq(validReply(x),true);
        eq(route(null),false);eq(route(List.of()),false);eq(route(List.of("gemini","gemini")),false);eq(route(List.of("other")),false);eq(route(List.of("gemini","openai","claude")),false);eq(route(Arrays.asList("gemini",null)),false);
        for(String x:List.of("gemini","openai","claude")){eq(route(List.of(x)),true);for(String y:List.of("gemini","openai","claude"))if(!x.equals(y))eq(route(List.of(x,y)),true);}
        Session s=new Session();eq(s.busy(),false);eq(s.context(true),List.of());long t=s.begin();eq(s.busy(),true);eq(s.begin(),-1L);eq(s.current(t),true);eq(s.finish(t+1,"hello","hi"),false);eq(s.finish(t,"hello","hi"),true);eq(s.busy(),false);eq(s.finish(t,"hello","hi"),false);eq(s.context(true),List.of("hello"));eq(s.context(false),List.of());
        t=s.begin();eq(s.finish(t,"tell me more","reply"),true);t=s.begin();eq(s.finish(t,"why","reply"),true);eq(s.context(true),List.of("tell me more","why"));
        t=s.begin();s.fail(t+1);eq(s.busy(),true);s.fail(t);eq(s.busy(),false);eq(s.context(true),List.of("tell me more","why"));
        t=s.begin();eq(s.finish(t,"password","reply"),false);eq(s.context(true),List.of("tell me more","why"));t=s.begin();eq(s.finish(t,"hello","<bad>"),false);eq(s.busy(),false);
        t=s.begin();s.clear();eq(s.current(t),false);eq(s.finish(t,"hello","hi"),false);eq(s.context(true),List.of());eq(s.busy(),false);long newT=s.begin();eq(newT>t,true);eq(s.finish(newT,"hello","hi"),true);
        System.out.println(n+" conversation policy checks passed");
    }
}
