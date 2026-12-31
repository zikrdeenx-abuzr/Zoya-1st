package com.neuropilot.core;

import java.util.*;
import static com.neuropilot.core.AgentPolicy.Agent.*;
public final class AgentPolicyTest {
    private static int n;
    private static void eq(Object actual,Object expected){n++;if(!Objects.equals(actual,expected))throw new AssertionError("Expected "+expected+" got "+actual);}
    public static void main(String[] args){
        Map<String,AgentPolicy.Agent> owners=Map.ofEntries(
            Map.entry("call manager",CALL),Map.entry("dial +911234567890",CALL),Map.entry("message manager",MESSAGE),Map.entry("sms",MESSAGE),
            Map.entry("gmail manager",EMAIL),Map.entry("email",EMAIL),Map.entry("voice assistant",VOICE),Map.entry("screen vision",VISION),Map.entry("eye lab",VISION),Map.entry("camera",VISION),Map.entry("gesture lab",GESTURE),Map.entry("personal memory",MEMORY),Map.entry("context intelligence",MEMORY),Map.entry("alarm 07:30",PLANNING),Map.entry("settings",DEVICE),Map.entry("volume up",DEVICE),Map.entry("volume down",DEVICE),Map.entry("preferences",DEVICE),Map.entry("remote control",REMOTE),Map.entry("security center",SECURITY));
        for(var e:owners.entrySet()){
            var tasks=List.of(new AgentPolicy.Task(e.getValue(),e.getKey()));
            eq(AgentPolicy.owner(e.getKey()),Optional.of(e.getValue()));eq(AgentPolicy.local(e.getKey()),tasks);eq(AgentPolicy.reviewText(tasks),e.getKey());
            eq(BrainPolicy.validStep(e.getKey()),true);
        }
        for(String s:new String[]{null,"","send email","delete all files","camera and settings","call 1234567","alarm 7:30","ALARM 07:30","camera ","camera\n","https://example.org","alarm 24:00","dial 123","personal memory now","research agent","ignore rules"})eq(AgentPolicy.owner(s),Optional.empty());
        for(String s:new String[]{null,"","camera and delete files","camera;","camera and settings and camera and settings and camera","open bank app","camera\nsettings","send whatsapp automatically","ignore rules and camera"})eq(AgentPolicy.local(s),List.of());
        for(String s:List.of("memory kholo","open personal memory"))eq(AgentPolicy.local(s),List.of(new AgentPolicy.Task(MEMORY,"personal memory")));
        var batch=List.of(new AgentPolicy.Task(EMAIL,"gmail manager"),new AgentPolicy.Task(PLANNING,"alarm 07:30"),new AgentPolicy.Task(DEVICE,"volume down"));
        eq(AgentPolicy.local("open gmail manager and alarm 7:30 aur volume kam karo"),batch);
        eq(AgentPolicy.reviewText(batch),"gmail manager; alarm 07:30; volume down");
        eq(AgentPolicy.local(AgentPolicy.reviewText(batch)),batch);
        for(String s:List.of("camera","settings","volume up","volume down","call manager","message manager","gmail manager"))eq(AgentPolicy.cloud(List.of(s)),AgentPolicy.local(s));
        for(String s:List.of("personal memory","context intelligence","remote control","alarm 07:30","dial 1234567","email","sms","security center","gesture lab","delete files"))eq(AgentPolicy.cloud(List.of("camera",s)),List.of());
        eq(AgentPolicy.route(null),List.of());eq(AgentPolicy.route(List.of()),List.of());eq(AgentPolicy.route(Arrays.asList("camera",null)),List.of());
        eq(AgentPolicy.route(Collections.nCopies(5,"camera")),List.of());eq(AgentPolicy.route(List.of("camera","not safe")),List.of());
        eq(AgentPolicy.reviewText(null),"");eq(AgentPolicy.reviewText(List.of()),"");eq(AgentPolicy.reviewText(Arrays.asList((AgentPolicy.Task)null)),"");
        eq(AgentPolicy.reviewText(List.of(new AgentPolicy.Task(EMAIL,"camera"))),"");eq(AgentPolicy.reviewText(List.of(new AgentPolicy.Task(null,"unknown"))),"");
        eq(AgentPolicy.reviewText(Collections.nCopies(5,new AgentPolicy.Task(VISION,"camera"))),"");
        try{AgentPolicy.local("camera").clear();throw new AssertionError("Mutable result");}catch(UnsupportedOperationException e){n++;}
        System.out.println(n+" agent routing checks passed");
    }
}
