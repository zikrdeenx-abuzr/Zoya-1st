package com.neuropilot.core;
import java.util.*;
import static com.neuropilot.core.DashboardPolicy.*;
import com.neuropilot.core.DashboardPolicy.Module;
public final class DashboardPolicyTest {
 private static int count;private static void check(boolean b){if(!b)throw new AssertionError("Dashboard check "+count);count++;}
 public static void main(String[] args){
    check(search(null).size()==18);check(search("   ").size()==18);check(search("no such feature xyz").isEmpty());check(search("x".repeat(101)).isEmpty());check(search("a ".repeat(13)).isEmpty());
    check(search("ＧＭＡＩＬ").contains(Module.GMAIL));check(search("WhatsApp").equals(List.of(Module.MESSAGES)));check(search("  hand gesture ").contains(Module.HAND));check(search("blink").equals(List.of(Module.EYE)));check(search("vault").contains(Module.MEMORY));check(search("security xyz").isEmpty());
    for(Module m:Module.values()){check(search(m.title()).contains(m));check(!m.description().isBlank());check(m.group()!=null);}
    for(Theme t:Theme.values()){check(theme(t.name())==t);for(boolean sys:new boolean[]{false,true})check(dark(t,sys)==(t==Theme.DARK||t==Theme.SYSTEM&&sys));}
    check(theme(null)==Theme.SYSTEM);check(theme("invalid")==Theme.SYSTEM);check(dark(null,true));check(!dark(null,false));
    try{search("").clear();throw new AssertionError();}catch(UnsupportedOperationException e){count++;}
    System.out.println("DashboardPolicy: "+count+" checks passed");
 }
}
