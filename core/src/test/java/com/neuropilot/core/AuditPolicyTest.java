package com.neuropilot.core;
import java.util.*;
import static com.neuropilot.core.AuditPolicy.*;
public final class AuditPolicyTest {
 private static int count;private static void check(boolean b){if(!b)throw new AssertionError("Audit check "+count);count++;}
 private static void invalid(String raw){try{decode(raw);throw new AssertionError("accepted invalid audit");}catch(IllegalArgumentException e){count++;}}
 public static void main(String[] args){
    List<Entry> entries=List.of();check(decode(encode(entries)).equals(entries));
    for(Event e:Event.values()){Entry x=new Entry(123,e);check(decode(encode(List.of(x))).equals(List.of(x)));}
    for(int i=1;i<=100;i++){entries=append(entries,new Entry(i,Event.BRAIN_DISPATCHED));check(entries.size()==Math.min(i,LIMIT));check(entries.get(0).time()==Math.max(1,i-LIMIT+1));check(decode(encode(entries)).equals(entries));}
    for(String raw:new String[]{null,"","v2\n","v1","v1\n1,BAD\n","v1\n0,PAUSE_SAVED\n","v1\n-1,PAUSE_SAVED\n","v1\n1,PAUSE_SAVED,secret\n","v1\nabc,PAUSE_SAVED\n","v1\n9999999999999999999,PAUSE_SAVED\n","v1\n"+"1,PAUSE_SAVED\n".repeat(65),"v1\n"+"x".repeat(9000)+"\n"})invalid(raw);
    try{entries.clear();throw new AssertionError();}catch(UnsupportedOperationException e){count++;}
    try{encode(Collections.nCopies(65,new Entry(1,Event.PAUSE_SAVED)));throw new AssertionError();}catch(IllegalArgumentException e){count++;}
    try{new Entry(1,null);throw new AssertionError();}catch(IllegalArgumentException e){count++;}
    System.out.println("AuditPolicy: "+count+" checks passed");
 }
}
