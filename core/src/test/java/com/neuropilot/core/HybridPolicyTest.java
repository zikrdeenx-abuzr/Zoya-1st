package com.neuropilot.core;

import java.util.List;
import static com.neuropilot.core.HybridPolicy.*;

public final class HybridPolicyTest {
    private static int checks;
    private static void check(boolean condition){checks++;if(!condition)throw new AssertionError("hybrid assertion "+checks);}
    public static void main(String[] args){
        check(labels().length==12);check(chatLabels().length==labels().length);check(chatLabels()[0].equals("Auto chat · Gemini only"));check(chatLabels()[3].equals(labels()[3]));check(modeAt(-1)==null);check(modeAt(12)==null);
        for(int i=0;i<labels().length;i++){
            Mode mode=modeAt(i);check(mode.label.equals(labels()[i]));
            check(plan(null,mode).destination()==Destination.BLOCKED);
            check(plan("my OTP is 123456",mode).destination()==Destination.BLOCKED);
            check(chat("my password",mode).destination()==Destination.BLOCKED);
            Decision d=chat("Tell me about robotics",mode);
            check(d.destination()==Destination.CLOUD_REVIEW);
            check(d.providers().equals(mode.providers()));check(d.steps().isEmpty());
            for(String text:List.of("camera","camera kholo aur volume kam karo","personal memory")){
                Decision p=plan(text,mode);
                if(i<3){check(p.destination()==Destination.LOCAL);check(!p.steps().isEmpty());check(p.providers().isEmpty());}
                else {check(p.destination()==Destination.CLOUD_REVIEW);check(p.providers().equals(mode.providers()));check(p.steps().isEmpty());}
            }
            Decision unknown=plan("do something unusual",mode);check(unknown.destination()==Destination.CLOUD_REVIEW);check(unknown.providers().equals(mode.providers()));
        }
        check(plan("camera and nonsense",Mode.AUTO_GEMINI).steps().isEmpty());
        check(plan("camera and nonsense",Mode.AUTO_GEMINI).destination()==Destination.CLOUD_REVIEW);
        check(plan("camera",null).destination()==Destination.BLOCKED);
        check(chat("hello",null).destination()==Destination.BLOCKED);
        check(plan("camera",Mode.AUTO_GEMINI).steps().equals(List.of("camera")));
        check(plan("camera kholo aur volume kam karo",Mode.AUTO_GEMINI).steps().equals(List.of("camera","volume down")));
        check(plan("camera and call 1234567890",Mode.AUTO_GEMINI).providers().isEmpty());
        check(plan("camera and secret",Mode.AUTO_GEMINI).destination()==Destination.BLOCKED);
        check(chat("camera",Mode.AUTO_GEMINI).steps().isEmpty());
        check(chat("camera",Mode.AUTO_GEMINI).providers().equals(List.of("gemini")));
        check(plan("unknown",Mode.AUTO_GPT).providers().equals(List.of("gemini","openai")));
        check(plan("unknown",Mode.AUTO_CLAUDE).providers().equals(List.of("gemini","claude")));
        System.out.println("HybridPolicyTest: "+checks+" checks passed");
    }
}
