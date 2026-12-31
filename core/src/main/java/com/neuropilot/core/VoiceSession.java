package com.neuropilot.core;
import java.util.*;
import java.text.Normalizer;

/** Foreground only, one recognition turn and one reviewed action at a time. */
public final class VoiceSession {
    public enum State { IDLE, LISTENING, REVIEW, SPEAKING }
    public enum Result { PLAN, CHAT, UNSUPPORTED, WAKE_REQUIRED, STOP, STALE }
    public static final int MAX_TURNS=5;
    private State state=State.IDLE;
    private long ticket;
    private int turns,index;
    private List<String> plan=List.of();
    public State state(){return state;}
    public long ticket(){return ticket;}
    public int turns(){return turns;}
    public List<String> plan(){return plan;}
    public int index(){return index;}
    public boolean current(long t,State expected){return ticket==t&&state==expected;}
    public void reset(){ticket++;state=State.IDLE;turns=0;index=0;plan=List.of();}
    public long listen(){if(state!=State.IDLE||turns>=MAX_TURNS)return -1;turns++;state=State.LISTENING;return ++ticket;}
    public void fail(long t){if(current(t,State.LISTENING)){ticket++;state=State.IDLE;}}
    public Result accept(long t,String raw,boolean requireWake){
        if(!current(t,State.LISTENING))return Result.STALE;
        state=State.IDLE;ticket++;plan=List.of();index=0;
        if(!BrainPolicy.validInput(raw))return Result.UNSUPPORTED;
        String s=Normalizer.normalize(raw,Normalizer.Form.NFKC).trim().toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");
        if(Set.of("stop","cancel").contains(s)){reset();return Result.STOP;}
        if(requireWake){
            String stripped=s.replaceFirst("^(?:hey neuropilot|hey neuro pilot)(?:[, ]+|$)","").trim();
            if(stripped.equals(s))return Result.WAKE_REQUIRED;s=stripped;
        }
        if(Set.of("hello","hi","hey","how are you").contains(s))return Result.CHAT;
        plan=BrainPolicy.localPlan(s);
        if(plan.isEmpty())return Result.UNSUPPORTED;
        state=State.REVIEW;return Result.PLAN;
    }
    /** The UI must capture this ticket and step in a separate confirmation dialog. */
    public String approved(long t,int step){return current(t,State.REVIEW)&&step==index&&index<plan.size()?plan.get(index):null;}
    public boolean complete(long t,int step,boolean dispatched){
        if(approved(t,step)==null)return false;
        ticket++;
        if(!dispatched||++index>=plan.size()){state=State.IDLE;plan=List.of();index=0;}
        return true;
    }
    public long speak(){if(state!=State.IDLE&&state!=State.REVIEW)return -1;stateBeforeSpeech=state;state=State.SPEAKING;return ++ticket;}
    private State stateBeforeSpeech=State.IDLE;
    public boolean spoken(long t){if(!current(t,State.SPEAKING))return false;ticket++;state=stateBeforeSpeech;return true;}
}
