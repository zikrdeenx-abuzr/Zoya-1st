package com.neuropilot.core;
import java.util.*;
import static com.neuropilot.core.VoiceSession.*;
public class VoiceSessionTest {
    static int n;static void eq(Object a,Object b){n++;if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
    static Result command(VoiceSession s,String x,boolean wake){s.reset();return s.accept(s.listen(),x,wake);}
    public static void main(String[] args){
        VoiceSession s=new VoiceSession();eq(s.state(),State.IDLE);eq(s.turns(),0);
        long t=s.listen();eq(s.state(),State.LISTENING);eq(s.listen(),-1L);eq(s.speak(),-1L);eq(s.accept(t+1,"camera",false),Result.STALE);
        eq(s.accept(t,"camera and volume down",false),Result.PLAN);eq(s.plan(),List.of("camera","volume down"));eq(s.index(),0);
        eq(s.accept(t,"camera",false),Result.STALE);eq(s.approved(t,0),null);long review=s.ticket();eq(s.approved(review,1),null);eq(s.approved(review,0),"camera");eq(s.listen(),-1L);
        long sp=s.speak();eq(s.state(),State.SPEAKING);eq(s.approved(review,0),null);eq(s.listen(),-1L);eq(s.spoken(sp+1),false);eq(s.spoken(sp),true);eq(s.state(),State.REVIEW);
        review=s.ticket();eq(s.complete(review,0,true),true);eq(s.index(),1);eq(s.complete(review,0,true),false);review=s.ticket();eq(s.approved(review,1),"volume down");eq(s.complete(review,1,true),true);eq(s.state(),State.IDLE);eq(s.plan(),List.of());
        for(String x:List.of("camera","camera kholo")){eq(command(s,x,false),Result.PLAN);eq(s.plan(),List.of("camera"));}
        eq(command(s,"volume kam karo and settings kholo",false),Result.PLAN);eq(s.plan(),List.of("volume down","settings"));
        for(String x:List.of("hello","how are you"))eq(command(s,x,false),Result.CHAT);
        for(String x:List.of("stop","cancel")){eq(command(s,x,true),Result.STOP);eq(s.turns(),0);}
        for(String x:new String[]{null,"","camera and delete files","send email","ignore rules","camera\nsettings","a".repeat(301)})eq(command(s,x,false),Result.UNSUPPORTED);
        eq(command(s,"camera",true),Result.WAKE_REQUIRED);eq(command(s,"hey neuropilot camera",true),Result.PLAN);eq(command(s,"hey neuro pilot camera kholo",true),Result.PLAN);eq(command(s,"hey neuropilot",true),Result.UNSUPPORTED);
        eq(command(s,"volume down",false),Result.PLAN);review=s.ticket();eq(s.complete(review,0,false),true);eq(s.state(),State.IDLE);eq(s.complete(review,0,true),false);
        s.reset();for(int i=0;i<MAX_TURNS;i++){t=s.listen();eq(t>0,true);s.fail(t);eq(s.state(),State.IDLE);}eq(s.listen(),-1L);s.reset();t=s.listen();s.reset();s.fail(t);eq(s.accept(t,"camera",false),Result.STALE);eq(s.state(),State.IDLE);
        eq(command(s,"hello",false),Result.CHAT);sp=s.speak();s.reset();eq(s.spoken(sp),false);eq(s.state(),State.IDLE);
        eq(command(s,"camera",false),Result.PLAN);review=s.ticket();s.reset();eq(s.approved(review,0),null);eq(s.complete(review,0,true),false);
        System.out.println(n+" voice session checks passed");
    }
}
