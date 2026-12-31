package com.neuropilot.core;
import java.util.Set;
import static com.neuropilot.core.CallPolicy.Mode.*;
import static com.neuropilot.core.CallPolicy.Action.*;
public class CallPolicyTest {
    static int checks;
    static void eq(Object actual,Object expected){checks++;if(!java.util.Objects.equals(actual,expected))throw new AssertionError(actual+" != "+expected);}
    public static void main(String[] args){
        String a="+919876543210", b="+919999999999", c="+918888888888";
        Set<String> p=Set.of(a), blocked=Set.of(b,a);
        eq(CallPolicy.number("+91 (98765) 43210"),a);
        eq(CallPolicy.number(null),""); eq(CallPolicy.number("*123#"),"");eq(CallPolicy.number("112"),"");eq(CallPolicy.number("+1234567890123456"),"");
        eq(CallPolicy.numbers(a+"\n"+b+","+a),Set.of(a,b));eq(CallPolicy.numbers("  "),Set.of());
        try{CallPolicy.numbers(a+"\nINVALID");throw new AssertionError("Accepted invalid list");}catch(IllegalArgumentException e){checks++;}
        for(CallPolicy.Mode mode:CallPolicy.Mode.values()){
            eq(CallPolicy.decide(mode,a,p,blocked,true),RING);
            eq(CallPolicy.decide(mode,null,p,blocked,true),RING);
            eq(CallPolicy.decide(mode,"112",p,blocked,true),RING);
        }
        eq(CallPolicy.decide(OFF,b,p,blocked,true),RING);
        eq(CallPolicy.decide(PERSONAL,b,p,blocked,false),RING);
        eq(CallPolicy.decide(PERSONAL,b,p,blocked,true),REJECT);
        for(CallPolicy.Mode mode:new CallPolicy.Mode[]{STUDY,MEETING,SLEEP}){
            eq(CallPolicy.decide(mode,b,p,blocked,true),REJECT);
            eq(CallPolicy.decide(mode,b,p,blocked,false),SILENCE);
            eq(CallPolicy.decide(mode,c,p,blocked,true),SILENCE);
        }
        eq(CallPolicy.decide(STUDY,"9876543210",p,blocked,true),SILENCE);
        eq(CallPolicy.decide(null,b,p,blocked,true),RING);
        eq(CallPolicy.decide(STUDY,b,null,blocked,true),RING);
        eq(CallPolicy.decide(STUDY,b,p,null,true),RING);
        for(String text:new String[]{"study mode for 30 minutes","study 30 min"})
            eq(CallFocus.parse(text),new CallFocus.Request(STUDY,30));
        for(String text:new String[]{"ek ghanta meeting mode lagao","meeting for 1 hour"})
            eq(CallFocus.parse(text),new CallFocus.Request(MEETING,60));
        for(String bad:new String[]{null,"meeting","sleep forever","meeting 0 minutes","study 721 minutes","study 30 minutes and block everyone","unlock phone","not study for 1 hour"})
            eq(CallFocus.parse(bad),null);
        eq(CallFocus.parse("sleep 12 hours"),new CallFocus.Request(SLEEP,720));
        eq(CallFocus.remaining(10,1,2,2,10),60000L);
        eq(CallFocus.remaining(10,1,2,2,60009),1L);
        eq(CallFocus.remaining(10,1,2,2,60010),0L);
        eq(CallFocus.remaining(10,1,2,3,11),0L);
        eq(CallFocus.remaining(10,1,-1,-1,11),0L);
        eq(CallFocus.remaining(10,1,2,2,9),0L);
        System.out.println(checks+" call policy checks passed");
    }
}
