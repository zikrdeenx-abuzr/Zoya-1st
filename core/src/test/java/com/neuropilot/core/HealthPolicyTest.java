package com.neuropilot.core;
import java.util.*;
import static com.neuropilot.core.HealthPolicy.*;
public final class HealthPolicyTest {
    private static int count;
    static void check(boolean b) { if(!b) throw new AssertionError("Health check "+count); count++; }
    static Snapshot snapshot(Signal s,long bytes){return new Snapshot(s,s,s,s,s,s,s,s,s,s,bytes,s);}
    public static void main(String[] args) {
        for(boolean paused:new boolean[]{true,false}) for(boolean unlocked:new boolean[]{true,false}) check(actionAllowed(paused,unlocked)==(!paused&&unlocked));
        for(Signal s:Signal.values()) for(long bytes:new long[]{-1,0,64L*1024*1024-1,64L*1024*1024,Long.MAX_VALUE}) {
            Snapshot snap=snapshot(s,bytes); var rs=evaluate(snap);
            check(rs.size()==Check.values().length); check(rs.stream().map(Result::check).distinct().count()==rs.size());
            check(rs.get(0).state()==(s==Signal.YES?State.BLOCKED:s==Signal.NO?State.READY:State.UNKNOWN));
            check(rs.get(1).state()==(s==Signal.YES?State.READY:s==Signal.NO?State.BLOCKED:State.UNKNOWN));
            check(rs.get(5).state()==(s==Signal.YES?State.READY:s==Signal.NO?State.BLOCKED:State.UNKNOWN));
            check(rs.get(10).state()==(bytes<0?State.UNKNOWN:bytes<64L*1024*1024?State.ATTENTION:State.READY));
            check(rs.get(11).state()==(s==Signal.YES?State.ATTENTION:s==Signal.NO?State.READY:State.UNKNOWN));
            check(rs.get(12).state()==State.UNKNOWN && rs.get(13).state()==State.UNKNOWN);
            check(report(snap).contains("not an end-to-end test")); check(report(snap).equals(report(snap)));
            try{rs.clear();throw new AssertionError();}catch(UnsupportedOperationException e){count++;}
        }
        try{evaluate(null);throw new AssertionError();}catch(IllegalArgumentException e){count++;}
        System.out.println("HealthPolicy: "+count+" checks passed");
    }
}
