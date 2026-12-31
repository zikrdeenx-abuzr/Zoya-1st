package com.neuropilot.core;

import java.util.*;

/** Explicit reply-style presets; private memories remain local evidence, not instructions. */
public final class PersonalizationPolicy {
    private PersonalizationPolicy() {}
    public enum Style {
        BALANCED("balanced", "Balanced"), CONCISE("concise", "Concise"),
        FRIENDLY("friendly", "Friendly"), PROFESSIONAL("professional", "Professional"),
        TUTOR("tutor", "Simple teaching style");
        public final String id, label;
        Style(String id,String label){this.id=id;this.label=label;}
    }
    public static Style parse(String id){
        for(Style s:Style.values())if(s.id.equals(id))return s;
        throw new IllegalArgumentException("Unknown reply style");
    }
    public static Style at(int position){return position>=0&&position<Style.values().length?Style.values()[position]:Style.BALANCED;}
    public static String[] labels(){return Arrays.stream(Style.values()).map(s->s.label).toArray(String[]::new);}
    public static List<ContextPolicy.Match> suggestions(List<MemoryPolicy.Entry> entries,String query){
        if(!ContextPolicy.validQuery(query))return List.of();
        // Validate whole vault before filtering. Notes and conversation summaries are not preferences.
        List<MemoryPolicy.Entry> eligible=MemoryPolicy.search(entries, "").stream()
            .filter(e->e.kind()==MemoryPolicy.Kind.PREFERENCE||e.kind()==MemoryPolicy.Kind.ROUTINE).collect(java.util.stream.Collectors.toList());
        List<ContextPolicy.Match> ranked=ContextPolicy.retrieve(eligible,query);
        return List.copyOf(ranked.subList(0,Math.min(3,ranked.size())));
    }
}
