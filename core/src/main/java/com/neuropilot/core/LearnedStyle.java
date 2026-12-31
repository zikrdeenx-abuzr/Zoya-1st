package com.neuropilot.core;
import java.util.Locale;
import java.util.Map;

/** Learning stores a style enum only. Unrecognized text produces no memory. */
public final class LearnedStyle {
    private LearnedStyle() {}
    private static final Map<String,String> PHRASES=Map.of(
            "i prefer short replies","concise","short answers please","concise",
            "i prefer friendly replies","friendly","explain like a teacher","tutor",
            "use professional language","professional","i prefer balanced replies","balanced");
    public static String from(String text){
        if(text==null||text.length()>80)return "";
        return PHRASES.getOrDefault(text.strip().toLowerCase(Locale.ROOT),"");
    }
}
