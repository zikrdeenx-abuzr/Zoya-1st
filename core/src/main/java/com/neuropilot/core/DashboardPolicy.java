package com.neuropilot.core;

import java.util.*;
import java.text.Normalizer;

/** Immutable navigation catalog; searches never execute commands. */
public final class DashboardPolicy {
    private DashboardPolicy() {}
    public enum Theme { SYSTEM, LIGHT, DARK }
    public enum Group { INTELLIGENCE, COMMUNICATION, VISION, AUTOMATION, PRIVACY }
    public enum Module {
        BRAIN(Group.INTELLIGENCE,"AI Brain","Offline and approved cloud planning","ai command planner gemini gpt claude"),
        VOICE(Group.INTELLIGENCE,"Voice Assistant","Talk and listen · reviewed cloud text","speech mic voice bol"),
        AGENTS(Group.INTELLIGENCE,"Agent Orchestrator","Preview specialist routes","agent routing"),
        CONTEXT(Group.INTELLIGENCE,"Context Intelligence","Search relevant local memories","context search memory"),
        SECRETARY(Group.COMMUNICATION,"Digital Secretary","Tasks, reminders and reviewed replies","deadline calendar task"),
        CALLS(Group.COMMUNICATION,"Smart Calls","Call screening settings","phone dial call"),
        MESSAGES(Group.COMMUNICATION,"Smart Messages","Review supported notification replies","sms whatsapp message"),
        GMAIL(Group.COMMUNICATION,"Gmail Manager","Read inbox and create drafts","mail email gmail"),
        FUSION(Group.VISION,"Multimodal Fusion","Voice with hand or eye confirmation","fusion sensor"),
        HAND(Group.VISION,"Hand & Finger Lab","Camera-based local gesture practice","hand finger gesture"),
        EYE(Group.VISION,"Eye & Head Lab","Calibrated local gaze practice","eye head blink"),
        SCREEN(Group.VISION,"Screen Vision","Read text from a selected screenshot","ocr screen image"),
        REMOTE(Group.VISION,"Secure Remote","Temporary pairing and reviewed requests","laptop remote pairing"),
        ROUTINES(Group.AUTOMATION,"Automation Builder","Custom routines and review windows","automation trigger schedule routine"),
        MEMORY(Group.PRIVACY,"Personal Memory","Encrypted local notes and preferences","memory vault"),
        PREFERENCES(Group.PRIVACY,"Preferences","Speech language and voice style","settings language voice"),
        SECURITY(Group.PRIVACY,"Security Center","Pause, permissions and audit history","security privacy lock audit"),
        DIAGNOSTICS(Group.PRIVACY,"System Diagnostics","Check local prerequisites","health readiness troubleshooting");
        private final Group group; private final String title, description, keywords;
        Module(Group group,String title,String description,String keywords){this.group=group;this.title=title;this.description=description;this.keywords=keywords;}
        public Group group(){return group;} public String title(){return title;} public String description(){return description;}
    }
    public static Theme theme(String raw){if(raw==null)return Theme.SYSTEM;try{return Theme.valueOf(raw);}catch(IllegalArgumentException e){return Theme.SYSTEM;}}
    public static boolean dark(Theme theme,boolean systemDark){return theme==Theme.DARK||(theme!=Theme.LIGHT&&systemDark);}
    private static String normalize(String value){return Normalizer.normalize(value,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).trim();}
    public static List<Module> search(String raw){
        if(raw!=null&&raw.length()>100)return List.of();
        String query=normalize(raw==null?"":raw);
        if(query.isEmpty())return List.of(Module.values());
        String[] tokens=query.split("\\s+");
        if(tokens.length>12)return List.of();
        List<Module> result=new ArrayList<>();
        for(Module m:Module.values()){
            String hay=normalize(m.title+" "+m.description+" "+m.keywords);
            if(Arrays.stream(tokens).allMatch(hay::contains))result.add(m);
        }
        return List.copyOf(result);
    }
}
